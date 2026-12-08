"use client";

import { useEffect } from "react";
import type { Service } from "@/api/types";
import {
  RetryMyReview,
  useServiceRating,
} from "@/components/review/RatingVote";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { ownServiceLabel } from "@/domain/maker";
import { MakerLink } from "@/components/service/MakerLink";
import { ServiceIcon } from "@/components/service/ServiceIcon";
import { fmt } from "@/domain/format";
import { CAT, OPTL } from "@/domain/options";
import { useOwnPageview } from "@/components/analytics/useOwnAnalytics";
import { ShareButton } from "@/components/share/ShareButton";
import { shareVersion } from "@/domain/shareLink";
import { cx } from "@/lib/cx";
import { pathFor } from "@/lib/routes";
import { useWt } from "@/providers/context";

const meta =
  "mr-3 inline-flex items-center gap-1 border-r border-border pr-3 last:border-r-0";
/** 상세 버튼 줄의 아이콘 버튼: 테두리·배경 없이 아이콘만 둔다 */
const iconAction =
  "grid h-11 w-full place-items-center rounded-md border-0 bg-transparent p-0 transition-colors aria-disabled:cursor-not-allowed aria-disabled:opacity-40 hover:bg-ink/5";

/** 상세 상단: 아이콘·이름·분류·메타·제작자와 이용하기·좋아요·저장 */
export function ServiceOverview({
  s,
  isOwner,
}: {
  s: Service;
  isOwner: boolean;
}) {
  const wt = useWt();
  const saved = wt.saves.has(s.id);
  const down = s.use === "stop";
  const rating = useServiceRating(s);
  const recommended = rating.current === "up";
  const count = wt.agg(s).up;
  const { loadMyReview } = wt;
  useOwnPageview("SERVICE", s.pub === "public" ? s.id : null);
  useEffect(() => {
    void loadMyReview(s.id);
  }, [loadMyReview, s.id]);
  const save = () => {
    if (isOwner) return;
    wt.requireLogin(
      () => wt.toggleSave(s.id),
      "저장은 로그인한 회원만 할 수 있어요.",
    );
  };
  return (
    <div className="grid grid-cols-[minmax(0,1fr)_var(--spacing-detail-cta)] items-start gap-12 @max-[860px]/app:grid-cols-1 @max-[860px]/app:gap-6">
      <div className="flex min-w-0 flex-col gap-4">
        <div className="flex min-w-0 items-start gap-6 @max-[560px]/app:gap-4">
          <ServiceIcon s={s} size={96} />
          <div className="flex min-w-0 flex-1 flex-col gap-2.5">
            <h1 className="m-0 text-34 leading-[1.2] font-extrabold tracking-[-0.03em] [overflow-wrap:anywhere] @max-[560px]/app:text-[25px]">
              {s.name}
            </h1>
            <div className="flex flex-wrap gap-x-2 text-14 text-text-3">
              {s.cats.map((c) => (
                <RouteLink
                  key={c}
                  to="latest"
                  params={{ cat: c }}
                  className="hover:text-ink hover:underline"
                >
                  #{CAT[c].label}
                </RouteLink>
              ))}
            </div>
            <p className="m-0 text-[16.5px] text-pretty text-text-2 @max-[560px]/app:text-15">
              {s.tagline}
            </p>
          </div>
        </div>
        <div className="grid grid-cols-[96px_minmax(0,1fr)] items-center gap-x-6 @max-[560px]/app:gap-x-4">
          <MakerLink
            s={s}
            className="group inline-flex min-w-0 items-center justify-center gap-1.5 text-14 text-ink"
          />
          <div className="flex flex-wrap gap-y-1.5 text-13 text-text-3">
            <span className={meta}>
              <Icon
                name={
                  s.devices.length > 1
                    ? "globe"
                    : s.devices[0] === "pc"
                      ? "desktop"
                      : "phone"
                }
                size={14}
              />
              <b className="font-semibold text-ink">
                {s.devices.map((d) => OPTL.devices[d]).join(" · ")}
              </b>
            </span>
            <span className={meta}>{OPTL.price[s.price]}</span>
            <span className={meta}>
              {s.team ? (
                <>
                  팀 ·{" "}
                  <b className="font-semibold text-ink [overflow-wrap:anywhere]">
                    {s.team.name}
                  </b>
                </>
              ) : (
                "개인"
              )}
            </span>
            <span className={meta}>{OPTL.type[s.type]}</span>
            <span className={meta}>
              {s.langs.map((l) => OPTL.langs[l]).join(" · ")}
            </span>
          </div>
        </div>
      </div>
      <div
        className="flex flex-col gap-2"
        data-nosnippet=""
        data-component="detail-cta"
      >
        <Button
          className="h-[52px]! w-full rounded-md! text-16!"
          disabled={down}
          onClick={() => wt.launch(s, "detail")}
          aria-label={`${s.name} 이용하기 (새 탭에서 열림)`}
        >
          이용하기 <Icon name="external" size={17} stroke={2} />
        </Button>
        <div
          className="grid grid-flow-col auto-cols-fr gap-1"
          data-component="detail-icons"
        >
          <button
            type="button"
            className={cx(
              iconAction,
              recommended ? "text-like" : "text-text-3 hover:text-ink",
            )}
            aria-pressed={recommended}
            aria-disabled={!!rating.disabledReason}
            aria-label={`좋아요 ${fmt(count)}개`}
            data-tip={rating.disabledReason ?? `좋아요 ${fmt(count)}`}
            onClick={() =>
              rating.disabledReason
                ? wt.toast(rating.disabledReason)
                : rating.select("up")
            }
          >
            <Icon name="heart" size={24} fill={recommended} />
          </button>
          <button
            type="button"
            className={cx(
              iconAction,
              saved ? "text-save" : "text-text-3 hover:text-ink",
            )}
            aria-pressed={saved}
            aria-label={saved ? "저장됨" : "저장"}
            aria-disabled={isOwner}
            data-tip={
              isOwner
                ? `${ownServiceLabel(s)}는 저장할 수 없어요`
                : saved
                  ? "저장 해제"
                  : "저장"
            }
            onClick={() =>
              isOwner
                ? wt.toast(`${ownServiceLabel(s)}는 저장할 수 없어요`)
                : save()
            }
          >
            <Icon name="bookmark" size={24} fill={saved} />
          </button>
          <button
            type="button"
            className={cx(iconAction, "text-text-3 hover:text-ink")}
            aria-label="링크 복사"
            data-tip="링크 복사"
            onClick={() => wt.copyLink(s)}
          >
            <Icon name="copy" size={22} />
          </button>
          <ShareButton
            iconOnly
            iconSize={20}
            iconStroke={2}
            className="h-11! w-full! rounded-md! border-0! bg-transparent! p-0! text-text-3! hover:bg-ink/5! hover:text-ink!"
            target={{
              type: "service",
              id: s.id,
              path: pathFor("detail", { id: s.id, v: shareVersion(s) }),
              title: s.name,
              isPublic: s.pub === "public",
              campaignOwner: isOwner && !s.team,
              promo: {
                name: s.name,
                tagline: s.tagline,
                thumbUrl: s.thumbImg ?? null,
              },
            }}
          />
          {s.github ? (
            <button
              type="button"
              className={cx(iconAction, "text-text-3 hover:text-ink")}
              aria-label="소스 보기"
              data-tip="소스 보기"
              onClick={() => wt.openSource(s)}
            >
              <Icon name="code" size={22} />
            </button>
          ) : null}
        </div>
        {wt.me && wt.myReviewStatus(s.id) === "error" && (
          <RetryMyReview sid={s.id} />
        )}
        {isOwner && (
          <p className="m-0 text-12 text-muted">
            {s.team
              ? "소속 팀의 서비스에는 역할과 상관없이 평가와 저장을 할 수 없어요."
              : "본인 서비스에는 평가와 저장을 할 수 없어요."}
          </p>
        )}
        <p className="mt-0.5 mb-0 text-12 leading-[1.5] text-muted">
          외부 사이트로 연결되며 해당 서비스의 약관과 개인정보 처리는 제작자
          기준입니다.
        </p>
      </div>
    </div>
  );
}
