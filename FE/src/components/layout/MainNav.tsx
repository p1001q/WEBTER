"use client";

import { useRouter, usePathname } from "next/navigation";
import {
  Fragment,
  useCallback,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import { useIndicatorControl } from "@/components/ui/useIndicatorControl";
import { RouteLink } from "@/components/ui/RouteLink";
import { cx } from "@/lib/cx";
import { scrollToTop } from "@/lib/scrollToTop";
import { pathFor, routeNameOf, type RouteName } from "@/lib/routes";

const NAV: [RouteName, string][] = [
  ["home", "홈"],
  ["trending", "급상승"],
  ["popular", "인기"],
  ["latest", "최신"],
  ["collections", "모음터"],
  ["community", "소통터"],
];
const NAV_IDS = NAV.map(([id]) => id);
/** 이 화면들에서는 메인 메뉴를 보인다. 메뉴는 앱 셸에 한 번만 두어 화면을 옮겨도 사라지지 않는다 */
const SHOWN = new Set<RouteName | null>([...NAV_IDS, "random"]);
/** 이 메뉴부터는 앞 묶음과 간격을 둬 구분한다 */
const GROUP_START: RouteName = "collections";
/** 홈 | 급상승·인기·최신 | 모음터·소통터로 묶음 사이에 세로 구분선을 둔다 */
const SPLIT_BEFORE = new Set<RouteName>(["trending", GROUP_START]);
/** 스크롤을 올리면 다시 나타나는 화면(랜덤은 제외) */
/** 올라가는 동작이 끝나기 이만큼 전에 화면 전환을 시작해, 다 올라간 뒤의 텀을 줄인다(ms) */
const NAV_LEAD_MS = 110;
const DOCKED = new Set<RouteName | null>(NAV_IDS);

/**
 * 홈·급상승·인기·최신 / 컬렉션·소통터 메인 메뉴. 선택 밑줄(검정)은 화면을 옮겨도 이 컴포넌트가
 * 유지되므로 새 위치로 같은 모션으로 미끄러지고, 선택된 메뉴를 잡아 끌어도 옮길 수 있다.
 */
export function MainNav() {
  const cur = routeNameOf(usePathname());
  const router = useRouter();
  // 누른 즉시 밑줄이 움직이도록 이동이 끝나기 전에도 누른 메뉴를 선택으로 본다
  // 이동이 끝나 주소가 바뀌면(from 이 달라지면) 누른 표시는 자동으로 무시된다
  const [pending, setPending] = useState<{
    id: RouteName;
    from: RouteName | null;
  } | null>(null);
  // 이동이 끝나 주소가 바뀌면 누른 표시를 버린다. 남겨 두면 나중에 같은 화면으로 돌아왔을 때 예전 메뉴가 다시 선택으로 보인다
  if (pending && pending.from !== cur) setPending(null);
  const active = pending && pending.from === cur ? pending.id : cur;
  const press = useCallback(
    (id: RouteName) => setPending({ id, from: cur }),
    [cur],
  );
  const root = useRef<HTMLElement>(null);
  const bar = useRef<HTMLSpanElement>(null);
  const placed = useRef(false);
  const place = useCallback((animate: boolean) => {
    const r = root.current;
    const b = bar.current;
    const t = r?.querySelector<HTMLElement>('[aria-current="page"]');
    if (!r || !b) return;
    if (!t) {
      b.style.opacity = "0";
      return;
    }
    b.style.opacity = "1";
    b.style.transition = animate ? "" : "none";
    b.style.width = `${t.offsetWidth}px`;
    b.style.transform = `translateX(${t.offsetLeft}px)`;
    r.dataset.ready = "";
    if (!animate) void b.offsetWidth;
  }, []);
  const go = useCallback(
    (id: RouteName) => {
      press(id);
      // 스크롤을 내린 채 눌러도 화면이 뚝 끊기지 않게, 먼저 맨 위로 부드럽게 올라간 뒤 화면을 전환한다
      void scrollToTop(NAV_LEAD_MS).then(() => router.push(pathFor(id)));
    },
    [router, press],
  );
  const ctl = useIndicatorControl<RouteName>({
    root,
    indicator: bar,
    itemSelector: "a",
    selectedSelector: '[aria-current="page"]',
    values: NAV_IDS,
    value: (active ?? "home") as RouteName,
    onChange: go,
    place,
  });
  const shown = SHOWN.has(cur);
  useLayoutEffect(() => {
    if (!shown) return;
    ctl.settle(placed.current);
    placed.current = true;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [active, shown, place]);
  useEffect(() => {
    const r = root.current;
    if (!r || !shown) return;
    let size = r.offsetWidth;
    const ro = new ResizeObserver(() => {
      if (r.offsetWidth === size) return;
      size = r.offsetWidth;
      place(false);
    });
    ro.observe(r);
    return () => ro.disconnect();
  }, [place, shown]);
  if (!shown) return null;
  return (
    // 메인 화면에서는 헤더 아래에 붙어(sticky) 있다가, 아래로 스크롤하면 접혀 들어가고 위로 스크롤하면 나온다(scrollDock).
    // 다시 나타난 동안(data-docked)에는 검색창 헤더처럼 반투명 배경이 가로로 가득 깔린다
    <div
      data-dock={DOCKED.has(cur) ? "" : undefined}
      className={cx(
        DOCKED.has(cur) &&
          "sticky top-header z-[15] @max-[560px]/app:top-14 data-[docked]:border-b data-[docked]:border-border data-[docked]:bg-ivory/75 data-[docked]:backdrop-blur-md data-[docked]:backdrop-saturate-150",
      )}
    >
      <div className="page-wrap">
        <nav
          ref={root}
          className="group/mainnav relative flex h-nav w-fit items-center border-b border-border in-data-[docked]:border-transparent @max-[560px]/app:h-[46px]"
          aria-label="메인 메뉴"
          {...ctl.rootProps}
        >
          {NAV.map(([id, label]) => {
            const on = active === id;
            return (
              <Fragment key={id}>
                {SPLIT_BEFORE.has(id) && (
                  <span
                    aria-hidden="true"
                    className={cx(
                      "h-5 w-px shrink-0 self-center bg-border-strong",
                      id === GROUP_START
                        ? "mx-3 @max-[560px]/app:mx-1.5"
                        : "mx-2 @max-[560px]/app:mx-1",
                    )}
                  />
                )}
                <RouteLink
                  to={id}
                  draggable={false}
                  aria-current={on ? "page" : undefined}
                  onClick={(e) => {
                    press(id);
                    // 새 탭·창으로 여는 클릭은 그대로 두고, 같은 창에서 스크롤이 내려가 있을 때만 올라간 뒤 전환한다
                    if (
                      window.scrollY > 0 &&
                      e.button === 0 &&
                      !e.metaKey &&
                      !e.ctrlKey &&
                      !e.shiftKey &&
                      !e.altKey
                    ) {
                      e.preventDefault();
                      void scrollToTop(NAV_LEAD_MS).then(() =>
                        router.push(pathFor(id)),
                      );
                    }
                  }}
                  className={cx(
                    "relative flex h-nav w-[92px] flex-col items-center justify-center text-[17px] transition-colors duration-200 hover:text-ink @max-[560px]/app:h-[46px] @max-[560px]/app:w-[60px] @max-[560px]/app:text-15",
                    on ? "font-bold text-ink" : "font-semibold text-muted",
                  )}
                >
                  {label}
                  {on && (
                    <span className="absolute inset-x-0 -bottom-px h-0.5 bg-gold group-data-[ready]/mainnav:hidden" />
                  )}
                </RouteLink>
              </Fragment>
            );
          })}
          <span
            ref={bar}
            aria-hidden="true"
            className="absolute -bottom-px left-0 h-0.5 bg-gold transition-[transform,width,opacity] duration-[320ms] ease-[cubic-bezier(0.2,0.8,0.2,1)] motion-reduce:transition-none"
            style={{ width: 0 }}
          />
        </nav>
      </div>
    </div>
  );
}
