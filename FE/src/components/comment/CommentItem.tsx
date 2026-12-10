"use client";

import { useSearchParams } from "next/navigation";
import { useCallback, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { CursorListControls } from "@/components/ui/CursorListControls";
import { useCursorList } from "@/lib/useCursorList";
import type { Comment, Service } from "@/api/types";
import { Avatar } from "@/components/ui/Avatar";
import { ReportButton } from "@/components/modals/ReportButton";
import { Icon } from "@/components/ui/Icon";
import { MakerBadge } from "@/components/ui/MakerBadge";
import { MiniButton } from "@/components/ui/MiniButton";
import { RowActionIcon } from "@/components/ui/RowActionIcon";
import { RouteLink } from "@/components/ui/RouteLink";
import { commentAuthorName } from "@/domain/comment";
import { fmtDate } from "@/domain/format";
import { cx } from "@/lib/cx";
import { includeFresh, useRevealWhenFresh } from "@/lib/revealFresh";
import { useFocusTarget } from "@/lib/useFocusTarget";
import { useWt } from "@/providers/context";
import { CommentForm } from "./CommentForm";

const text =
  "m-0 text-15 leading-[1.7] whitespace-pre-line text-[#3a3a3a] [overflow-wrap:anywhere]";

/** 댓글 한 건과 그 답글들. 답글은 한 단계까지, 등록순이다 */
export function CommentItem({
  c,
  s,
  replies,
}: {
  c: Comment;
  s: Service;
  /** 이 댓글에 달린 답글(답글 자신에게는 없다) */
  replies?: Comment[];
}) {
  const wt = useWt();
  const revealRef = useRevealWhenFresh(c.id, c.fresh);
  const [replying, setReplying] = useState(false);
  const [reacting, setReacting] = useState(false);
  const isReply = !!c.parent;
  const mine =
    c.permissions?.mine ?? (!!wt.me && !c.deleted && c.a.uid === wt.me.id);
  const canEdit = c.permissions?.canEdit ?? mine;
  const canDelete = c.permissions?.canDelete ?? mine;
  // 답글에도 답글 버튼이 있다. 답글은 깊이 2까지라 답글에 단 답글은 같은 댓글의 답글 목록에 @이름과 함께 붙는다
  const canReply =
    !c.deleted && (!wt.me || isReply || (c.permissions?.canReply ?? true));
  const focused = useFocusTarget("comment-" + c.id);
  // 알림으로 넘어온 경우, 가리키는 답글이 이 댓글의 답글일 때만 이 댓글의 답글을 펼친다
  const focusParam = useSearchParams().get("focus");
  const focusedReplyId = wt.comments.find(
    (x) => !!c.id && x.parent === c.id && "comment-" + x.id === focusParam,
  )?.id;
  const [opened, setOpened] = useState<boolean | null>(null);
  const showReplies = opened ?? !!focusedReplyId;
  const loadComments = wt.loadComments;
  const load = useCallback(
    (cursor?: string) => loadComments(s.id, c.id, cursor),
    [c.id, loadComments, s.id],
  );
  const page = useCursorList(
    `${s.id}:${c.id}:${wt.me?.id ?? "guest"}`,
    wt.commentRevision(s.id),
    realAuth &&
      wt.sessionReady &&
      !isReply &&
      showReplies &&
      (c.replyCount ?? 0) > 0,
    load,
  );
  const byId = new Map(
    wt.comments
      .filter((comment) => comment.parent === c.id)
      .map((comment) => [comment.id, comment]),
  );
  const repliesBase = realAuth ? includeFresh(byId, page.ids) : (replies ?? []);
  // 첫 답글 페이지 밖의 답글로 이동한 경우 그 한 건을 맨 위에 놓는다
  const pinnedReply = focusedReplyId ? byId.get(focusedReplyId) : undefined;
  const loadedReplies =
    realAuth && pinnedReply && !repliesBase.some((r) => r.id === pinnedReply.id)
      ? [pinnedReply, ...repliesBase]
      : repliesBase;
  const u = c.a.uid ? wt.users[c.a.uid] : undefined;
  const showUser = c.a.kind === "member" && !!u;
  const isMaker = c.a.kind === "member" && c.a.uid === s.owner;
  return (
    <div
      ref={revealRef}
      id={"comment-" + c.id}
      className={cx(
        "flex flex-col gap-2",
        isReply
          ? "ml-8 border-l-2 border-light pl-4 @max-[560px]/app:ml-3"
          : "border-b border-border py-5",
        (c.fresh || focused) && "animate-fresh",
      )}
      data-comment={isReply ? "reply" : "comment"}
    >
      {c.deleted ? (
        <p className="m-0 text-14 text-muted">삭제된 댓글입니다.</p>
      ) : (
        <>
          <div className="flex flex-wrap items-center gap-2.5 text-14">
            {showUser ? (
              <RouteLink
                to="profile"
                params={{ id: u!.id }}
                className="inline-flex items-center gap-2"
              >
                <Avatar user={u} size={isReply ? 26 : 30} />
                {isMaker && <MakerBadge />}
                <span className="font-bold">{u!.nick}</span>
              </RouteLink>
            ) : (
              <span className="inline-flex items-center gap-2">
                <Avatar user={null} size={isReply ? 26 : 30} />
                <span
                  className={cx(
                    "font-bold",
                    c.a.kind === "left" && "text-muted",
                  )}
                >
                  {commentAuthorName(c.a, wt.users)}
                </span>
              </span>
            )}
            <span className="text-12 text-muted">
              {fmtDate(c.date)}
              {c.edited && " (수정됨)"}
            </span>
            {canEdit && (
              <RowActionIcon
                kind="edit"
                label="댓글 수정"
                onClick={() =>
                  wt.setModal({ type: "comment", sid: s.id, comment: c })
                }
              />
            )}
            {canDelete && (
              <RowActionIcon
                kind="delete"
                label="댓글 삭제"
                onClick={() =>
                  wt.setModal({ type: "delete-comment", cid: c.id })
                }
              />
            )}
            {!mine && (
              <span className="ml-auto">
                <ReportButton
                  target={{ targetType: "COMMENT", targetId: c.id }}
                />
              </span>
            )}
          </div>
          <p className={text}>{c.text}</p>
        </>
      )}
      {(canReply ||
        (c.reaction && !isReply) ||
        (realAuth && !isReply && !!c.replyCount)) && (
        <div className="flex items-center gap-1 self-start">
          {realAuth && !isReply && !!c.replyCount && (
            <MiniButton
              aria-expanded={showReplies}
              onClick={() => setOpened(!showReplies)}
            >
              답글 {c.replyCount}개
              <Icon name={showReplies ? "chevUp" : "chevDown"} size={14} />
            </MiniButton>
          )}
          {canReply && (
            <MiniButton
              aria-expanded={replying}
              onClick={() =>
                wt.requireLogin(
                  () => setReplying((v) => !v),
                  "답글을 남기려면 로그인이 필요해요.",
                )
              }
            >
              <Icon name="cornerDownRight" size={13} />
              답글
            </MiniButton>
          )}
          {c.reaction && !isReply && (
            <MiniButton
              className={cx(c.reaction.mine && "text-navy")}
              disabled={reacting || (!!wt.me && !c.reaction.canReact)}
              aria-pressed={c.reaction.mine}
              aria-label={`댓글 추천 ${c.reaction.count}`}
              title={
                wt.me && mine ? "내 댓글에는 추천을 누를 수 없어요." : undefined
              }
              onClick={() =>
                wt.requireLogin(async () => {
                  setReacting(true);
                  try {
                    await wt.reactToComment(c);
                  } finally {
                    setReacting(false);
                  }
                }, "댓글을 추천하려면 로그인이 필요해요.")
              }
            >
              <Icon name="thumbUp" size={13} fill={c.reaction.mine} />
              {c.reaction.count}
            </MiniButton>
          )}
        </div>
      )}
      {replying && (
        <div className={isReply ? "" : "mr-4 ml-11 @max-[560px]/app:ml-5"}>
          <CommentForm
            s={s}
            label="답글 내용"
            placeholder="답글을 남겨 주세요."
            submitLabel="답글 남기기"
            minHeight={24}
            rows={1}
            onCancel={() => setReplying(false)}
            onSubmit={async (v) => {
              const mention = isReply && u ? `@${u.nick} ` : "";
              const ok = await wt.addComment(
                s,
                { ...v, text: mention + v.text },
                isReply ? c.parent! : c.id,
              );
              if (ok) {
                setReplying(false);
                if (!isReply) setOpened(realAuth);
              }
              return ok;
            }}
          />
        </div>
      )}
      {!isReply && (loadedReplies.length || showReplies) ? (
        <div className="flex flex-col gap-3">
          {loadedReplies.map((r) => (
            <CommentItem key={r.id} c={r} s={s} />
          ))}
          {realAuth && showReplies && page.loading && !loadedReplies.length && (
            <p className="text-14 text-muted" role="status">
              답글을 불러오고 있어요.
            </p>
          )}
          {realAuth && showReplies && !!loadedReplies.length && (
            // 아래에서도 접을 수 있게 답글 목록 끝에 접기 버튼을 둔다
            <MiniButton
              className="self-start"
              aria-label="답글 접기"
              onClick={() => setOpened(false)}
            >
              <Icon name="chevUp" size={14} />
              답글 접기
            </MiniButton>
          )}
          {realAuth && showReplies && (
            <CursorListControls
              label="답글 더 보기"
              error={page.error}
              hasMore={page.hasMore}
              pending={page.loading || page.morePending}
              loadMore={page.loadMore}
              retry={page.retry}
            />
          )}
        </div>
      ) : null}
    </div>
  );
}
