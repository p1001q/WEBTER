"use client";

import { useCallback, useEffect, useLayoutEffect, useRef } from "react";
import { cx } from "@/lib/cx";
import { Icon, type IconName } from "./Icon";
import { useIndicatorControl } from "./useIndicatorControl";

interface SegmentedControlProps<T extends string> {
  value: T;
  /** [값, 라벨, 아이콘(선택)] */
  options: readonly (readonly [T, string, IconName?])[];
  onChange: (v: T) => void;
  label: string;
  /** 아이콘이 있는 좁은 버튼(좌우 여백 10px) */
  compact?: boolean;
  /** 좁은 화면(560px 이하)에서는 아이콘만 보인다. 이름은 접근성 라벨로 남는다 */
  iconOnlyOnNarrow?: boolean;
  className?: string;
}

/**
 * 선택 표시 알약의 색은 기본이 곤색이고, 부모가 `--seg-pill` 값을 주면 그 색을 쓴다(예: 인기 기간 토글).
 * 선택 표시(검정 알약)는 선택이 바뀌면 새 위치로 미끄러진다. 위치는 DOM 에서 직접 재서 옮기고,
 * 위치를 잡기 전(서버 렌더링·첫 페인트)에는 선택된 버튼 자체가 배경을 가진다.
 */
