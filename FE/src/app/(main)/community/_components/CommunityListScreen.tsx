"use client";

import { useCallback, useEffect, useState } from "react";
import { communityApi, type Board, type PostCardData } from "@/api/community";
import { ApiError, failureText, toApiError } from "@/api/errors";
import { PostCard } from "@/components/community/PostCard";
import { Footer } from "@/components/layout/Footer";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Nubi } from "@/components/ui/Nubi";
import { Icon } from "@/components/ui/Icon";
import { Skeleton } from "@/components/ui/Skeleton";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { Tabs } from "@/components/ui/Tabs";
import { BOARD_DESC, BOARD_LABEL, SORT_LABEL } from "@/domain/community";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";

const BOARDS: Board[] = ["USER", "DEVELOPER", "SUGGESTION"];

type Sort = "latest" | "oldest" | "reactions";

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
  // 이동이 끝나 게시판이 바뀌면 누른 표시를 버린다(남기면 같은 게시판으로 돌아왔을 때 예전 값이 보인다)
  if (pressed && pressed.from !== board) setPressed(null);
  const shownBoard = pressed && pressed.from === board ? pressed.board : board;
  // 게시판이 바뀌면 검색·정렬을 처음 상태로 돌리고, 내용은 가는 방향으로 밀려 들어온다
  const [prevBoard, setPrevBoard] = useState(board);
  const [slide, setSlide] = useState<"r" | "l">("r");
  if (prevBoard !== board) {
    setSlide(BOARDS.indexOf(board) >= BOARDS.indexOf(prevBoard) ? "r" : "l");
    setPrevBoard(board);
    setQ("");
    setApplied("");
    setSort("latest");
  }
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
        <ListHead title="소통터" desc={BOARD_DESC[board]} />
        <div className="mb-6 flex min-h-[61px] flex-col justify-end">
          <Tabs
            sub
            asideFlush
            value={shownBoard}
            dividerStarts={["SUGGESTION"]}
            items={BOARDS.map((b) => [b, BOARD_LABEL[b]] as const)}
            onChange={(b) => {
              // 화면 이동이 끝나기 전에도 밑줄이 바로 미끄러지도록 누른 게시판을 먼저 보여 준다
              setPressed({ board: b, from: board });
              wt.go("community", { board: b });
            }}
            aside={
              <Button size="md" onClick={write}>
                글 올리기
              </Button>
            }
          />
        </div>
        <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
          <SegmentedControl
            label="정렬"
            value={sort}
            onChange={setSort}
            options={(["latest", "oldest", "reactions"] as Sort[]).map(
              (k) => [k, SORT_LABEL[k]] as const,
            )}
          />
          <form
            className="ml-auto flex min-w-0 w-[360px] max-w-full items-center gap-2"
            onSubmit={(e) => {
              e.preventDefault();
              setApplied(q.trim());
            }}
            role="search"
          >
            <div className="relative flex min-w-0 flex-1 items-center border-b border-navy">
              <input
                className="min-w-0 flex-1 bg-transparent py-2 pr-9 text-15 text-ink outline-none placeholder:text-placeholder"
                value={q}
                onChange={(e) => setQ(e.target.value)}
                placeholder="제목·본문·작성자 검색"
                aria-label="제목·본문·작성자 검색"
                autoComplete="off"
                maxLength={60}
              />
              <button
                type="submit"
                className="absolute right-0 grid size-8 place-items-center rounded-full text-navy transition-colors hover:bg-navy-50"
                aria-label="검색"
              >
                <Icon name="search" size={18} stroke={2} />
              </button>
            </div>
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
          </form>
        </div>
        <div
          key={board}
          className={`mt-5 ${slide === "r" ? "animate-slide-in-r" : "animate-slide-in-l"}`}
          aria-live="polite"
        >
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
              nubi={applied ? true : "flop"}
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
