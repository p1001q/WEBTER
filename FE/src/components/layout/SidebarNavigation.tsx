"use client";

import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
} from "react";
import type { CategoryId } from "@/api/types";
import { useIndicatorControl } from "@/components/ui/useIndicatorControl";
import { CategoryGlyph } from "@/components/service/CategoryGlyph";
import { Icon } from "@/components/ui/Icon";
import { CATEGORIES } from "@/domain/options";
import { cx } from "@/lib/cx";
import { inListTransition } from "@/lib/listTransition";
import { useActiveSearchTab } from "@/lib/searchTab";
import { useRoute } from "@/lib/useRoute";
import { useCategoryCounts } from "@/lib/useCategoryCounts";
import { useWt } from "@/providers/context";

const label =
  "px-3 pt-5 pb-2 text-12 font-bold text-text-3 @min-[1180px]/shell:pt-3 @min-[1180px]/shell:pb-1";
const itemBase =
  "flex min-h-11 w-full items-center gap-2.5 rounded-md px-3 py-2 text-left text-15 @min-[1180px]/shell:min-h-10 [&_svg]:text-navy";
const cnt = "ml-auto font-mono text-12 text-text-3";
/** 선택된 용도의 글자·아이콘 색(눈에 띄는 색): 놀이 노랑, 창작 보라, 생활 주황, 학습 파랑, 도구 초록, 기타 기존 회색 */
const SIDE_COLOR: Record<string, string> = {
  all: "#35445c",
  play: "#d9a100",
  creative: "#7c4dcc",
  life: "#e8741a",
  learn: "#2f6fd6",
  tools: "#2f9150",
  etc: "#6b6b6b",
};
const itemClass = (on: boolean, ink?: string) =>
  cx(
    itemBase,
    on
      ? cx(
          "bg-card font-bold shadow-[0_0_0_1px_#e8e2d4,0_3px_8px_rgb(36_36_36/0.1)]",
          ink && cx(ink, "[&_svg]:text-current"),
        )
      : "font-medium hover:bg-ink/5",
  );

/**
 * 서비스 용도 목록. 선택 표시(흰 블록)는 용도를 바꾸면 새 위치로 미끄러지고, 선택된 항목을 끌어 옮겨 고를 수도 있다.
 * 위치를 잡기 전(서버 렌더링·첫 페인트)에는 선택된 버튼 자체가 흰 배경을 가진다.
 */
