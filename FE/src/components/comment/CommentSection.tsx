"use client";

import { ScrollPanel } from "@/components/ui/ScrollPanel";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { listScrollClass } from "@/components/ui/listPanel";
import { PanelEmpty } from "@/components/ui/PanelEmpty";
import { useSearchParams } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { CursorListControls } from "@/components/ui/CursorListControls";
import { byReaction } from "@/domain/mockCommentReactions";
import { useCursorList } from "@/lib/useCursorList";
import { includeFresh } from "@/lib/revealFresh";
import type { Comment, Service } from "@/api/types";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import { Icon } from "@/components/ui/Icon";
import { useWt } from "@/providers/context";
import { CommentForm } from "./CommentForm";
import { CommentListSkeleton } from "./CommentListSkeleton";
import { CommentItem } from "./CommentItem";

/** 화면 정렬 이름 → 서버 정렬 */
const SERVER_SORT = {
  recommended: "RECOMMENDED",
  latest: "LATEST",
  oldest: "OLDEST",
} as const;

/** 서비스 상세의 댓글 탭: 작성 폼(회원만)과 댓글·답글 목록 */
export function CommentSection({
  s,
  loading = false,
}: {
  s: Service;
  /** 댓글 목록을 불러오는 중이면 자리 표시를 보인다(API 연동 때 연결) */
  loading?: boolean;
}) {
  const wt = useWt();
  const [order, setOrder] = useState<"recommended" | "latest" | "oldest">(
    "recommended",
  );
  const all = wt.comments.filter((c) => c.sid === s.id);
  const loadComments = wt.loadComments;
  const serverSort = SERVER_SORT[order];
  const load = useCallback(
    (cursor?: string) => loadComments(s.id, undefined, cursor, serverSort),
    [loadComments, s.id, serverSort],
  );
  const page = useCursorList(
    `${s.id}:${serverSort}:${wt.me?.id ?? "guest"}`,
    wt.commentRevision(s.id),
    realAuth && wt.sessionReady,
    load,
  );
  const byId = new Map(all.filter((c) => !c.parent).map((c) => [c.id, c]));
  // 알림·내 활동 링크가 가리키는 댓글·답글이 불러온 목록 밖에 있으면 그 한 건(답글이면 원 댓글)만 받아 놓는다
  const focusId = /^comment-(\d+)$/.exec(
    useSearchParams().get("focus") ?? "",
  )?.[1];
  const [pinnedTop, setPinnedTop] = useState<string>();
  const located = useRef<string>(undefined);
  const { locateComment, toast } = wt;
  useEffect(() => {
    if (!realAuth || !focusId || !wt.sessionReady || page.loading || page.error)
      return;
    if (located.current === focusId) return;
    const known = wt.comments.find((c) => c.id === focusId);
    if (
      known &&
      (page.ids.includes(known.parent ?? known.id) || known.parent)
    ) {
      // 이미 받은 댓글·답글이면 더 받지 않는다(답글은 원 댓글이 목록에 있어야 한다)
      if (page.ids.includes(known.parent ?? known.id)) return;
    }
    located.current = focusId;
    void locateComment(s.id, focusId).then((top) => {
      if (top) setPinnedTop(top);
      else toast("이 댓글은 삭제되었거나 비공개라 더 이상 볼 수 없어요.");
    });
  }, [
    focusId,
    locateComment,
    page.error,
    page.ids,
    page.loading,
    s.id,
    toast,
    wt.comments,
    wt.sessionReady,
  ]);
  const baseLoaded = realAuth
    ? includeFresh(byId, page.ids)
    : all.filter((c) => !c.parent);
  const pinnedComment = pinnedTop ? byId.get(pinnedTop) : undefined;
  const loaded =
    pinnedComment && !baseLoaded.some((c) => c.id === pinnedComment.id)
      ? [pinnedComment, ...baseLoaded]
      : baseLoaded;
  const repliesOf = new Map<string, Comment[]>();
  for (const c of all)
    if (c.parent)
      repliesOf.set(c.parent, [...(repliesOf.get(c.parent) ?? []), c]);
  // 실제 서버는 서비스의 전체 댓글을 정렬해 준 순서를 그대로 쓴다. 목업은 화면에 있는 댓글을 같은 규칙으로 정렬한다
  // (추천순은 추천 수, 같으면 최신 작성순. 답글 수는 정렬 기준이 아니다. 답글은 항상 등록순)
  const tops = realAuth
    ? loaded
    : [...loaded].sort((a, b) =>
        order === "oldest"
          ? a.date.localeCompare(b.date)
          : order === "latest"
            ? b.date.localeCompare(a.date)
            : byReaction(a, b),
      );
  return (
    <div data-component="comment-section">
      <div className="flex justify-start pb-2 pt-4">
        <SegmentedControl
          label="댓글 정렬"
          value={order}
          onChange={setOrder}
          options={[
            ["recommended", "추천순"],
            ["latest", "최신순"],
            ["oldest", "과거순"],
          ]}
        />
      </div>
      {loading ||
      (realAuth && (!wt.sessionReady || page.loading) && !tops.length) ? (
        <CommentListSkeleton />
      ) : tops.length ? (
        <ScrollPanel className={listScrollClass} data-component="comment-list">
          {tops.map((c) => (
            <CommentItem key={c.id} c={c} s={s} replies={repliesOf.get(c.id)} />
          ))}
          {realAuth && (
            <CursorListControls
              auto
              label="댓글 더 보기"
              error={page.error}
              hasMore={page.hasMore}
              pending={page.loading || page.morePending}
              loadMore={page.loadMore}
              retry={page.retry}
            />
          )}
        </ScrollPanel>
      ) : !page.error ? (
        <PanelEmpty>아직 댓글이 없어요. 첫 댓글을 남겨 보세요.</PanelEmpty>
      ) : realAuth ? (
        // 첫 조회가 실패하면 빈 목록 대신 오류와 다시 시도를 보인다
        <CursorListControls
          label="댓글 더 보기"
          error={page.error}
          hasMore={false}
          pending={page.loading || page.morePending}
          loadMore={page.loadMore}
          retry={page.retry}
        />
      ) : null}
      {wt.me ? (
        <div className="mt-4" data-component="comment-form">
          <CommentForm
            s={s}
            label="댓글 내용"
            placeholder={
              "리뷰와 별개의 이야기 공간이에요. 평가에는 영향이 없어요.\n자유롭게 남겨 주세요."
            }
            minHeight={80}
            onSubmit={(v) => wt.addComment(s, v)}
          />
        </div>
      ) : (
        <div
          className={`${boxClass} mt-4 flex flex-wrap items-center gap-3 px-6 py-4`}
          data-component="comment-gate"
        >
          <Icon name="lock" size={18} />
          <p className="m-0 min-w-[200px] flex-1 text-14 text-text-2">
            댓글은 회원만 남길 수 있어요. 로그인하고 이야기에 참여해 보세요.
          </p>
          <Button
            size="sm"
            onClick={() =>
              wt.requireLogin(() => {}, "댓글을 남기려면 로그인이 필요해요.")
            }
          >
            로그인하고 댓글 쓰기
          </Button>
        </div>
      )}
    </div>
  );
}
