"use client";

import {
  Fragment,
  useCallback,
  useEffect,
  useLayoutEffect,
  useRef,
  type ReactNode,
} from "react";
import { cx } from "@/lib/cx";
import { useIndicatorControl } from "./useIndicatorControl";

interface TabsProps<T extends string> {
  value: T;
  /** [값, 라벨, 개수(선택)] */
  items: readonly (readonly [T, string, number?])[];
  onChange: (v: T) => void;
  /** 탭 줄 오른쪽 끝에 두는 동작(밑줄 링크 등) */
  aside?: ReactNode;
  /** 마지막 탭 바로 뒤에 세로 구분선과 함께 두는 동작(탭이 아닌 이동 버튼 등) */
  trail?: ReactNode;
  /** 해당 탭 앞에 여백을 추가해 탭 묶음을 구분한다. */
  groupStarts?: readonly T[];
  /** 해당 탭 앞에 세로 구분선을 둬 묶음을 나눈다 */
  dividerStarts?: readonly T[];
  /** 다른 밑줄 탭 아래에 또 놓이는 하위 탭은 곤색 밑줄을 쓴다 */
  sub?: boolean;
  /** 탭 줄 오른쪽 동작을 오른쪽 끝에 딱 붙인다 */
  asideFlush?: boolean;
}

/**
 * 선택된 탭 아래 밑줄은 탭이 바뀌면 새 위치로 미끄러진다. 위치는 DOM 에서 직접 재고,
 * 위치를 잡기 전(서버 렌더링·첫 페인트)에는 선택된 탭 자체가 밑줄을 가진다.
 */
export function Tabs<T extends string>({
  value,
  items,
  onChange,
  aside,
  trail,
  groupStarts,
  dividerStarts,
  sub = false,
  asideFlush = false,
}: TabsProps<T>) {
  const barColor = sub ? "bg-navy" : "bg-gold";
  const root = useRef<HTMLDivElement>(null);
  const bar = useRef<HTMLSpanElement>(null);
  const placed = useRef(false);
  const place = useCallback((animate: boolean) => {
    const r = root.current;
    const b = bar.current;
    const t = r?.querySelector<HTMLElement>('[aria-selected="true"]');
    if (!r || !b || !t) return;
    b.style.transition = animate ? "" : "none";
    b.style.width = `${t.offsetWidth}px`;
    b.style.transform = `translateX(${t.offsetLeft}px)`;
    r.dataset.ready = "";
    if (!animate) void b.offsetWidth;
  }, []);
  // 선택이 바뀌거나, 탭의 숫자가 바뀌어 탭 너비가 달라져도 밑줄을 다시 맞춘다
  const layoutKey = items.map(([, , count]) => count ?? "").join("|");
  const ctl = useIndicatorControl<T>({
    root,
    indicator: bar,
    itemSelector: '[role="tab"]',
    selectedSelector: '[aria-selected="true"]',
    values: items.map(([v]) => v),
    value,
    onChange,
    place,
    // 탭이 넘쳐 가로로 스크롤되는 좁은 화면에서는 드래그 대신 스크롤을 쓴다
    dragDisabled: () => {
      const r = root.current;
      return !r || r.scrollWidth > r.clientWidth + 1;
    },
  });
  useLayoutEffect(() => {
    ctl.settle(placed.current);
    placed.current = true;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [value, layoutKey, place]);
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
  return (
    <div className="flex items-center gap-4 border-b border-border">
      <div
        ref={root}
        className="group/tabs relative -mb-px flex min-w-0 gap-1 overflow-x-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
        role="tablist"
        {...ctl.rootProps}
        onKeyDown={(e) => {
          // 탭 키보드 탐색: 좌우 방향키·Home·End 로 이웃 탭에 포커스를 옮기고 선택한다
          const keys = ["ArrowLeft", "ArrowRight", "Home", "End"];
          if (!keys.includes(e.key)) return;
          const at = items.findIndex(([v]) => v === value);
          const last = items.length - 1;
          const to =
            e.key === "Home"
              ? 0
              : e.key === "End"
                ? last
                : (at + (e.key === "ArrowRight" ? 1 : -1) + items.length) %
                  items.length;
          e.preventDefault();
          onChange(items[to][0]);
          root.current
            ?.querySelectorAll<HTMLElement>('[role="tab"]')
            [to]?.focus();
        }}
      >
        {items.map(([v, label, count]) => {
          const on = value === v;
          return (
            <Fragment key={v}>
              {dividerStarts?.includes(v) && (
                <span
                  aria-hidden="true"
                  className="mx-2 h-5 w-px shrink-0 self-center bg-border-strong"
                />
              )}
              <button
                type="button"
                role="tab"
                aria-selected={on}
                tabIndex={on ? 0 : -1}
                className={cx(
                  "relative inline-flex h-12 items-center gap-1.5 px-4 text-15 whitespace-nowrap transition-colors duration-200 hover:text-ink",
                  on ? "font-bold text-ink" : "font-semibold text-muted",
                  groupStarts?.includes(v) && "ml-6 @max-[560px]/app:ml-3",
                )}
                onClick={() =>
                  // 탭이 둘뿐이면 어느 쪽을 눌러도 다른 쪽으로 바뀐다
                  items.length === 2
                    ? onChange(
                        items[0][0] === value ? items[1][0] : items[0][0],
                      )
                    : ctl.onItemClick(v)
                }
              >
                {label}
                {count != null && (
                  <small className="font-mono text-11 font-medium text-muted">
                    {count}
                  </small>
                )}
                {on && (
                  <span
                    className={`absolute inset-x-0 bottom-0 h-0.5 group-data-[ready]/tabs:hidden ${barColor}`}
                  />
                )}
              </button>
            </Fragment>
          );
        })}
        <span
          ref={bar}
          aria-hidden="true"
          className={`absolute bottom-0 left-0 h-0.5 ${barColor} transition-[transform,width] duration-[320ms] ease-[cubic-bezier(0.2,0.8,0.2,1)] motion-reduce:transition-none`}
          style={{ width: 0 }}
        />
      </div>
      {trail && (
        <>
          <span
            aria-hidden="true"
            className="-ml-2 h-5 w-px shrink-0 self-center bg-border-strong"
          />
          <div className="-ml-2 shrink-0">{trail}</div>
        </>
      )}
      {aside && (
        <div className={cx("ml-auto shrink-0", !asideFlush && "pr-4")}>
          {aside}
        </div>
      )}
    </div>
  );
}
