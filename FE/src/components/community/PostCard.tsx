"use client";

import { useState } from "react";
import { communityApi, type PostCardData } from "@/api/community";
import { failureText, toApiError } from "@/api/errors";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { fmtRelative } from "@/domain/format";
import { noteColor, SUGGESTION_STATUS_LABEL } from "@/domain/community";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";

/**
 * 소통터 목록의 포스트잇 카드. 제목이 중심이고 본문·이미지는 상세에서 본다.
 * 공감(To.제작자·건의)과 출시 알림 신청(To.사용자)은 카드에서 바로 누르며 상세로 이동하지 않는다.
 */
export function PostCard({
  post,
  onChange,
}: {
  post: PostCardData;
  onChange: (next: PostCardData) => void;
}) {
  const wt = useWt();
  const [sway, setSway] = useState<"l" | "r" | null>(null);
  const mine = wt.me?.id === post.author.id;
  // 출시 알림이 발송된 글에는 새로 신청할 수 없다(이미 신청한 회원의 취소는 가능)
  const closed = post.board === "DEVELOPER" && post.launched;
  const blocked = mine || (closed && !post.viewerReacted);
  const react = () =>
    wt.requireLogin(async () => {
      try {
        const r = await communityApi.react(post, !post.viewerReacted);
        onChange({ ...post, viewerReacted: r.active, reactionCount: r.count });
      } catch (e) {
        wt.toast(failureText("반응을 남기지", toApiError(e)));
      }
    }, "로그인하면 반응을 남길 수 있어요.");
  return (
    <li
      className={cx(
        "flex min-h-[176px] flex-col p-4",
        noteColor(post.id),
        sway && `note-sway-${sway}`,
      )}
      onMouseEnter={(e) => {
        // 마우스가 들어온 방향(오른쪽→왼쪽이면 왼쪽)으로 아래쪽이 쓸리듯 흔들린다
        const rect = e.currentTarget.getBoundingClientRect();
        const dir =
          e.movementX !== 0
            ? e.movementX < 0
              ? "l"
              : "r"
            : e.clientX > rect.left + rect.width / 2
              ? "l"
              : "r";
        setSway(null);
        requestAnimationFrame(() => setSway(dir));
      }}
      onAnimationEnd={() => setSway(null)}
    >
      <div className="mb-2 flex flex-wrap items-center gap-1.5">
        {post.suggestionStatus && (
          <span className="rounded-pill bg-card px-2 py-0.5 text-12 font-semibold">
            {SUGGESTION_STATUS_LABEL[post.suggestionStatus]}
          </span>
        )}
        {post.launched && (
          <span className="rounded-pill bg-ink px-2 py-0.5 text-12 font-semibold text-white">
            출시됨
          </span>
        )}
        {post.answered && (
          <span className="rounded-pill bg-card px-2 py-0.5 text-12 font-semibold">
            공식 답변
          </span>
        )}
      </div>
      <RouteLink
        to="communityPost"
        params={{ id: post.id }}
        className="flex flex-1 items-center justify-center text-center text-[17px] leading-[1.45] font-bold break-words"
      >
        <span className="line-clamp-3">{post.title}</span>
      </RouteLink>
      <div className="mt-3 flex items-center gap-3 text-13 text-text-2">
        <button
          type="button"
          onClick={() =>
            blocked
              ? wt.toast(
                  mine
                    ? "내 글에는 반응할 수 없어요"
                    : "출시 알림이 발송되어 새로 신청할 수 없어요",
                )
              : react()
          }
          aria-disabled={blocked}
          aria-pressed={post.viewerReacted}
          aria-label={`${
            post.board === "DEVELOPER"
              ? post.viewerReacted
                ? "출시 알림 신청 취소"
                : "출시 알림 신청"
              : post.viewerReacted
                ? "공감 취소"
                : "공감"
          } ${post.reactionCount}`}
          title={
            mine
              ? "내 글에는 반응할 수 없어요"
              : closed && !post.viewerReacted
                ? "출시 알림이 발송되어 새로 신청할 수 없어요"
                : undefined
          }
          className={cx(
            "inline-flex h-8 items-center gap-1.5 rounded-pill px-2 text-13 font-semibold hover:bg-card/60",
            "aria-disabled:cursor-not-allowed aria-disabled:opacity-50",
          )}
        >
          <Icon
            name={post.board === "DEVELOPER" ? "bell" : "heart"}
            size={16}
            stroke={1.9}
            fill={post.viewerReacted}
            className={
              post.viewerReacted
                ? post.board === "DEVELOPER"
                  ? "text-gold"
                  : "text-like"
                : undefined
            }
          />
          <span className="font-mono text-12">{post.reactionCount}</span>
        </button>
        <span className="inline-flex items-center gap-1" title="의견">
          <Icon name="edit" size={14} />
          {post.opinionCount}
        </span>
        {post.board === "USER" && (
          <span className="inline-flex items-center gap-1" title="관련 서비스">
            <Icon name="link" size={14} />
            {post.serviceCount}
          </span>
        )}
        <time
          dateTime={post.createdAt}
          className="ml-auto self-end text-12 text-muted"
        >
          {fmtRelative(post.createdAt)}
        </time>
      </div>
    </li>
  );
}