function CategoryList({
  value,
  count,
  onPick,
}: {
  /** 선택된 용도(all·카테고리 id). 용도 목록 화면이 아니면 none */
  value: string;
  count: (id: string) => number | null;
  onPick: (id: string) => void;
}) {
  const root = useRef<HTMLDivElement>(null);
  const pill = useRef<HTMLSpanElement>(null);
  const placed = useRef(false);
  const overlay = useRef<HTMLDivElement>(null);
  const lens = useRef<HTMLDivElement>(null);
  const raf = useRef(0);
  /**
   * 흰 블록이 지나가는 부분의 글자·아이콘만 각 용도의 색으로 바뀌어 보이게 한다. 블록이 움직이는 동안(전환·드래그)
   * 매 프레임 실제 위치를 재서 색 입힌 복제 레이어를 같은 영역만큼 잘라 보여 주고, 멈추면 반복을 끝낸다.
   */
  const syncOverlay = useCallback(() => {
    if (raf.current) return;
    let last = NaN;
    let stable = 0;
    const tick = () => {
      const r = root.current;
      const p = pill.current;
      const o = overlay.current;
      if (!r || !p || !o) {
        raf.current = 0;
        return;
      }
      // 복제 레이어 자신의 영역을 기준으로 잘라야 한다(바깥 영역이 더 커도 어긋나지 않는다)
      const or = o.getBoundingClientRect();
      const pr = p.getBoundingClientRect();
      const top = pr.top - or.top;
      const bottom = or.bottom - pr.bottom;
      o.style.clipPath = `inset(${Math.max(0, top)}px 0 ${Math.max(0, bottom)}px 0 round 6px)`;
      // 돋보기처럼 블록 안에 들어온 글자만 살짝 키운다(잘라낸 창 크기는 그대로, 안쪽 내용만 확대)
      if (lens.current)
        lens.current.style.transformOrigin = `50% ${top + pr.height / 2}px`;
      o.style.opacity = pr.height > 0 && p.style.opacity !== "0" ? "1" : "0";
      const moving =
        "dragging" in r.dataset ||
        p.getAnimations().some((a) => a.playState === "running");
      stable = top === last && !moving ? stable + 1 : 0;
      last = top;
      raf.current = stable < 4 ? requestAnimationFrame(tick) : 0;
    };
    raf.current = requestAnimationFrame(tick);
  }, []);
  useEffect(
    () => () => {
      cancelAnimationFrame(raf.current);
      raf.current = 0;
    },
    [],
  );
  const place = useCallback(
    (animate: boolean) => {
      const r = root.current;
      const p = pill.current;
      const t = r?.querySelector<HTMLElement>(
        '[data-layer="base"] [aria-pressed="true"]',
      );
      if (!r || !p) return;
      p.style.transition = animate ? "" : "none";
      if (!t) {
        p.style.opacity = "0";
      } else {
        p.style.opacity = "1";
        p.style.height = `${t.offsetHeight}px`;
        p.style.transform = `translateY(${t.offsetTop}px)`;
      }
      r.dataset.ready = "";
      if (!animate) void p.offsetHeight;
      syncOverlay();
    },
    [syncOverlay],
  );
  const values = useMemo(() => ["all", ...CATEGORIES.map((c) => c.id)], []);
  const ctl = useIndicatorControl<string>({
    root,
    indicator: pill,
    itemSelector: '[data-layer="base"] button',
    selectedSelector: '[data-layer="base"] [aria-pressed="true"]',
    values,
    value,
    onChange: onPick,
    place,
    axis: "y",
  });
  useLayoutEffect(() => {
    ctl.settle(placed.current);
    placed.current = true;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [value, place]);
  useEffect(() => {
    const r = root.current;
    if (!r) return;
    let size = r.offsetWidth;
    const ro = new ResizeObserver(() => {
      if (r.offsetWidth === size) return;
      size = r.offsetWidth;
      place(false);
    });
    ro.observe(r);
    return () => ro.disconnect();
  }, [place]);
  const item = (on: boolean) =>
    cx(
      itemBase,
      "relative z-10 transition-colors duration-200",
      on
        ? "font-bold group-[:not([data-ready])]/cats:bg-card group-[:not([data-ready])]/cats:shadow-[0_0_0_1px_#e8e2d4,0_3px_8px_rgb(36_36_36/0.1)]"
        : "font-medium hover:bg-ink/5",
    );
  const rows = [
    {
      id: "all",
      label: "전체",
      fg: SIDE_COLOR.all,
      glyph: null as React.ReactNode,
    },
    ...CATEGORIES.map((c) => ({
      id: c.id as string,
      label: c.label,
      fg: SIDE_COLOR[c.id] ?? c.fg,
      glyph: <CategoryGlyph cat={c.id} size={18} />,
    })),
  ];
  return (
    <div
      ref={root}
      role="group"
      aria-label="서비스 용도"
      className="group/cats relative -mx-2 px-2 @min-[1180px]/shell:min-h-0 @min-[1180px]/shell:flex-1 @min-[1180px]/shell:overflow-y-auto"
      {...ctl.rootProps}
      onPointerMove={(e) => {
        ctl.rootProps.onPointerMove(e);
        syncOverlay();
      }}
    >
      <span
        ref={pill}
        aria-hidden="true"
        className="absolute inset-x-2 top-0 rounded-md bg-card opacity-0 shadow-[0_0_0_1px_#e8e2d4,0_3px_8px_rgb(36_36_36/0.1)] transition-[transform,height,opacity] duration-[320ms] ease-[cubic-bezier(0.2,0.8,0.2,1)] motion-reduce:transition-none data-[ghost]:transition-none"
      />
      <div data-layer="base" className="relative z-10">
        {rows.map((r) => (
          <button
            key={r.id}
            type="button"
            className={item(value === r.id)}
            aria-pressed={value === r.id}
            onClick={() => ctl.onItemClick(r.id)}
          >
            {r.glyph}
            {r.label}
            <span className={cnt}>{count(r.id) ?? ""}</span>
          </button>
        ))}
      </div>
      {/* 흰 블록이 덮은 부분만 보이는 색 입힌 복제 레이어(마우스 동작과 읽기 도구에는 없다) */}
      <div
        ref={overlay}
        data-layer="color"
        aria-hidden="true"
        className="pointer-events-none absolute inset-x-2 top-0 z-20 bg-card opacity-0"
      >
        <div ref={lens} className="scale-[1.1] motion-reduce:scale-100">
          {rows.map((r) => (
            <div
              key={r.id}
              className={cx(
                itemBase,
                "[&_svg]:text-current!",
                value === r.id ? "font-bold" : "font-medium",
              )}
              style={{ color: r.fg }}
            >
              {r.glyph}
              {r.label}
              <span className={cnt}>{count(r.id) ?? ""}</span>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

/** 상시 사이드바와 좁은 화면의 메뉴가 같은 탐색·필터 상태를 사용한다. */
export function SidebarNavigation({ onNavigate }: { onNavigate?: () => void }) {
  const wt = useWt();
  const route = useRoute();
  // 홈과 급상승·인기·최신은 같은 용도 필터를 공유한다. 홈에서 고르면 이동하지 않고 홈의 카드·목록이 걸러진다
  const onList =
    route.name === "collection" ||
    route.name === "home" ||
    route.name === "trending" ||
    route.name === "popular" ||
    route.name === "latest";
  // 마이페이지의 내 서비스·저장한 서비스에서는 사이드바가 그 목록의 용도 필터로 동작한다(기본은 전체)
  const onMyList =
    route.name === "mypage" &&
    (!route.query.tab ||
      route.query.tab === "services" ||
      route.query.tab === "saved");
  // 검색 화면은 서비스 탭일 때만 같은 방식으로 동작한다
  const searchTab = useActiveSearchTab();
  const onSearchServices =
    (route.name === "search" && searchTab === "services") ||
    (route.name === "profile" && searchTab === "profile-services");
  const picked =
    onList || onMyList || onSearchServices ? wt.listFilter.cats : null;
  // 실제 서버 연결에서는 서버가 전체 공개 서비스로 센 값을 쓴다(받아 둔 서비스 일부로 세지 않는다)
  const serverCounts = useCategoryCounts();
  const live = wt.publicServices.filter((s) => s.use === "live");
  const goCat = (id: string) => {
    onNavigate?.();
    inListTransition(() =>
      wt.setListFilter((prev) => ({
        ...prev,
        cats: id === "all" ? [] : [id],
      })),
    );
    if (!onList && !onMyList && !onSearchServices) wt.go("trending");
  };
  return (
    <nav
      aria-label="서비스 탐색"
      className="flex min-h-0 flex-1 flex-col px-4 pt-3 pb-4 @min-[1180px]/shell:py-5"
    >
      <div className={cx(label, "shrink-0")}>서비스 용도</div>
      <CategoryList
        value={picked ? (picked[0] ?? "all") : "none"}
        count={(id) =>
          serverCounts
            ? serverCounts.count(id)
            : id === "all"
              ? live.length
              : live.filter((s) => s.cats.includes(id as CategoryId)).length
        }
        onPick={goCat}
      />
      <div
        className={cx(
          label,
          "mt-4 shrink-0 border-t border-border @min-[1180px]/shell:mt-3",
        )}
      >
        내 메뉴
      </div>
      <button
        type="button"
        className={cx(
          "shrink-0",
          itemClass(
            route.name === "mypage" && route.query.tab === "saved",
            "text-[#2c8a52]",
          ),
        )}
        onClick={() => {
          onNavigate?.();
          wt.requireLogin(
            () => wt.go("mypage", { tab: "saved" }),
            "저장한 서비스는 로그인 후 볼 수 있어요.",
          );
        }}
      >
        <Icon name="bookmark" size={18} />
        저장한 서비스
        <span className={cnt}>
          {wt.me ? wt.saves.size : <Icon name="lock" size={13} />}
        </span>
      </button>
      <button
        type="button"
        className={cx(
          "shrink-0",
          itemClass(route.name === "manage", "text-[#2f63d0]"),
        )}
        onClick={() => {
          onNavigate?.();
          wt.requireLogin(
            () => wt.go("manage"),
            "내 서비스 관리는 로그인 후 이용할 수 있어요.",
          );
        }}
      >
        <Icon name="grid" size={18} />내 서비스 관리
        {!wt.me && (
          <span className={cnt}>
            <Icon name="lock" size={13} />
          </span>
        )}
      </button>
    </nav>
  );
}
