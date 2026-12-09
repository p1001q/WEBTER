"use client";

import { useSearchParams } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { realAuth } from "@/api/auth/config";
import type { ReviewRatingFilter, ReviewSort } from "@/api/real/interactionApi";
import { CursorListControls } from "@/components/ui/CursorListControls";
import { useCursorList } from "@/lib/useCursorList";
import { includeFresh } from "@/lib/revealFresh";
import type { Service } from "@/api/types";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import { helpClass } from "@/components/ui/field";
import { Icon } from "@/components/ui/Icon";
import { ScrollPanel } from "@/components/ui/ScrollPanel";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { listScrollClass } from "@/components/ui/listPanel";
import { PanelEmpty } from "@/components/ui/PanelEmpty";
import { Note } from "@/components/ui/Note";
import { GRADE_LABEL } from "@/domain/review";
import { POLICY } from "@/domain/policy";
import { cx } from "@/lib/cx";
import { useTween } from "@/lib/useTween";
import { isMaker } from "@/domain/maker";
import { useWt } from "@/providers/context";
import { GRADE_INK } from "./GradeBadge";
import { RatingVote, RetryMyReview } from "./RatingVote";
import { ReviewListSkeleton } from "./ReviewListSkeleton";
import { byRecommendation } from "@/domain/mockReviewAccess";
import { RatioBar } from "./RatioBar";
import { ReviewForm } from "./ReviewForm";
import { ReviewItem } from "./ReviewItem";

