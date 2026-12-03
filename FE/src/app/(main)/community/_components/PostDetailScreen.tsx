"use client";

import { useState } from "react";
import { communityApi, type PostDetail } from "@/api/community";
import { failureText, toApiError } from "@/api/errors";
import { AuthorChip } from "@/components/community/AuthorChip";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { ConfirmDeleteModal } from "@/components/modals/ConfirmDeleteModal";
import { ReportButton } from "@/components/modals/ReportButton";
import { Icon } from "@/components/ui/Icon";
import { Note } from "@/components/ui/Note";
import { RouteLink } from "@/components/ui/RouteLink";
import { SafeImg } from "@/components/ui/SafeImg";
import { Switch } from "@/components/ui/Switch";
import {
  BOARD_LABEL,
  noteColor,
  reactionLabel,
  SUGGESTION_STATUS_LABEL,
} from "@/domain/community";
import { fmtDate } from "@/domain/format";
import { cx } from "@/lib/cx";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import { LaunchedCard, LaunchPanel } from "./LaunchPanel";
import { OpinionSection } from "./OpinionSection";
import { PollSection } from "./PollSection";
import { RelatedServices } from "./RelatedServices";

/** 글 상세. 본문·이미지, 반응, 게시판별 기능(관련 서비스·투표·출시 알림·공식 답변)과 의견을 보여 준다 */
export function PostDetailScreen({ id }: { id: string }) {
  const wt = useWt();
  const state = useLoad(
    () => communityApi.detail(id),
    `${id}:${wt.me?.id ?? ""}`,
  );
  return (
    <>
      <LoadView
        state={state}
        retry={state.retry}
        notFoundTitle="글을 찾을 수 없어요"
        notFoundDesc="삭제되었거나 볼 수 없는 글이에요."
      >
        {(post) => <Detail post={post} reload={state.reload} />}
      </LoadView>
      <Footer />
    </>
  );
}