export function SegmentedControl<T extends string>({
  value,
  options,
  onChange,
  label,
  compact,
  iconOnlyOnNarrow,
  className,
}: SegmentedControlProps<T>) {
  // 선택지가 둘이면 어디를 눌러도(이미 선택된 쪽도) 다른 쪽으로 바뀌는 토글로 통일한다
  const flip = options.length === 2;
  const wrap = useRef<HTMLDivElement>(null);
  const pill = useRef<HTMLSpanElement>(null);
  const placed = useRef(false);
  const overlay = useRef<HTMLDivElement>(null);
  const raf = useRef(0);
  /**
   * 검정 표시자가 지나가는 부분의 글자만 흰색으로 보이게 한다. 표시자가 움직이는 동안(선택 전환·드래그·튕김)
   * 매 프레임 실제 위치를 재서 흰 글자 레이어를 같은 영역만큼 잘라 보여 준다. 위치가 멈추면 반복을 끝낸다.
   */
  const syncOverlay = useCallback(() => {
    if (raf.current) return;
    let last = NaN;
    let stable = 0;
    const tick = () => {
      const w = wrap.current;
      const p = pill.current;
      const o = overlay.current;
      if (!w || !p || !o) {
        raf.current = 0;
        return;
      }
      const wr = w.getBoundingClientRect();
      const pr = p.getBoundingClientRect();
      const left = pr.left - wr.left;
      const right = wr.right - pr.right;
      o.style.clipPath = `inset(0 ${Math.max(0, right)}px 0 ${Math.max(0, left)}px round 9999px)`;
      o.style.opacity = pr.width > 0 ? "1" : "0";
      // 표시자 전환·애니메이션이 진행 중이거나 드래그 중이면 위치가 잠깐 같아 보여도 계속 따라간다
      const moving =
        "dragging" in w.dataset ||
        p.getAnimations().some((a) => a.playState === "running");
      stable = left === last && !moving ? stable + 1 : 0;
      last = left;
      raf.current = stable < 4 ? requestAnimationFrame(tick) : 0;
    };
    raf.current = requestAnimationFrame(tick);
  }, []);
  useEffect(
    () => () => {
      // 개발 모드에서 effect 가 두 번 돌 때 취소한 프레임 번호가 남아 다음 동기화를 막지 않게 비운다
      cancelAnimationFrame(raf.current);
      raf.current = 0;
    },
    [],
  );
  const place = useCallback(
    (animate: boolean) => {
      const w = wrap.current;
      const p = pill.current;
      const b = w?.querySelector<HTMLElement>('[aria-pressed="true"]');
      if (!w || !p || !b) return;
      p.style.transition = animate ? "" : "none";
      p.style.width = `${b.offsetWidth}px`;
      p.style.transform = `translateX(${b.offsetLeft}px)`;
      w.dataset.ready = "";
      if (!animate) void p.offsetWidth;
      syncOverlay();
    },
    [syncOverlay],
  );
  const values = options.map(([v]) => v);
  const ctl = useIndicatorControl<T>({
    root: wrap,
    indicator: pill,
    itemSelector: "button",
    selectedSelector: '[aria-pressed="true"]',
    values,
    value,
    onChange,
    place,
    cycle: !flip,
  });
  // 선택이 바뀌면 미끄러지고, 첫 위치 잡기는 애니메이션 없이 한다
  useLayoutEffect(() => {
    ctl.settle(placed.current);
    placed.current = true;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [value, place]);
  // 크기가 바뀔 때(글꼴 로딩 등)는 애니메이션 없이 따라간다. 관찰을 시작할 때 한 번 불리는 것은 건너뛴다
  useEffect(() => {
    const w = wrap.current;
    if (!w) return;
    let size = w.offsetWidth;
    const ro = new ResizeObserver(() => {
      if (w.offsetWidth === size) return;
      size = w.offsetWidth;
      place(false);
    });
    ro.observe(w);
    return () => ro.disconnect();
  }, [place]);
  return (
    <div
      ref={wrap}
      className={cx(
        "relative inline-flex gap-0.5 overflow-hidden rounded-pill border border-border bg-card p-[3px] [&:not([data-ready])_[aria-pressed=true]]:bg-(--seg-pill,var(--color-navy)) [&:not([data-ready])_[aria-pressed=true]]:text-white",
        flip && "cursor-pointer",
        className,
      )}
      role="group"
      aria-label={label}
      {...ctl.rootProps}
      onPointerMove={(e) => {
        ctl.rootProps.onPointerMove(e);
        syncOverlay();
      }}
      onClick={
        flip
          ? () => onChange(options[value === options[0][0] ? 1 : 0][0])
          : undefined
      }
    >
      <span
        ref={pill}
        aria-hidden="true"
        className="absolute top-[3px] bottom-[3px] left-0 rounded-pill bg-(--seg-pill,var(--color-navy)) transition-[transform,width] duration-[280ms] ease-[cubic-bezier(0.34,1.4,0.64,1)] motion-reduce:transition-none"
        style={{ width: 0 }}
      />
      {options.map(([v, text, icon]) => (
        <button
          key={v}
          type="button"
          className={cx(
            "relative inline-flex h-ctl-sm items-center gap-1.5 rounded-pill text-13 font-semibold transition-colors duration-200",
            compact ? "px-2.5" : "px-3.5",
            "text-muted",
          )}
          aria-pressed={value === v}
          aria-label={iconOnlyOnNarrow ? text : undefined}
          title={iconOnlyOnNarrow ? text : undefined}
          onClick={flip ? undefined : () => ctl.onItemClick(v)}
        >
          {icon && <Icon name={icon} size={15} />}
          {iconOnlyOnNarrow ? (
            <span className="@max-[560px]/app:hidden">{text}</span>
          ) : (
            text
          )}
        </button>
      ))}
      {/* 표시자 위로 보이는 흰 글자. 표시자 영역만 잘라 보여 글자색이 표시자와 함께 자연스럽게 바뀐다 */}
      <div
        ref={overlay}
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 inline-flex gap-0.5 p-[3px] opacity-0"
        style={{ clipPath: "inset(0 100% 0 0)" }}
      >
        {options.map(([v, text, icon]) => (
          <span
            key={v}
            className={cx(
              "inline-flex h-ctl-sm items-center gap-1.5 text-13 font-semibold text-white",
              compact ? "px-2.5" : "px-3.5",
            )}
          >
            {icon && <Icon name={icon} size={15} />}
            {iconOnlyOnNarrow ? (
              <span className="@max-[560px]/app:hidden">{text}</span>
            ) : (
              text
            )}
          </span>
        ))}
      </div>
    </div>
  );
}
