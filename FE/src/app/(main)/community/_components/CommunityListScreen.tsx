"use client";

import { useCallback, useEffect, useState } from "react";
import { communityApi, type Board, type PostCardData } from "@/api/community";
import { ApiError, failureText, toApiError } from "@/api/errors";
import { PostCard } from "@/components/community/PostCard";
import { Footer } from "@/components/layout/Footer";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Nubi } from "@/components/ui/Nubi";
import { inputClass } from "@/components/ui/field";
import { Note } from "@/components/ui/Note";
import { Skeleton } from "@/components/ui/Skeleton";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { Tabs } from "@/components/ui/Tabs";
import {
  BOARD_DESC,
  BOARD_LABEL,
  DAILY_POST_LIMIT,
  SORT_LABEL,
} from "@/domain/community";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";

const BOARDS: Board[] = ["USER", "DEVELOPER", "SUGGESTION"];

type Sort = "latest" | "reactions";

/** 소통터 목록. To.제작자·To.사용자·To.웹터가 같은 포스트잇 카드 목록을 쓴다 */
export function CommunityListScreen({ board }: { board: Board }) {
  const wt = useWt();
  const [q, setQ] = useState("");
  const [applied, setApplied] = useState("");
  const [sort, setSort] = useState<Sort>("latest");
  // 주소(board)가 바뀌면 누른 값은 자동으로 무시된다
  const [pressed, setPressed] = useState<{ board: Board; from: Board } | null>(
    null,
  );
  const shownBoard = pressed && pressed.from === board ? pressed.board : board;
  const [items, setItems] = useState<PostCardData[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [state, setState] = useState<"loading" | "ready" | "error">("loading");
  const [error, setError] = useState<ApiError | null>(null);
  const [more, setMore] = useState(false);

  const load = useCallback(
    async (after?: string) => {
      try {
        const page = await communityApi.list({
          board,
          q: applied || undefined,
          sort,
          cursor: after,
        });
        setItems((prev) => (after ? [...prev, ...page.items] : page.items));
        setCursor(page.nextCursor);
        setState("ready");
      } catch (e) {
        setError(toApiError(e));
        if (!after) setState("error");
        else wt.toast(failureText("더 불러오지", toApiError(e)));
      } finally {
        setMore(false);
      }
    },
    // wt 는 매 렌더 새로 만들어지므로 조건이 바뀔 때만 다시 받는다
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [board, applied, sort],
  );
  useEffect(() => {
    // 조건이 바뀌면 처음부터 다시 받는다
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setState("loading");
    void load();
  }, [load]);

  const write = () =>
    wt.requireLogin(
      () => wt.go("communityNew", { board }),
      "로그인한 회원만 글을 올릴 수 있어요.",
    );

  return (
    <>
      <div className="page-wrap">
        <ListHead
          title="소통터"
          desc={BOARD_DESC[board]}
          action={
            <div className="ml-auto flex gap-2">
              <Button size="sm" onClick={write}>
                글 올리기
              </Button>
            </div>
          }
        />
        <Tabs
          value={shownBoard}
          items={BOARDS.map((b) => [b, BOARD_LABEL[b]] as const)}
          onChange={(b) => {
            // 화면 이동이 끝나기 전에도 표시자가 바로 미끄러지도록 누른 게시판을 먼저 보여 준다
            setPressed({ board: b, from: board });
            wt.go("community", { board: b });
          }}
        />
        <form
          className="mt-4 flex flex-wrap items-center gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            setApplied(q.trim());
          }}
          role="search"
        >
          <input
            className={`${inputClass} max-w-[320px] flex-1`}
            value={q}
            onChange={(e) => setQ(e.target.value)}
            placeholder="제목·본문 검색"
            aria-label="제목·본문 검색"
            maxLength={60}
          />
          <Button type="submit" variant="ghost" size="sm">
            검색
          </Button>
          {applied && (
            <Button
              type="button"
              variant="text"
              size="sm"
              onClick={() => {
                setQ("");
                setApplied("");
              }}
            >
              검색 해제
            </Button>
          )}
          <SegmentedControl
            className="ml-auto"
            label="정렬"
            value={sort}
            onChange={setSort}
            options={(["latest", "reactions"] as Sort[]).map(
              (k) => [k, SORT_LABEL(board)[k]] as const,
            )}
          />
        </form>
        <Note className="mt-3">
          게시글은 회원당 하루 {DAILY_POST_LIMIT}개까지 올릴 수 있어요. 글을
          올린 뒤에는 게시판을 바꿀 수 없어요.
        </Note>
        <div className="mt-5" aria-live="polite">
          {state === "loading" && (
            <ul className="m-0 grid list-none grid-cols-4 gap-3 p-0 @max-[1100px]/app:grid-cols-3 @max-[860px]/app:grid-cols-2">
              {[0, 1, 2, 3, 4, 5, 6, 7].map((i) => (
                <li key={i}>
                  <Skeleton className="h-[176px] w-full" />
                </li>
              ))}
            </ul>
          )}
          {state === "error" && (
            <div className="py-12 text-center" role="alert">
              <Nubi variant="error" />
              <p className="mb-3 text-text-2">
                {error?.message ?? "목록을 불러오지 못했어요."}
              </p>
              <Button
                variant="ghost"
                onClick={() => {
                  setState("loading");
                  void load();
                }}
              >
                다시 시도
              </Button>
            </div>
          )}
          {state === "ready" && items.length === 0 && (
            <EmptyState
              nubi={Boolean(applied)}
              icon="edit"
              title={applied ? "찾는 글이 없어요" : "아직 글이 없어요"}
              desc={
                applied
                  ? "다른 검색어로 찾아 보세요."
                  : "첫 글을 올려 이야기를 시작해 보세요."
              }
              action="글 올리기"
              onAction={write}
            />
          )}
          {state === "ready" && items.length > 0 && (
            <ul className="m-0 grid list-none grid-cols-4 gap-3 p-0 @max-[1100px]/app:grid-cols-3 @max-[860px]/app:grid-cols-2 @max-[420px]/app:grid-cols-1">
              {items.map((p) => (
                <PostCard
                  key={p.id}
                  post={p}
                  onChange={(next) =>
                    setItems((prev) =>
                      prev.map((x) => (x.id === next.id ? next : x)),
                    )
                  }
                />
              ))}
            </ul>
          )}
          {state === "ready" && cursor && (
            <div className="mt-6 text-center">
              <Button
                variant="ghost"
                disabled={more}
                onClick={() => {
                  setMore(true);
                  void load(cursor);
                }}
              >
                {more ? "불러오는 중" : "더 보기"}
              </Button>
            </div>
          )}
        </div>
      </div>
      <Footer />
    </>
  );
}
