"use client";

import { useState, type MouseEvent } from "react";
import type { Service } from "@/api/types";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { cx } from "@/lib/cx";
import { PreviewInner } from "./PreviewInner";
import { ServiceThumb } from "./ServiceThumb";

/** 카드에 마우스를 올리거나 포커스가 들어오면(터치 기기는 항상) 보이는 요소 */
const onHover =
  "opacity-0 transition-opacity duration-150 group-hover/card:opacity-100 group-has-[:focus-visible]/card:opacity-100 group-data-[hover]/card:opacity-100 [@media(hover:none)]:opacity-100";

/**
 * 서비스 카드의 이미지 영역.
 * - 상세에 등록한 이미지가 2장 이상이면 확대 없이 좌우 화살표로 순환하며 넘긴다(1→2→3→1, 반대 방향도 순환).
 *   화살표·현재/전체는 카드에 마우스를 올렸을 때만 보이고, 누르면 상세로 이동하지 않고 사진만 바뀐다.
 * - 이미지가 1장이거나 없으면 호버 시 카드 안의 사진만 살짝 확대한다(카드 외곽·정보는 그대로).
 * 이미지를 넘겨도 조회 수·이용하기 수는 늘지 않는다(집계 호출이 없다).
 */
export function ServiceCardImage({
  s,
  down,
  inert,
  ranked,
}: {
  s: Service;
  down?: boolean;
  inert?: boolean;
  /** 1~3위 카드. 순위 색 테두리를 이미지 영역에만 두른다 */
  ranked?: boolean;
}) {
  const count = s.previews?.count ?? 0;
  const multi = count >= 2;
  const [index, setIndex] = useState(0);
  const step = (delta: number) => (event: MouseEvent) => {
    event.preventDefault();
    event.stopPropagation();
    // 마우스로 누른 뒤 포커스가 남아 화살표가 계속 보이지 않도록 한다(detail 0 인 키보드 활성화는 포커스를 유지한다)
    if (event.detail > 0) (event.currentTarget as HTMLElement).blur();
    setIndex((i) => (i + delta + count) % count);
  };
  return (
    <div
      className={cx(
        "relative order-1 block overflow-hidden",
        ranked && "rank-frame",
      )}
      inert={inert}
    >
      <RouteLink
        to="detail"
        params={{ id: s.id }}
        tabIndex={-1}
        aria-hidden="true"
        className="block"
      >
        {multi ? (
          <div
            className="relative aspect-(--aspect-thumb) overflow-hidden bg-light"
            data-card-slides={count}
          >
            <PreviewInner s={s} i={index} />
          </div>
        ) : (
          <div
            className={cx(
              "transition-transform duration-300 ease-out group-hover/card:scale-[1.06] group-focus-within/card:scale-[1.06] group-data-[hover]/card:scale-[1.06] motion-reduce:transition-none motion-reduce:group-hover/card:scale-100",
              down && "opacity-70",
            )}
            data-card-zoom=""
          >
            <ServiceThumb s={s} className={down ? "opacity-70" : undefined} />
          </div>
        )}
      </RouteLink>
      {multi && (
        <>
          <button
            type="button"
            className={cx(
              "group/arrow absolute inset-y-0 left-0 flex w-14 items-center justify-start pl-2 text-[#8a8a8a]",
              onHover,
            )}
            aria-label={`${s.name} 이전 사진`}
            onClick={step(-1)}
          >
            <span className="grid size-8 place-items-center rounded-full border border-transparent transition-colors group-hover/arrow:border-ink/15 group-hover/arrow:bg-white/85 group-hover/arrow:text-ink">
              <Icon name="chevLeft" size={20} stroke={1.8} />
            </span>
          </button>
          <button
            type="button"
            className={cx(
              "group/arrow absolute inset-y-0 right-0 flex w-14 items-center justify-end pr-2 text-[#8a8a8a]",
              onHover,
            )}
            aria-label={`${s.name} 다음 사진`}
            onClick={step(1)}
          >
            <span className="grid size-8 place-items-center rounded-full border border-transparent transition-colors group-hover/arrow:border-ink/15 group-hover/arrow:bg-white/85 group-hover/arrow:text-ink">
              <Icon name="chevRight" size={20} stroke={1.8} />
            </span>
          </button>
          <span
            data-nosnippet=""
            className={cx(
              "pointer-events-none absolute bottom-2 left-1/2 -translate-x-1/2 text-12 font-semibold text-[#8a8a8a] [text-shadow:0_0_3px_#fff,0_0_6px_#fff]",
              onHover,
            )}
            aria-live="polite"
          >
            {index + 1}/{count}
          </span>
        </>
      )}
    </div>
  );
}
