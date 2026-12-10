"use client";

import type { ReactNode } from "react";
import type { Price, Service } from "@/api/types";
import { GradeBadge } from "@/components/review/GradeBadge";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { CAT, OPTL } from "@/domain/options";
import { useOwnImpressionRef } from "@/components/analytics/useOwnAnalytics";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";
import { ServiceCardImage } from "./ServiceCardImage";
import { ServiceReactions } from "./ServiceReactions";
import { StatusBadge } from "./StatusBadge";

export interface ServiceItemProps {
  s: Service;
  rank?: number;
  /** 마우스를 올린 것처럼 보여준다(화면 비교용) */
  hover?: boolean;
  /** 저장을 해제하면 항목이 사라지는 목록(저장한 서비스)에서 해제 전에 묻는다 */
  confirmUnsave?: boolean;
}

const PRICE_COLOR: Record<Price, string> = {
  free: "text-price-free",
  partial: "text-price-partial",
  paid: "text-price-paid",
};

interface ServiceCardProps extends ServiceItemProps {
  /** 서비스 이름의 제목 수준. 앞에 h2 가 없는 화면(h1 바로 아래)에서는 h2 로 둔다 */
  heading?: "h2" | "h3";
  previewOnly?: boolean;
  /** 서비스 등록 미리보기처럼 아직 평가가 있을 수 없는 카드에서는 평가 표시를 뺀다 */
  hideRating?: boolean;
  footerStart?: ReactNode;
  /** 이용하기 버튼 자리에 대신 놓을 버튼(하입 관리 같은 관리 화면). 주면 하단 평가·좋아요·저장 줄도 뺀다 */
  action?: ReactNode;
  /** 호버할 때 보이는 무료·유료 표시를 숨긴다(관리 화면) */
  hidePrice?: boolean;
  /** `action` 위에 놓을 보조 정보 */
  actionNote?: ReactNode;
}

/** 카드형 서비스 항목 */
export function ServiceCard({
  s,
  rank,
  hover,
  heading: Heading = "h3",
  previewOnly,
  hideRating,
  footerStart,
  confirmUnsave,
  action,
  actionNote,
  hidePrice,
}: ServiceCardProps) {
  const wt = useWt();
  const impressionRef = useOwnImpressionRef(s.id, previewOnly);
  const agg = wt.agg(s);
  const down = s.use === "stop";
  // 1~3위는 숫자 배지 대신 카드 테두리로 보이고, 화면 읽기 프로그램에는 순위를 읽어 준다
  const top = rank != null && rank >= 1 && rank <= 3;
  return (
    <article
      ref={impressionRef}
      className={cx(
        "group/card relative flex min-w-0 flex-col overflow-hidden rounded-sm bg-card shadow-card transition-[translate,box-shadow] duration-200 hover:-translate-y-1.5 hover:shadow-hover data-[hover]:shadow-hover",
      )}
      data-hover={hover ? "" : undefined}
      data-rank={top ? rank : undefined}
      data-sid={s.id}
    >
      <div className="order-2 flex flex-1 flex-col">
        <RouteLink
          inert={previewOnly}
          to="detail"
          params={{ id: s.id }}
          className="flex flex-1 flex-col text-inherit focus-visible:outline-offset-[-2px]"
        >
          <div className="flex flex-1 flex-col gap-1.5 px-4 pt-4 pb-3.5">
            <div className="flex min-w-0 items-center gap-2 text-12 text-muted">
              {/* 용도는 몇 개든 모두 #용도로 보여 준다 */}
              <span className="min-w-0 truncate">
                {s.cats.map((id) => `#${CAT[id].label}`).join(" ")}
              </span>
              {down && <StatusBadge kind="stop" />}
              <span
                className={cx(
                  hidePrice && "hidden",
                  PRICE_COLOR[s.price],
                  "ml-auto font-semibold opacity-0 transition-opacity duration-[180ms] group-hover/card:opacity-100 group-focus-within/card:opacity-100 group-data-[hover]/card:opacity-100 @max-[560px]/app:hidden [@media(hover:none)]:hidden",
                )}
              >
                {OPTL.price[s.price]}
              </span>
            </div>
            <Heading
              className="m-0 truncate text-16 leading-[1.35] font-bold tracking-[-0.01em]"
              title={s.name}
            >
              {s.name}
            </Heading>
            <p className="m-0 line-clamp-2 min-h-[2.9em] text-14 leading-[1.45] text-text-2 @max-[560px]/app:text-16">
              {s.tagline}
            </p>
          </div>
        </RouteLink>
        <div className="flex justify-end px-4 pb-3.5" inert={previewOnly}>
          {actionNote ? (
            // 시간 같은 보조 정보는 버튼과 가운데를 맞춘다
            <div className="flex flex-col items-center gap-1.5">
              {actionNote}
              {action}
            </div>
          ) : null}
          {actionNote
            ? null
            : (action ?? (
                <button
                  type="button"
                  className={cx(
                    "inline-flex h-ctl-sm items-center gap-1 rounded-pill border-0 px-3 text-[12.5px] font-semibold text-white transition-colors duration-150 disabled:cursor-not-allowed disabled:bg-[#8d8d8d]",
                    top ? "rank-launch" : "bg-launch-bg hover:bg-navy-700",
                  )}
                  disabled={down}
                  aria-label={`${s.name} 이용하기 (새 탭)`}
                  title={down ? "지금은 이용할 수 없어요" : undefined}
                  onClick={(e) => {
                    e.stopPropagation();
                    wt.launch(s, "card");
                  }}
                >
                  이용하기 <Icon name="external" size={13} stroke={2} />
                </button>
              ))}
        </div>
      </div>
      <ServiceCardImage s={s} down={down} inert={previewOnly} ranked={top} />
      {!action && (
        <div className="order-3 flex min-h-11 items-center gap-1 border-t border-light px-4 py-2 text-[12.5px]">
          {/* 미리보기 카드에서도 footerStart(임시 저장 버튼 등)는 눌러야 하므로 inert 로 막지 않는다 */}
          {footerStart}
          <div
            className="flex min-w-0 flex-1 items-center gap-1"
            inert={previewOnly}
          >
            {top && <span className="sr-only">{rank}위</span>}
            {!hideRating && (
              <GradeBadge grade={agg.grade} count={agg.total} size="lg" />
            )}
            <ServiceReactions
              s={s}
              confirmUnsave={confirmUnsave}
              className="-mr-1.5 ml-auto"
            />
          </div>
        </div>
      )}
    </article>
  );
}
