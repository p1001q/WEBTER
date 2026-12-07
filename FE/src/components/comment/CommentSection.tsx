"use client";

import { ScrollPanel } from "@/components/ui/ScrollPanel";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { listScrollClass } from "@/components/ui/listPanel";
import { PanelEmpty } from "@/components/ui/PanelEmpty";
import { useCallback, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { CursorListControls } from "@/components/ui/CursorListControls";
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
  const load = useCallback(
    (cursor?: string) => loadComments(s.id, undefined, cursor),
    [loadComments, s.id],
  );
  const page = useCursorList(
    `${s.id}:${wt.me?.id ?? "guest"}`,
    wt.commentRevision(s.id),
    realAuth && wt.sessionReady,
    load,
  );
  const byId = new Map(all.filter((c) => !c.parent).map((c) => [c.id, c]));
  const loaded = realAuth
    ? includeFresh(byId, page.ids)
    : all.filter((c) => !c.parent);
  // 불러온 댓글을 최신순·과거순으로 보여 준다(답글은 항상 등록순)
  const repliesOf = new Map<string, Comment[]>();
  for (const c of all)
    if (c.parent)
      repliesOf.set(c.parent, [...(repliesOf.get(c.parent) ?? []), c]);
  // 추천순은 답글이 많이 달린(이야기가 활발한) 댓글을 먼저, 같으면 최신순이다
  const tops = [...loaded].sort((a, b) =>
    order === "oldest"
      ? a.date.localeCompare(b.date)
      : order === "latest"
        ? b.date.localeCompare(a.date)
        : (repliesOf.get(b.id)?.length ?? b.replyCount ?? 0) -
            (repliesOf.get(a.id)?.length ?? a.replyCount ?? 0) ||
          b.date.localeCompare(a.date),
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