function Detail({ post, reload }: { post: PostDetail; reload: () => void }) {
  const wt = useWt();
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [busy, setBusy] = useState(false);
  const mine = post.viewerIsAuthor;
  const closed = post.board === "DEVELOPER" && post.launched;
  const react = () =>
    wt.requireLogin(async () => {
      setBusy(true);
      try {
        await communityApi.react(post, !post.viewerReacted);
        reload();
      } catch (e) {
        wt.toast(failureText("반응을 남기지", toApiError(e)));
      } finally {
        setBusy(false);
      }
    }, "로그인하면 반응을 남길 수 있어요.");
  const toggleOpinion = async (enabled: boolean) => {
    try {
      await communityApi.setOpinionEnabled(post.id, enabled);
      reload();
    } catch (e) {
      wt.toast(failureText("설정을 바꾸지", toApiError(e)));
    }
  };

  return (
    <div className="page-wrap">
      <div className="mx-auto flex max-w-[820px] flex-col gap-6 py-8 @max-[560px]/app:py-5">
        <RouteLink
          to="community"
          params={{ board: post.board }}
          className="inline-flex w-fit items-center gap-1 text-13 text-muted hover:text-ink"
        >
          ← {BOARD_LABEL[post.board]}
        </RouteLink>
        {post.visibility !== "PUBLIC" && (
          <Note tone="wine" role="status">
            운영 검토로 비공개된 글이에요. 작성자에게만 보여요.
          </Note>
        )}
        <article
          className={cx(
            "flex flex-col gap-4 rounded-lg border p-6 @max-[560px]/app:p-4",
            noteColor(post.id),
          )}
        >
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="rounded-pill bg-card px-2.5 py-0.5 text-12 font-semibold">
              {BOARD_LABEL[post.board]}
            </span>
            {post.suggestionStatus && (
              <span className="rounded-pill bg-ink px-2.5 py-0.5 text-12 font-semibold text-white">
                {SUGGESTION_STATUS_LABEL[post.suggestionStatus]}
              </span>
            )}
          </div>
          <h1 className="m-0 text-[24px] leading-[1.35] font-extrabold break-words @max-[560px]/app:text-[20px]">
            {post.title}
          </h1>
          <div className="flex flex-wrap items-center gap-3 text-13 text-muted">
            <AuthorChip author={post.author} />
            <span>{fmtDate(post.createdAt)}</span>
            {mine && (
              <span className="ml-auto flex gap-2">
                <RouteLink
                  to="communityEdit"
                  params={{ id: post.id }}
                  className="text-13 text-text-2 hover:underline"
                >
                  수정
                </RouteLink>
                <button
                  type="button"
                  className="text-13 text-wine hover:underline"
                  onClick={() => setConfirmDelete(true)}
                >
                  삭제
                </button>
              </span>
            )}
            {!mine && (
              <ReportButton
                className="ml-auto"
                target={{
                  targetType: "COMMUNITY_POST",
                  targetId: post.id,
                  label: "이 글",
                }}
              />
            )}
          </div>
          {post.body && (
            <p className="m-0 text-15 leading-[1.7] break-words whitespace-pre-wrap">
              {post.body}
            </p>
          )}
          {post.images.length > 0 && (
            <ul className="m-0 grid list-none grid-cols-3 gap-2 p-0 @max-[560px]/app:grid-cols-2">
              {post.images.map((src) => (
                <li
                  key={src}
                  className="aspect-[4/3] overflow-hidden rounded-md border border-border bg-light"
                >
                  <SafeImg
                    src={src}
                    className="size-full object-cover"
                    fallback={
                      <span className="grid size-full place-items-center text-muted">
                        <Icon name="image" size={22} />
                      </span>
                    }
                  />
                </li>
              ))}
            </ul>
          )}
          {post.surveyUrl && (
            <a
              href={post.surveyUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex w-fit items-center gap-1.5 rounded-pill border border-border-strong bg-card px-3.5 py-1.5 text-13 font-semibold hover:border-navy"
            >
              <Icon name="external" size={14} />
              외부 설문 참여하기
            </a>
          )}
          <div className="flex flex-wrap items-center gap-3 border-t border-black/5 pt-4">
            <button
              type="button"
              onClick={react}
              disabled={busy || mine || (closed && !post.viewerReacted)}
              aria-pressed={post.viewerReacted}
              aria-label={
                post.board === "DEVELOPER" && post.viewerReacted
                  ? "출시 알림 신청 취소"
                  : undefined
              }
              className={cx(
                "inline-flex h-9 items-center gap-1.5 rounded-pill border px-4 text-14 font-semibold disabled:cursor-not-allowed disabled:opacity-50",
                post.viewerReacted
                  ? "border-navy bg-navy text-white"
                  : "border-border-strong bg-card hover:border-navy",
              )}
            >
              <Icon
                name={post.board === "DEVELOPER" ? "bell" : "heart"}
                size={15}
              />
              {reactionLabel(post.board, post.viewerReacted)}
              <span className="font-mono text-13">{post.reactionCount}</span>
            </button>
            {mine && (
              <span className="text-12 text-muted">
                내 글에는 반응할 수 없어요
              </span>
            )}
            {closed && !mine && !post.viewerReacted && (
              <span className="text-12 text-muted">
                출시 알림이 발송되어 새로 신청할 수 없어요
              </span>
            )}
          </div>
        </article>

        {post.board === "SUGGESTION" && post.officialAnswer && (
          <section
            aria-label="운영진 공식 답변"
            className="rounded-lg border border-navy bg-navy-25 p-5"
          >
            <h2 className="m-0 mb-1 text-[17px] font-extrabold">
              운영진 공식 답변
            </h2>
            <p className="m-0 text-14 leading-[1.65] break-words whitespace-pre-wrap">
              {post.officialAnswer}
            </p>
            {post.answeredAt && (
              <p className="m-0 mt-2 text-12 text-muted">
                {fmtDate(post.answeredAt)}
              </p>
            )}
          </section>
        )}

        {post.board === "DEVELOPER" && post.launch && (
          <LaunchedCard launch={post.launch} />
        )}
        {post.board === "DEVELOPER" && post.poll && (
          <PollSection
            postId={post.id}
            poll={post.poll}
            isAuthor={mine}
            onChange={() => reload()}
          />
        )}
        {post.board === "DEVELOPER" && mine && !post.launched && (
          <LaunchPanel postId={post.id} onSent={reload} />
        )}
        {post.board === "USER" && (
          <RelatedServices post={post} onChanged={() => reload()} />
        )}
        {mine && !post.opinionBlockedByAdmin && (
          <Switch
            on={post.opinionEnabled}
            onChange={(v) => void toggleOpinion(v)}
            label="의견 받기"
            desc="끄면 새 의견은 받지 않고 기존 의견은 그대로 보여요."
          />
        )}
        <OpinionSection post={post} onChanged={reload} />
      </div>
      {confirmDelete && (
        <ConfirmDeleteModal
          title="글을 삭제할까요?"
          body="삭제한 글과 의견은 되돌릴 수 없어요."
          onClose={() => setConfirmDelete(false)}
          onConfirm={async () => {
            try {
              await communityApi.remove(post.id);
              wt.toast("글을 삭제했어요.");
              wt.go("community", { board: post.board });
              return true;
            } catch (e) {
              wt.toast(failureText("삭제하지", toApiError(e)));
              return false;
            }
          }}
        />
      )}
    </div>
  );
}