/** 서비스 상세의 리뷰 탭: 평가 요약, 작성 폼(권한별), 리뷰 목록 */
export function ReviewSection({
  s,
  loading = false,
}: {
  s: Service;
  /** 리뷰 목록을 불러오는 중이면 자리 표시를 보인다(API 연동 때 연결) */
  loading?: boolean;
}) {
  const wt = useWt();
  const agg = wt.agg(s);
  const ratioShown = useTween(agg.ratio ?? 0, 650);
  const upShown = useTween(agg.up, 600);
  const downShown = useTween(agg.down, 600);
  const noneShown = useTween(agg.none, 600);
  const [sort, setSort] = useState<ReviewSort>("RECOMMENDED");
  const [rating, setRating] = useState<ReviewRatingFilter>("ALL");
  const loadReviews = wt.loadReviews;
  const load = useCallback(
    (cursor?: string) => loadReviews(s.id, sort, cursor, rating),
    [loadReviews, s.id, sort, rating],
  );
  const page = useCursorList(
    `${s.id}:${sort}:${rating}:${wt.me?.id ?? "guest"}`,
    wt.reviewRevision(s.id),
    realAuth && wt.sessionReady,
    load,
  );
  const byId = new Map(
    wt.reviews.filter((r) => r.sid === s.id).map((r) => [r.id, r]),
  );
  // 알림·내 활동 링크가 가리키는 리뷰가 불러온 목록 밖에 있으면 그 한 건만 받아 맨 위에 놓는다
  const focusId = /^review-(\d+)$/.exec(
    useSearchParams().get("focus") ?? "",
  )?.[1];
  const [pinned, setPinned] = useState<string>();
  const located = useRef<string>(undefined);
  const { locateReview, toast } = wt;
  useEffect(() => {
    if (!realAuth || !focusId || !wt.sessionReady || page.loading || page.error)
      return;
    if (page.ids.includes(focusId) || located.current === focusId) return;
    located.current = focusId;
    void locateReview(s.id, focusId).then((ok) => {
      if (ok) setPinned(focusId);
      else toast("이 리뷰는 삭제되었거나 비공개라 더 이상 볼 수 없어요.");
    });
  }, [
    focusId,
    locateReview,
    page.error,
    page.ids,
    page.loading,
    s.id,
    toast,
    wt.sessionReady,
  ]);
  const base = realAuth ? includeFresh(byId, page.ids) : [...byId.values()];
  const pinnedReview = pinned ? byId.get(pinned) : undefined;
  const list =
    pinnedReview && !base.some((r) => r.id === pinnedReview.id)
      ? [pinnedReview, ...base]
      : base;
  // 평가 필터: 서버가 전체 리뷰에 적용해 주고, 방금 쓴 리뷰처럼 화면에서 보태진 것도 같은 기준으로 거른다
  const filtered =
    rating === "ALL"
      ? list
      : list.filter((r) => r.rate === (rating === "RECOMMEND" ? "up" : "down"));
  // 목업은 화면에 있는 리뷰를 직접 정렬한다(서버 연동은 서버가 정렬해 준 순서를 그대로 쓴다)
  const shown = realAuth
    ? filtered
    : sort === "RECOMMENDED"
      ? [...filtered].sort(byRecommendation)
      : [...filtered].sort((a, b) =>
          sort === "OLDEST"
            ? a.date.localeCompare(b.date)
            : b.date.localeCompare(a.date),
        );
  const isOwner = isMaker(s, wt.me?.id, wt.myTeamIds);
  const myReview = realAuth
    ? wt.myReview(s.id)
    : wt.me && list.find((r) => r.a.uid === wt.me!.id && r.a.kind !== "guest");
  const guestDone = !wt.me && wt.guestReviewed.has(s.id);
  const formBox = "my-6 flex flex-col gap-3";
  let form;
  const myReviewStatus = realAuth ? wt.myReviewStatus(s.id) : "ready";
  if (isOwner)
    form = (
      <Note className="my-5">
        <Icon name="info" size={16} />
        제작자는 본인 서비스에 리뷰를 쓸 수 없어요. 리뷰에 답글을 남겨 주세요.
      </Note>
    );
  else if (myReviewStatus === "error")
    form = (
      <div className="my-5">
        <RetryMyReview sid={s.id} />
      </div>
    );
  else if (realAuth && (!wt.sessionReady || myReviewStatus !== "ready"))
    form = null;
  else if (myReview)
    form = (
      <Note tone="navy" className="my-5">
        <Icon name="check" size={16} />이 서비스에 리뷰를 남겼어요. 리뷰는
        서비스당 1개예요.
        {realAuth && !list.some((r) => r.id === myReview.id) && (
          <span className="flex gap-2">
            {myReview.permissions?.canEdit && (
              <Button
                size="sm"
                variant="ghost"
                onClick={() =>
                  wt.setModal({ type: "review", sid: s.id, review: myReview })
                }
              >
                내 리뷰 수정
              </Button>
            )}
            {myReview.permissions?.canDelete && (
              <Button
                size="sm"
                variant="ghost"
                onClick={() =>
                  wt.setModal({ type: "delete-review", rid: myReview.id })
                }
              >
                내 리뷰 삭제
              </Button>
            )}
          </span>
        )}
      </Note>
    );
  else if (wt.me)
    form = (
      <div className={formBox} data-component="review-form" data-role="member">
        <ReviewForm
          s={s}
          role="member"
          syncRate={wt.myVote(s.id)}
          onRate={
            realAuth
              ? undefined
              : (r) => wt.setVote(s.id, r === "none" ? null : r)
          }
          onSubmit={(v) => wt.addReview(s, "member", v)}
        />
      </div>
    );
  else if (s.allowGuest && !guestDone)
    form = (
      <div className={formBox} data-component="review-form" data-role="guest">
        <ReviewForm
          s={s}
          role="guest"
          onSubmit={(v) => wt.addReview(s, "guest", v)}
        />
      </div>
    );
  else if (guestDone)
    form = (
      <Note className="my-5">
        <Icon name="check" size={16} />
        비회원 리뷰를 남겼어요. 비회원 리뷰는 수정할 수 없어요.
      </Note>
    );
  else
    form = (
      <div
        className={`${boxClass} my-6 flex flex-wrap items-center gap-3 px-6 py-4`}
        data-component="review-gate"
      >
        <Icon name="lock" size={18} />
        <p className="m-0 min-w-[200px] flex-1 text-14 text-text-2">
          이 서비스는 회원만 리뷰를 남길 수 있어요. 로그인하고 좋아요·아쉬워요를
          남겨 주세요.
        </p>
        <Button
          size="sm"
          onClick={() =>
            wt.requireLogin(() => {}, "리뷰를 남기려면 로그인이 필요해요.")
          }
        >
          로그인하고 리뷰 쓰기
        </Button>
      </div>
    );
  return (
    <div data-component="review-section">
      <div className="grid grid-cols-[240px_minmax(0,300px)_1fr] items-start gap-8 border-b border-border py-6 @max-[860px]/app:grid-cols-1 @max-[860px]/app:gap-4">
        <div className="flex flex-col gap-2">
          <span className={helpClass}>평가</span>
          <span
            key={agg.grade}
            className={cx(
              "animate-fade text-28 font-extrabold tracking-[-0.02em] transition-colors duration-300",
              GRADE_INK[agg.grade],
            )}
          >
            {GRADE_LABEL[agg.grade]}
          </span>
          <span className={helpClass}>
            좋아요+아쉬워요 {agg.n}개 기준
            {agg.grade === "few" &&
              ` · ${POLICY.reviewMinForGrade}개부터 등급 표시`}
          </span>
        </div>
        <div className="flex flex-col gap-1.5">
          <div className="text-13">
            <b>
              좋아요 비율{" "}
              {agg.ratio == null ? "–" : `${Math.round(ratioShown)}%`}
            </b>
          </div>
          <RatioBar up={agg.up} down={agg.down} />
          <div className="flex flex-wrap gap-4 text-13 text-text-3 [&>span]:inline-flex [&>span]:items-center [&>span]:gap-1">
            <span>
              <Icon name="heart" size={14} />
              좋아요 {Math.round(upShown)}
            </span>
            <span>
              <Icon name="heartBroken" size={14} />
              아쉬워요 {Math.round(downShown)}
            </span>
            <span>
              <Icon name="minus" size={14} />
              미설정 {Math.round(noneShown)}
            </span>
          </div>
          <span className={helpClass}>미설정 평가는 등급 산정에서 제외</span>
        </div>
        <RatingVote s={s} />
      </div>
      {form}
      <div className="flex flex-wrap items-center justify-between gap-2 pb-2">
        <SegmentedControl<ReviewSort>
          label="리뷰 정렬"
          value={sort}
          onChange={setSort}
          options={[
            ["RECOMMENDED", "추천순"],
            ["LATEST", "최신순"],
            ["OLDEST", "과거순"],
          ]}
        />
        <SegmentedControl<ReviewRatingFilter>
          label="리뷰 평가 필터"
          value={rating}
          onChange={setRating}
          compact
          iconOnlyOnNarrow
          options={[
            ["ALL", "All"],
            ["RECOMMEND", "좋아요", "heart"],
            ["NOT_RECOMMEND", "아쉬워요", "heartBroken"],
          ]}
        />
      </div>
      {loading ||
      (realAuth && (!wt.sessionReady || page.loading) && !list.length) ? (
        <ReviewListSkeleton />
      ) : filtered.length || (!realAuth && rating === "ALL" && agg.total) ? (
        <ScrollPanel className={listScrollClass} data-component="review-list">
          {shown.map((r) => (
            <ReviewItem key={r.id} r={r} s={s} />
          ))}
          {realAuth && (
            <CursorListControls
              auto
              label="리뷰 더 보기"
              error={page.error}
              hasMore={page.hasMore}
              pending={page.loading || page.morePending}
              loadMore={page.loadMore}
              retry={page.retry}
            />
          )}
        </ScrollPanel>
      ) : !page.error ? (
        <PanelEmpty>
          {rating !== "ALL"
            ? "이 평가의 리뷰가 아직 없어요."
            : isOwner
              ? "아직 리뷰가 없어요. 리뷰가 등록되면 답글을 남길 수 있어요."
              : "아직 리뷰가 없어요. 첫 리뷰를 남겨 보세요."}
        </PanelEmpty>
      ) : realAuth ? (
        // 첫 조회가 실패하면 빈 목록 대신 오류와 다시 시도를 보인다
        <CursorListControls
          label="리뷰 더 보기"
          error={page.error}
          hasMore={false}
          pending={page.loading || page.morePending}
          loadMore={page.loadMore}
          retry={page.retry}
        />
      ) : null}
    </div>
  );
}
