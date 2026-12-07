"use client";

import { useId, useState } from "react";
import type { Review, Service } from "@/api/types";
import { Avatar } from "@/components/ui/Avatar";
import { Button } from "@/components/ui/Button";
import { textareaClass } from "@/components/ui/field";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { ReportButton } from "@/components/modals/ReportButton";
import { Icon } from "@/components/ui/Icon";
import { MakerBadge } from "@/components/ui/MakerBadge";
import { MiniButton } from "@/components/ui/MiniButton";
import { RowActionIcon } from "@/components/ui/RowActionIcon";
import { RouteLink } from "@/components/ui/RouteLink";
import { fmtDate } from "@/domain/format";
import { DEPARTED_MEMBER_NAME } from "@/domain/policy";
import { authorName, hasLink } from "@/domain/review";
import { cx } from "@/lib/cx";
import { isMaker } from "@/domain/maker";
import { useRevealWhenFresh } from "@/lib/revealFresh";
import { useFocusTarget } from "@/lib/useFocusTarget";
import { useWt } from "@/providers/context";

/** 평가별 아이콘과 색: 좋아요는 빨강 하트, 아쉬워요는 파랑 깨진 하트, 미설정은 검정 빼기 */
const RATE = {
  up: {
    label: "좋아요",
    icon: "heart",
    ink: "text-like",
    tint: "bg-like-50",
  },
  down: {
    label: "아쉬워요",
    icon: "heartBroken",
    ink: "text-sorry",
    tint: "bg-sorry-50",
  },
  none: {
    label: "미설정",
    icon: "minus",
    ink: "text-ink",
    tint: "",
  },
} as const;
const text =
  "m-0 text-15 leading-[1.7] whitespace-pre-line text-[#3a3a3a] [overflow-wrap:anywhere]";

