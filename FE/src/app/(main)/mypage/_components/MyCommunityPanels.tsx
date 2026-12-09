"use client";

import { useMemo, useState } from "react";
import {
  communityApi,
  type MyOpinionItem,
  type PostCardData,
} from "@/api/community";
import { OpinionServiceBlock } from "@/components/community/OpinionService";
import { PostCard } from "@/components/community/PostCard";
import { EmptyState } from "@/components/ui/EmptyState";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { Tabs } from "@/components/ui/Tabs";
import { BOARD_LABEL, noteColor } from "@/domain/community";
import { AuthorChip } from "@/components/community/AuthorChip";
import { cx } from "@/lib/cx";
import { fmtRelative } from "@/domain/format";
import type { Board } from "@/api/community";
import { LoadView } from "@/components/layout/LoadView";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";

const BOARDS: Board[] = ["USER", "DEVELOPER", "SUGGESTION"];
type Sort = "latest" | "oldest";
const SORT_OPTIONS = [
  ["latest", "최신순"],
  ["oldest", "과거순"],
] as const;

/** 내가 쓴 소통터 글. 소통터 목록과 같은 포스트잇 카드로 게시판별로 모아 본다 */
export function MyPostsPanel() {
  const wt = useWt();
  const state = useLoad(() => communityApi.myPosts(), wt.me?.id ?? "");
  const [board, setBoard] = useState<Board>(BOARDS[0]);
  const [sort, setSort] = useState<Sort>("latest");
  // 카드에서 누른 공감·알림 신청 결과를 목록에 바로 반영한다
  const [patched, setPatched] = useState<Record<string, PostCardData>>({});
  return (
    <LoadView state={state} retry={state.retry}>
      {(all) => {
        const items = all
          .filter((p) => p.board === board)
          .map((p) => patched[p.id] ?? p)
          .sort((a, b) =>
            sort === "latest"
              ? b.createdAt.localeCompare(a.createdAt)
              : a.createdAt.localeCompare(b.createdAt),
          );
        return (
          <div>
            {/* 3단계 탭: 마이페이지 > 리뷰·댓글 > 내가 쓴 글 > 게시판. 밑줄은 맨 위 탭과 같은 노랑 */}
            <Tabs<Board>
              value={board}
              onChange={setBoard}
              items={BOARDS.map(
                (b) =>
                  [
                    b,
                    BOARD_LABEL[b],
                    all.filter((p) => p.board === b).length,
                  ] as const,
              )}
              dividerStarts={["SUGGESTION"]}
            />
            <div className="py-4">
              <SegmentedControl<Sort>
                label="정렬"
                value={sort}
                onChange={setSort}
                options={SORT_OPTIONS}
              />
            </div>
            {items.length ? (
              <ul className="m-0 grid list-none grid-cols-4 gap-3 p-0 @max-[1100px]/app:grid-cols-3 @max-[860px]/app:grid-cols-2 @max-[420px]/app:grid-cols-1">
                {items.map((p) => (
                  <PostCard
                    key={p.id}
                    post={p}
                    onChange={(next) =>
                      setPatched((prev) => ({ ...prev, [next.id]: next }))
                    }
                  />
                ))}
              </ul>
            ) : (
              <EmptyState
                nubi
                title="아직 쓴 글이 없어요"
                desc="소통터에서 바라는 서비스나 소식을 포스트잇처럼 남겨 보세요."
                action="글 올리기"
                onAction={() => wt.go("communityNew", { board })}
              />
            )}
          </div>
        );
      }}
    </LoadView>
  );
}

const dayOf = (iso: string) => iso.slice(0, 10).replaceAll("-", ".");

/** 내가 쓴 소통터 의견. 날짜별로 묶어 어느 글에 남겼는지와 의견·첨부한 서비스를 보여 준다 */
export function MyOpinionsPanel() {
  const wt = useWt();
  const state = useLoad(() => communityApi.myOpinions(), wt.me?.id ?? "");
  const [sort, setSort] = useState<Sort>("latest");
  return (
    <LoadView state={state} retry={state.retry}>
      {(all) => <OpinionList all={all} sort={sort} onSort={setSort} />}
    </LoadView>
  );
}

function OpinionList({
  all,
  sort,
  onSort,
}: {
  all: MyOpinionItem[];
  sort: Sort;
  onSort: (s: Sort) => void;
}) {
  const me = useWt().me;
  const groups = useMemo(() => {
    const sorted = [...all].sort((a, b) =>
      sort === "latest"
        ? b.createdAt.localeCompare(a.createdAt)
        : a.createdAt.localeCompare(b.createdAt),
    );
    const map = new Map<string, MyOpinionItem[]>();
    for (const o of sorted) {
      const d = dayOf(o.createdAt);
      map.set(d, [...(map.get(d) ?? []), o]);
    }
    return [...map.entries()];
  }, [all, sort]);
  return (
    <div>
      <div className="pb-3">
        <SegmentedControl<Sort>
          label="정렬"
          value={sort}
          onChange={onSort}
          options={SORT_OPTIONS}
        />
      </div>
      {groups.length === 0 ? (
        <EmptyState
          nubi
          title="아직 남긴 의견이 없어요"
          desc="소통터 글에 의견을 남기면 여기에 모여요."
        />
      ) : (
        groups.map(([day, items]) => (
          <section key={day} className="mb-4">
            <h3 className="m-0 border-b border-border pb-2 text-16 font-extrabold">
              {day}
            </h3>
            <ul className="m-0 grid list-none grid-cols-2 gap-3 p-0 pt-3 @max-[620px]/app:grid-cols-1">
              {items.map((o) => (
                <li
                  key={o.id}
                  className={cx(
                    "relative flex flex-col gap-2 p-3.5",
                    noteColor(o.id),
                  )}
                >
                  <RouteLink
                    to="communityPost"
                    params={{ id: o.postId }}
                    className="flex min-w-0 items-center gap-2 text-12 text-muted no-underline"
                  >
                    <span className="shrink-0 rounded-pill bg-light px-2.5 py-1 font-semibold text-text-2">
                      {BOARD_LABEL[o.board]}
                    </span>
                    <Icon name="chevRight" size={12} />
                    <b className="min-w-0 truncate text-13 text-ink">
                      {o.postTitle}
                    </b>
                  </RouteLink>
                  <p className="m-0 text-14 leading-[1.55] break-words whitespace-pre-wrap">
                    {o.content}
                  </p>
                  {o.service && <OpinionServiceBlock s={o.service} />}
                  <div className="mt-auto flex items-center gap-2 text-12 text-muted">
                    {me && (
                      <AuthorChip
                        author={{
                          id: me.id,
                          handle: me.handle,
                          nickname: me.nick,
                          avatarUrl: me.avatarImg ?? null,
                          moderated: false,
                        }}
                        size={18}
                      />
                    )}
                    <time
                      dateTime={o.createdAt}
                      className="ml-auto self-end text-12 text-muted"
                    >
                      {fmtRelative(o.createdAt)}
                    </time>
                  </div>
                </li>
              ))}
            </ul>
          </section>
        ))
      )}
    </div>
  );
}