/** 리뷰 한 건: 작성자·평가·수정/삭제/신고·제작자 답변 */
export function ReviewItem({ r, s }: { r: Review; s: Service }) {
  const wt = useWt();
  const revealRef = useRevealWhenFresh(r.id, r.fresh);
  const isOwner = isMaker(s, wt.me?.id, wt.myTeamIds);
  const mine = r.permissions?.mine ?? (!!wt.me && r.a.uid === wt.me.id);
  const canEdit = !isOwner && (r.permissions?.canEdit ?? mine);
  const canDelete = r.permissions?.canDelete ?? mine;
  const canReply = r.permissions?.canReply ?? (isOwner && !mine);
  const [voting, setVoting] = useState(false);
  const [replyBusy, setReplyBusy] = useState(false);
  const [replying, setReplying] = useState(false);
  const [reply, setReply] = useState("");
  const u = r.a.uid ? wt.users[r.a.uid] : undefined;
  const showUser = (r.a.kind === "member" || r.a.kind === "maker") && !!u;
  const rate =
    RATE[r.rate === "up" ? "up" : r.rate === "down" ? "down" : "none"];
  const replyLink = hasLink(reply);
  const P = useId();
  const who = "font-bold";
  const focused = useFocusTarget("review-" + r.id);
  return (
    <div
      ref={revealRef}
      id={"review-" + r.id}
      className={cx(
        "mb-2 flex gap-3 rounded-lg px-4 py-4",
        r.a.kind === "maker" ? "" : rate.tint,
        (r.fresh || focused) && "animate-fresh",
      )}
      data-author={r.a.kind}
    >
      <div className="flex w-9 shrink-0 flex-col items-center gap-1.5">
        {showUser ? (
          <RouteLink to="profile" params={{ id: u!.id }}>
            <Avatar user={u} size={36} />
          </RouteLink>
        ) : (
          <Avatar user={null} size={36} />
        )}
        {r.a.kind !== "maker" && (
          <span
            className={rate.ink}
            title={rate.label}
            role="img"
            aria-label={rate.label}
          >
            <Icon
              name={rate.icon}
              size={18}
              stroke={2}
              fill={r.rate === "up" || r.rate === "down"}
            />
          </span>
        )}
      </div>
      <div className="flex min-w-0 flex-1 flex-col gap-2">
        <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-14">
          {r.a.kind === "maker" && <MakerBadge />}
          {showUser ? (
            <RouteLink to="profile" params={{ id: u!.id }} className={who}>
              {u!.nick}
            </RouteLink>
          ) : (
            <span className={cx(who, r.a.kind === "left" && "text-muted")}>
              {authorName(r.a, wt.users)}
            </span>
          )}
          <span className="text-12 text-muted">
            {fmtDate(r.date)}
            {r.edited && " (수정됨)"}
          </span>
          {canEdit && (
            <RowActionIcon
              kind="edit"
              label="리뷰 수정"
              onClick={() =>
                wt.setModal({ type: "review", sid: s.id, review: r })
              }
            />
          )}
          {canDelete && (
            <RowActionIcon
              kind="delete"
              label="리뷰 삭제"
              onClick={() => wt.setModal({ type: "delete-review", rid: r.id })}
            />
          )}
          {!mine && (
            <span className="ml-auto">
              <ReportButton target={{ targetType: "REVIEW", targetId: r.id }} />
            </span>
          )}
        </div>
        <p className={text}>{r.text}</p>
        {r.votes && (
          <div className="flex gap-2" role="group" aria-label="리뷰 도움 평가">
            {(["up", "down"] as const).map((vote) => (
              <MiniButton
                key={vote}
                disabled={voting || (!!wt.me && !r.permissions?.canVote)}
                aria-pressed={r.votes?.mine === vote}
                aria-label={vote === "up" ? "도움돼요" : "도움 안 돼요"}
                className={cx(r.votes?.mine === vote && "bg-navy-50 text-navy")}
                onClick={() =>
                  wt.requireLogin(async () => {
                    setVoting(true);
                    try {
                      await wt.voteOnReview(r, vote);
                    } finally {
                      setVoting(false);
                    }
                  }, "리뷰가 도움이 됐는지 평가하려면 로그인이 필요해요.")
                }
              >
                <Icon
                  name={vote === "up" ? "thumbUp" : "thumbDown"}
                  size={14}
                />
                {vote === "up" ? "도움돼요" : "도움 안 돼요"} {r.votes?.[vote]}
              </MiniButton>
            ))}
          </div>
        )}
        {r.reply && (
          <div className="flex flex-col gap-1.5 rounded-md border border-border bg-card px-4 py-3.5">
            <div className="flex flex-wrap items-center gap-2 text-13">
              <Icon name="cornerDownRight" size={14} />
              <MakerBadge />
              <b className={r.reply.withdrawn ? "text-muted" : undefined}>
                {r.reply.withdrawn
                  ? DEPARTED_MEMBER_NAME
                  : wt.users[r.reply.uid ?? s.owner]?.nick}
              </b>
              <span className="text-12 text-muted">
                {fmtDate(r.reply.date)}
                {r.reply.edited && " (수정됨)"}
              </span>
              <span className="ml-auto flex gap-0.5">
                {canReply && (
                  <>
                    {r.permissions && (
                      <MiniButton
                        onClick={() => {
                          setReply(r.reply!.text);
                          setReplying(true);
                        }}
                      >
                        <Icon name="edit" size={13} />
                        제작자 답변 수정
                      </MiniButton>
                    )}
                    <MiniButton
                      disabled={replyBusy}
                      onClick={async () => {
                        setReplyBusy(true);
                        try {
                          if (await wt.setReply(r.id, null)) setReplying(false);
                        } finally {
                          setReplyBusy(false);
                        }
                      }}
                    >
                      <Icon name="trash" size={13} />
                      제작자 답변 삭제
                    </MiniButton>
                  </>
                )}
                {!canReply && (
                  <ReportButton
                    target={{
                      targetType: "REVIEW_REPLY",
                      targetId: r.reply.id ?? r.id,
                    }}
                  />
                )}
              </span>
            </div>
            <p className={`${text} text-14!`}>{r.reply.text}</p>
          </div>
        )}
        {canReply &&
          (!r.reply || replying) &&
          (replying ? (
            <div className="flex flex-col gap-1.5 rounded-md border border-border bg-card px-4 py-3.5">
              <label className="sr-only" htmlFor={P + "rp"}>
                제작자 답변
              </label>
              <textarea
                id={P + "rp"}
                className={cx(textareaClass, replyLink && "border-wine!")}
                style={{ minHeight: 72 }}
                maxLength={500}
                value={reply}
                onChange={(e) => setReply(e.target.value)}
                placeholder="제작자 답변을 남겨 주세요."
              />
              {replyLink && (
                <FieldMessage state="err">
                  제작자 답변에도 링크를 넣을 수 없어요.
                </FieldMessage>
              )}
              <div className="flex justify-end gap-2">
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => setReplying(false)}
                >
                  취소
                </Button>
                <Button
                  size="sm"
                  disabled={reply.trim().length < 2 || replyLink || replyBusy}
                  onClick={async () => {
                    setReplyBusy(true);
                    try {
                      if (await wt.setReply(r.id, reply.trim()))
                        setReplying(false);
                    } finally {
                      setReplyBusy(false);
                    }
                  }}
                >
                  {r.reply ? "제작자 답변 저장" : "제작자 답변 등록"}
                </Button>
              </div>
            </div>
          ) : (
            <MiniButton
              className="self-start"
              onClick={() => {
                setReply("");
                setReplying(true);
              }}
            >
              <Icon name="cornerDownRight" size={13} />
              제작자 답변 달기
            </MiniButton>
          ))}
      </div>
    </div>
  );
}
