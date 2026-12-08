"use client";

import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type CSSProperties,
  type PointerEvent,
} from "react";
import type { CategoryId, Service } from "@/api/types";
import { ServiceCard } from "@/components/service/ServiceCard";
import { Chip } from "@/components/ui/Chip";
import { Icon } from "@/components/ui/Icon";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { CAT, CATEGORIES } from "@/domain/options";
import { POLICY } from "@/domain/policy";
import { scoreOf } from "@/domain/score";
import { cx } from "@/lib/cx";
import { sendHypeEvent, useHypeCarousel } from "@/lib/useHypeCarousel";
import { useWt } from "@/providers/context";

type RankKind = "latest" | "trending" | "popular";
/** hype: 간절한 공간(하입 광고 탭) */
type Kind = RankKind | "hype";
/** 카드 더미에 올리는 서비스 수 */
const DECK_SIZE = 10;
const DRAG_START = 6;

const reducedMotion = () =>
  typeof window !== "undefined" &&
  window.matchMedia("(prefers-reduced-motion: reduce)").matches;

/**
 * 홈 상단 카드 탐색. 서비스 하나가 가운데에서 크게 보이고 좌우 뒤편에 다음·이전 후보가 겹쳐 보인다.
 * 드래그하거나 뒤편 카드를 눌러 가운데로 가져오고, 랜덤 버튼은 카드가 룰렛처럼 돌다 한 서비스에 멈춘다.
 * 종류(최신·급상승·인기)는 세로로 이어진 세 묶음이라, 바꾸면 현재 묶음이 밀려 나가고 고른 묶음이 그 방향에서 가운데로 들어온다.
 * 카드를 돌리거나 넘기는 동작은 조회 수·이용하기 수를 세지 않는다(가운데 카드를 열거나 이용하기를 눌렀을 때만 기존대로 센다).
 */
/** 묶음이 세로로 이어진 순서. 위에서 아래로 간절한 공간 · 최신 · 급상승 · 인기 */
const KIND_ORDER: Kind[] = ["hype", "latest", "trending", "popular"];
/** 묶음이 밀려 나가고 들어오는 시간(ms). CSS 의 wtHeroSlide* 와 맞춘다 */
const SLIDE_MS = 600;
/** 두 칸을 움직일 때의 시간(ms). 한 칸일 때와 비슷한 속도로 느껴지도록 늘린다 */
const SLIDE_MS_TWO = 850;

function buildDeck(
  services: Service[],
  kind: RankKind,
  cats: readonly string[],
  interests: readonly string[],
): Service[] {
  const live = services.filter(
    (s) =>
      s.use === "live" &&
      (!cats.length || s.cats.some((c) => cats.includes(c))),
  );
  const prio = (list: Service[]) =>
    interests.length
      ? [...list].sort(
          (a, b) =>
            (b.cats.some((c) => interests.includes(c)) ? 1 : 0) -
            (a.cats.some((c) => interests.includes(c)) ? 1 : 0),
        )
      : list;
  const sorted =
    kind === "latest"
      ? [...live].sort((a, b) => b.created.localeCompare(a.created))
      : prio(
          [...live].sort(
            (a, b) =>
              scoreOf(b, kind === "trending" ? "d3" : "m") -
              scoreOf(a, kind === "trending" ? "d3" : "m"),
          ),
        );
  return sorted.slice(0, DECK_SIZE);
}

export function HomeHero({ seeds }: { seeds?: Record<RankKind, Service[]> }) {
  const wt = useWt();
  // 선택 줄에서 사용자가 직접 고른 묶음. 고르기 전에는 간절한 공간(없으면 최신)을 보여 준다
  const [chosen, setChosen] = useState<Kind | null>(null);
  /** 밀려 나가는 중인 이전 묶음과 움직이는 방향(up: 위로 밀려 나가고 새 묶음은 아래에서 들어옴) */
  const [leaving, setLeaving] = useState<{
    kind: Kind;
    dir: "up" | "down";
    /** 움직이는 칸 수. 인접한 묶음은 1, 최신↔인기는 2 */
    steps: number;
    /** 두 칸을 움직일 때 그 사이를 지나가는 가운데 묶음(급상승) */
    mid: Kind | null;
  } | null>(null);
  /** 카드 아래 선택 줄의 랜덤 버튼이 가운데 묶음의 룰렛을 돌린다 */
  const spinRef = useRef<(() => void) | null>(null);
  const [spinning, setSpinning] = useState(false);
  const interests = wt.me?.interests ?? [];
  const interestKey = interests.join(",");
  // 사이드바에서 고른 용도(공유 필터). 비면 전체
  const cats = wt.listFilter.cats;
  const catsKey = cats.join(",");
  const hype = useHypeCarousel(cats);
  const hypeItems = hype?.items;
  const hasHype = !!hypeItems?.length;
  // 고른 카테고리에 적격 활성 하입이 없으면 간절한 공간 탭을 숨기고 최신을 보여 준다(첫 진입 기본값보다 우선)
  const kind: Kind =
    chosen === "hype" && !hasHype
      ? "latest"
      : (chosen ?? (hasHype ? "hype" : "latest"));
  const hypeKey = hypeItems?.map((s) => s.id).join(",") ?? "";
  const hypeIds = hype?.hypeIds;
  const decks = useMemo(() => {
    // 실제 서버 연결에서는 서버가 용도·관심 카테고리를 적용해 정렬한 상위 서비스를 그대로 쓴다
    const make = (k: Kind) =>
      k === "hype"
        ? (hypeItems ?? [])
        : seeds
          ? seeds[k].slice(0, DECK_SIZE)
          : buildDeck(wt.publicServices, k, cats, interests);
    return {
      current: make(kind),
      leaving: leaving ? make(leaving.kind) : null,
      mid: leaving?.mid ? make(leaving.mid) : null,
    };
    // interests·cats 는 배열이라 내용이 같아도 새로 만들어지므로 문자열 키로 비교한다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [
    wt.publicServices,
    seeds,
    kind,
    leaving,
    interestKey,
    catsKey,
    hypeItems,
  ]);
  useEffect(() => {
    if (!leaving) return;
    const t = window.setTimeout(
      () => setLeaving(null),
      leaving.steps > 1 ? SLIDE_MS_TWO : SLIDE_MS,
    );
    return () => window.clearTimeout(t);
  }, [leaving, kind]);
  // 간절한 공간 탭이 보이는 동안 그 묶음의 노출을 한 번씩 센다(같은 묶음을 다시 그려도 중복해 세지 않는다)
  const sentKey = useRef("");
  useEffect(() => {
    if (kind !== "hype" || !hypeIds || !hypeKey) return;
    const ids = Object.values(hypeIds);
    const key = ids.join(",");
    if (sentKey.current === key) return;
    sentKey.current = key;
    sendHypeEvent("IMPRESSION", ids);
  }, [kind, hypeIds, hypeKey]);
  const change = (next: Kind) => {
    if (next === kind) return;
    const from = KIND_ORDER.indexOf(kind);
    const to = KIND_ORDER.indexOf(next);
    const gap = Math.abs(to - from);
    setLeaving({
      kind,
      dir: to > from ? "up" : "down",
      // 두 칸보다 멀어도 움직이는 거리는 두 칸으로 맞추고, 사이에 지나가는 묶음 하나만 보여 준다
      steps: Math.min(gap, 2),
      mid: gap > 1 ? KIND_ORDER[Math.min(from, to) + 1] : null,
    });
    setChosen(next);
  };
  // 간절한 공간 여부를 아직 모르는 첫 진입에는 다른 묶음이 먼저 보였다 바뀌지 않게 잠깐 기다린다
  if (hype?.status === "loading" && chosen === null) return null;
  if (decks.current.length === 0) return null;
  return (
    <section
      // 3D 로 돌아 나오는 옆 카드가 화면 폭을 넘어도 페이지 전체가 좌우로 밀리지 않게 이 영역 안에서 자른다
      className="mt-2 overflow-x-clip"
      aria-label="서비스 카드 탐색"
      data-component="home-hero"
    >
      <div className="mt-3 mb-1 flex items-center justify-center gap-3">
        <SegmentedControl
          label="카드 종류"
          value={kind}
          onChange={change}
          options={[
            ...(hasHype ? ([["hype", "간절한 공간"]] as const) : []),
            ["latest", "최신"],
            ["trending", "급상승"],
            ["popular", "인기"],
          ]}
        />
        <button
          type="button"
          className="inline-grid size-ctl-sm place-items-center rounded-pill border border-border bg-card text-ink hover:border-border-strong disabled:opacity-60"
          onClick={() => spinRef.current?.()}
          disabled={decks.current.length < 2 || spinning}
          aria-label="랜덤으로 서비스 고르기"
          aria-busy={spinning}
        >
          <Icon name="refresh" size={16} />
        </button>
      </div>
      {kind === "hype" && (
        <p className="m-0 mb-1 text-center text-12 text-text-3">
          <b className="font-bold text-ink">광고 · Sponsored</b> 제작자가
          웹전으로 노출을 신청한 서비스예요
        </p>
      )}
      {/* 묶음은 종류별로 따로 마운트되어 서로의 회전 위치·타이머를 건드리지 않는다. 밀려 나가는 묶음은 전환이 끝나면 사라진다 */}
      <div
        className={cx("relative", leaving && "overflow-hidden")}
        data-sliding={leaving ? leaving.dir : undefined}
        style={
          leaving
            ? ({
                "--hero-steps": leaving.steps,
                "--hero-ms": `${leaving.steps > 1 ? SLIDE_MS_TWO : SLIDE_MS}ms`,
              } as CSSProperties)
            : undefined
        }
      >
        {leaving && decks.mid && decks.mid.length > 0 && (
          <div
            key={`mid-${leaving.mid}`}
            className={cx(
              "absolute inset-0 z-0",
              leaving.dir === "up" ? "hero-mid-up" : "hero-mid-down",
            )}
            aria-hidden="true"
            inert
          >
            <HeroDeck deck={decks.mid} />
          </div>
        )}
        {leaving && decks.leaving && decks.leaving.length > 0 && (
          <div
            key={leaving.kind}
            className={cx(
              "absolute inset-0 z-0",
              leaving.dir === "up" ? "hero-out-up" : "hero-out-down",
            )}
            aria-hidden="true"
            inert
          >
            <HeroDeck deck={decks.leaving} />
          </div>
        )}
        <div
          key={kind}
          className={cx(
            "relative z-10",
            leaving && (leaving.dir === "up" ? "hero-in-up" : "hero-in-down"),
          )}
        >
          <HeroDeck
            deck={decks.current}
            spinRef={spinRef}
            onSpinning={setSpinning}
            sponsored={kind === "hype" ? hypeIds : undefined}
          />
        </div>
      </div>
      <div className="mt-4 flex justify-center">
        <InterestLine />
      </div>
    </section>
  );
}

/** 카드 사이 각도(도). 원통 둘레에 카드를 세운 것처럼 놓이고, 위치는 연속 값이라 스크롤·드래그 양만큼 돌아간다 */

/** 드래그·가로 스크롤 한 장에 해당하는 거리(px) */
const SPACING = 300;
const easeOutCubic = (t: number) => 1 - (1 - t) ** 3;
const easeOutQuart = (t: number) => 1 - (1 - t) ** 4;

const setRef = <V,>(ref: { current: V }, value: V) => {
  ref.current = value;
};

/** 랜덤으로 한 장이 뽑혔을 때 터지는 생일 폭죽 가루 색: 기본 원색 계열이되 강렬하지 않게 살짝 눌러 둔 색 */
const CONFETTI_COLORS = [
  "#e8646a",
  "#f2a93b",
  "#f2d04a",
  "#5ec27f",
  "#4f9de6",
  "#9b72e0",
  "#ee7fb2",
];
/** 얇은 직사각형과 꼬부랑 리본 두 모양(테두리 없이 색만) */
const CURLY = "path('M2 0 C9 6 -1 13 4 24 L8 24 C3 13 13 6 6 0 Z')";

/** 카드 중심(cx, cy)에서 사방으로 퍼지는 폭죽 가루를 layer 안에 터뜨린다. 가루는 끝나면 스스로 사라진다 */
function burstConfetti(layer: HTMLElement, cx: number, cy: number) {
  const COUNT = 64;
  for (let i = 0; i < COUNT; i++) {
    const el = document.createElement("span");
    const curly = i % 2 === 1;
    const color =
      CONFETTI_COLORS[Math.floor(Math.random() * CONFETTI_COLORS.length)];
    Object.assign(el.style, {
      position: "absolute",
      left: `${cx}px`,
      top: `${cy}px`,
      width: curly ? "10px" : `${5 + Math.random() * 3}px`,
      height: curly ? "24px" : `${12 + Math.random() * 10}px`,
      marginLeft: "-5px",
      marginTop: "-10px",
      background: color,
      clipPath: curly ? CURLY : "",
      borderRadius: curly ? "" : "1px",
      pointerEvents: "none",
      willChange: "transform, opacity",
    });
    const angle = Math.random() * Math.PI * 2;
    const dist = 150 + Math.random() * 280;
    const dx = Math.cos(angle) * dist;
    const dy = Math.sin(angle) * dist * 0.85;
    const spin = (Math.random() - 0.5) * 1100;
    const fall = 110 + Math.random() * 90;
    const ms = 1500 + Math.random() * 900;
    layer.appendChild(el);
    const anim = el.animate(
      [
        {
          transform: "translate(0px, 0px) rotate(0deg) scale(0.2)",
          opacity: 0,
        },
        {
          offset: 0.12,
          opacity: 1,
          transform: `translate(${dx * 0.4}px, ${dy * 0.4}px) rotate(${spin * 0.2}deg) scale(1)`,
        },
        {
          offset: 0.65,
          opacity: 1,
          transform: `translate(${dx}px, ${dy}px) rotate(${spin * 0.7}deg) scale(1)`,
        },
        {
          opacity: 0,
          transform: `translate(${dx * 1.06}px, ${dy + fall}px) rotate(${spin}deg) scale(1)`,
        },
      ],
      {
        duration: ms,
        easing: "cubic-bezier(0.15, 0.7, 0.3, 1)",
        fill: "forwards",
      },
    );
    anim.onfinish = () => el.remove();
  }
}

function HeroDeck({
  deck,
  spinRef,
  onSpinning,
  sponsored,
}: {
  deck: Service[];
  /** 하입 묶음이면 서비스 id → 하입 id. 광고 표시와 상세 이동·이용하기 클릭 집계에 쓴다 */
  sponsored?: Record<string, number>;
  /** 가운데 묶음의 랜덤 회전을 바깥 버튼이 호출할 수 있게 넘겨준다 */
  spinRef?: { current: (() => void) | null };
  onSpinning?: (spinning: boolean) => void;
}) {
  const n = deck.length;
  /** 가운데에 오는 카드 위치. 정수일 때 카드 한 장이 정면이고, 소수는 돌아가는 중이다 */
  const [pos, setPos] = useState(0);
  const posRef = useRef(0);
  const [dragging, setDragging] = useState(false);
  const [spinning, setSpinning] = useState(false);
  /** 카드 사이 간격(px). 무대 너비에 맞춘다 */
  const [radius, setRadius] = useState(380);
  const stage = useRef<HTMLDivElement>(null);
  const frame = useRef(0);
  const idle = useRef(0);
  /** 폭죽 가루가 터지는 층(가운데 카드 바로 뒤) */
  const confetti = useRef<HTMLDivElement>(null);
  /** 마지막으로 카드가 멈춘 시각. 이 시각에서 5초가 지나야 저절로 다음 카드로 넘어간다 */
  const idleSince = useRef(0);
  const drag = useRef<{
    id: number;
    startX: number;
    startPos: number;
    moved: boolean;
    lastX: number;
    lastT: number;
    v: number;
  } | null>(null);
  const suppress = useRef(false);
  const wrap = useCallback((i: number) => ((i % n) + n) % n, [n]);
  const apply = useCallback((value: number) => {
    posRef.current = value;
    setPos(value);
  }, []);
  const cancel = useCallback(() => {
    cancelAnimationFrame(frame.current);
    window.clearTimeout(idle.current);
    frame.current = 0;
    setSpinning(false);
  }, []);
  useEffect(() => cancel, [cancel]);
  /** 랜덤이 한 장에서 멈췄을 때: 가운데 카드가 한 번 두근거리고 그 뒤에서 폭죽 가루가 터진다 */
  const celebrate = useCallback(() => {
    if (reducedMotion()) return;
    const box = stage.current;
    const card = box?.querySelector<HTMLElement>('[data-slot="0"]');
    if (!box || !card) return;
    card.querySelector<HTMLElement>(".hero-pop")?.animate(
      [
        { transform: "scale(1)", offset: 0 },
        { transform: "scale(1.08)", offset: 0.36, easing: "ease-out" },
        { transform: "scale(1)", offset: 1 },
      ],
      { duration: 560, easing: "ease-in-out" },
    );
    const layer = confetti.current;
    if (layer)
      // 카드는 무대 가운데(left 50%)에 서 있으므로 중심 x 는 층 너비의 절반이다
      burstConfetti(
        layer,
        layer.clientWidth / 2,
        card.offsetTop + card.offsetHeight / 2,
      );
  }, []);
  /** 지금 위치에서 target 까지 부드럽게 돈다. 새 동작이 시작되면 이전 회전은 취소된다 */
  const animateTo = useCallback(
    (target: number, ms: number, ease = easeOutCubic, spin = false) => {
      cancel();
      if (reducedMotion()) {
        apply(target);
        return;
      }
      const from = posRef.current;
      const start = performance.now();
      if (spin) setSpinning(true);
      const tick = (now: number) => {
        const t = Math.min(1, (now - start) / ms);
        apply(from + (target - from) * ease(t));
        if (t < 1) frame.current = requestAnimationFrame(tick);
        else {
          frame.current = 0;
          // 어떤 동작이든 멈춘 시각부터 5초를 다시 센다(랜덤을 돌리면 바로 다음 카드로 넘어가지 않는다)
          setRef(idleSince, performance.now());
          if (spin) {
            setSpinning(false);
            celebrate();
          }
        }
      };
      frame.current = requestAnimationFrame(tick);
    },
    [apply, cancel, celebrate],
  );
  const snap = useCallback(
    (extra = 0) => animateTo(Math.round(posRef.current + extra), 420),
    [animateTo],
  );
  const go = (delta: number) =>
    animateTo(Math.round(posRef.current) + delta, 520);
  const spin = () => {
    if (n < 2) return;
    const base = Math.round(posRef.current);
    const target = base + n + 1 + Math.floor(Math.random() * (n - 1));
    animateTo(target, 2200, easeOutQuart, true);
  };

  useEffect(() => {
    if (spinRef) setRef(spinRef, spin);
    return () => {
      if (spinRef) setRef(spinRef, null);
    };
  });
  // 5초마다 오른쪽으로 한 칸씩 저절로 돈다. 마우스를 올렸거나 잡고 있거나 도는 중이거나 탭이 가려졌으면 건너뛴다
  const hovering = useRef(false);
  useEffect(() => {
    if (!spinRef || n < 2 || reducedMotion()) return;
    setRef(idleSince, performance.now());
    const t = window.setInterval(() => {
      if (document.hidden || hovering.current) return;
      if (drag.current || frame.current) return;
      if (performance.now() - idleSince.current < 5000) return;
      animateTo(Math.round(posRef.current) + 1, 520);
    }, 400);
    return () => window.clearInterval(t);
  }, [spinRef, n, animateTo]);
  useEffect(() => {
    onSpinning?.(spinning);
  }, [spinning, onSpinning]);

  // 가로 스크롤(트랙패드·휠 가로 이동, Shift+휠)만큼 카드를 돌린다. 세로 스크롤은 페이지가 그대로 쓴다
  useEffect(() => {
    const el = stage.current;
    if (!el) return;
    const wheel = (e: WheelEvent) => {
      const dx = e.shiftKey && e.deltaX === 0 ? e.deltaY : e.deltaX;
      if (Math.abs(dx) <= Math.abs(e.deltaY) && !e.shiftKey) return;
      if (dx === 0) return;
      e.preventDefault();
      cancelAnimationFrame(frame.current);
      frame.current = 0;
      apply(posRef.current + dx / SPACING);
      window.clearTimeout(idle.current);
      idle.current = window.setTimeout(() => snap(), 140);
    };
    el.addEventListener("wheel", wheel, { passive: false });
    return () => el.removeEventListener("wheel", wheel);
  }, [apply, snap]);
  // 카드가 돌아 나오는 반지름은 무대 너비에 맞춘다
  useEffect(() => {
    const el = stage.current;
    if (!el) return;
    const measure = () =>
      setRadius(Math.max(200, Math.min(420, el.clientWidth * 0.39)));
    measure();
    const ro = new ResizeObserver(measure);
    ro.observe(el);
    return () => ro.disconnect();
  }, []);

  const down = (e: PointerEvent<HTMLDivElement>) => {
    if (e.pointerType === "mouse" && e.button !== 0) return;
    drag.current = {
      id: e.pointerId,
      startX: e.clientX,
      startPos: posRef.current,
      moved: false,
      lastX: e.clientX,
      lastT: performance.now(),
      v: 0,
    };
  };
  const move = (e: PointerEvent<HTMLDivElement>) => {
    const d = drag.current;
    if (!d || e.pointerId !== d.id) return;
    const dx = e.clientX - d.startX;
    if (!d.moved) {
      if (Math.abs(dx) < DRAG_START) return;
      d.moved = true;
      cancel();
      // 누른 뒤 회전이 더 진행됐을 수 있으므로 멈춘 지금 위치를 드래그 기준으로 다시 잡는다
      d.startPos = posRef.current;
      e.currentTarget.setPointerCapture(e.pointerId);
      setDragging(true);
    }
    const now = performance.now();
    const dt = Math.max(1, now - d.lastT);
    d.v = (-(e.clientX - d.lastX) / SPACING / dt) * 0.4 + d.v * 0.6;
    d.lastX = e.clientX;
    d.lastT = now;
    apply(d.startPos - dx / SPACING);
  };
  const up = (e: PointerEvent<HTMLDivElement>, cancelled = false) => {
    const d = drag.current;
    drag.current = null;
    if (!d || e.pointerId !== d.id || !d.moved) return;
    suppress.current = true;
    window.setTimeout(() => (suppress.current = false), 0);
    if (e.currentTarget.hasPointerCapture(e.pointerId))
      e.currentTarget.releasePointerCapture(e.pointerId);
    setDragging(false);
    // 놓은 속도만큼 조금 더 굴러가다 가장 가까운 카드에서 멈춘다
    // 움직이지 않고 한참 머문 뒤 놓으면 관성 없이 그 자리에서 가장 가까운 카드에 멈춘다
    const still = performance.now() - d.lastT > 90;
    snap(cancelled || still ? 0 : Math.max(-2, Math.min(2, d.v * 220)));
  };

  // 정면 한 장과 좌우 한 장씩, 항상 같은 규격으로 세 장이 보인다. 그 바깥 카드는 돌아 나오는 동안에만 흐리게 보인다.
  // 서비스가 적으면 있는 만큼만 그리며, 같은 서비스를 좌우에 두 번 그리지 않는다.
  const c = Math.round(pos);
  const reach = Math.min(2, n - 1);
  const seen = new Set<string>();
  const cards: { j: number; rel: number; s: Service }[] = [];
  for (let j = c - reach; j <= c + reach; j++) {
    cards.push({ j, rel: j - pos, s: deck[wrap(j)] });
  }
  cards.sort((x, y) => Math.abs(x.rel) - Math.abs(y.rel) || y.j - x.j);
  const visible = cards
    .filter(({ s }) => (seen.has(s.id) ? false : (seen.add(s.id), true)))
    .sort((x, y) => x.j - y.j);
  return (
    <div
      className="relative"
      role="group"
      aria-roledescription="카드 목록"
      aria-label="서비스 카드. 좌우로 끌거나 가로로 스크롤하거나 뒤편 카드를 눌러 돌려요"
      onPointerEnter={() => setRef(hovering, true)}
      onPointerLeave={() => {
        setRef(hovering, false);
        setRef(idleSince, performance.now());
      }}
      onFocus={() => setRef(hovering, true)}
      onBlur={() => {
        setRef(hovering, false);
        setRef(idleSince, performance.now());
      }}
    >
      <div
        ref={stage}
        className="relative mx-auto h-[min(500px,calc(100vw*1.15))] max-w-[960px] touch-pan-y select-none [perspective:1600px] @max-[560px]/app:h-[430px]"
        // 카드 안의 링크·이미지가 브라우저 기본 끌기를 시작하면 포인터 이벤트가 취소되므로 막는다
        onDragStart={(e) => e.preventDefault()}
        onPointerDown={down}
        onPointerMove={move}
        onPointerUp={(e) => up(e)}
        onPointerCancel={(e) => up(e, true)}
        onClickCapture={(e) => {
          if (!suppress.current) return;
          suppress.current = false;
          e.stopPropagation();
          e.preventDefault();
        }}
        onClick={(e) => {
          // 3D 로 돌아선 카드는 브라우저가 클릭 대상을 카드 안의 버튼으로 잡지 못하는 경우가 있어, 누른 자리에 놓인 옆 카드를 직접 찾아 가운데로 가져온다
          if ((e.target as HTMLElement).closest("[data-hero-side]")) return;
          const hit = Array.from(
            stage.current?.querySelectorAll<HTMLElement>("[data-slot]") ?? [],
          ).find((el) => {
            if (el.dataset.slot === "0") return false;
            if (Number(getComputedStyle(el).opacity) < 0.2) return false;
            const r = el.getBoundingClientRect();
            return (
              e.clientX >= r.left &&
              e.clientX <= r.right &&
              e.clientY >= r.top &&
              e.clientY <= r.bottom
            );
          });
          if (hit) go(Number(hit.dataset.slot));
        }}
        onKeyDown={(e) => {
          if (e.key === "ArrowLeft") go(-1);
          if (e.key === "ArrowRight") go(1);
        }}
      >
        <div className="absolute inset-0 [transform-style:preserve-3d]">
          {visible.map(({ j, rel, s }) => {
            const a = Math.abs(rel);
            // 정면 ±1 장은 선명하게(불투명도 1), 그 바깥은 1→2 사이에서 사라진다
            const fade = a <= 1 ? 1 : Math.max(0, 2 - a);
            const k = j - c;
            const style: CSSProperties = {
              // 좌우 카드는 정면 카드와 같은 크기로 옆에 서고, 뒤로 물러나며 살짝 돌아서 있다. rel 이 연속 값이라 돌아가는 동안 부드럽게 이어진다
              transform: `translateX(-50%) translateX(${rel * radius}px) translateZ(${-Math.min(Math.abs(rel), 2) * 120}px) rotateY(${rel * 26}deg)`,
              zIndex: 20 - Math.round(a),
              opacity: fade,
              filter:
                a > 0.05
                  ? `brightness(${1 - Math.min(a, 3) * 0.07})`
                  : undefined,
              pointerEvents: fade < 0.2 ? "none" : undefined,
            };
            return (
              <div
                key={s.id}
                className={cx(
                  "hero-card absolute top-8 left-1/2 w-[min(360px,66%)]",
                  dragging && "transition-none!",
                )}
                style={style}
                data-slot={k}
              >
                <div
                  className="hero-pop relative"
                  onClickCapture={
                    sponsored && k === 0 && sponsored[s.id]
                      ? (e) => {
                          const t = e.target as HTMLElement;
                          const id = sponsored[s.id];
                          if (
                            t.closest('button[aria-label$="이용하기 (새 탭)"]')
                          )
                            sendHypeEvent("LAUNCH", [id]);
                          else if (t.closest("a"))
                            sendHypeEvent("DETAIL", [id]);
                        }
                      : undefined
                  }
                >
                  <ServiceCard s={s} heading="h2" previewOnly={k !== 0} />
                  {sponsored && (
                    <span className="pointer-events-none absolute top-2 left-2 z-10 rounded-sm bg-black/60 px-1.5 py-0.5 text-11 font-bold text-white">
                      광고
                    </span>
                  )}
                </div>
                {k !== 0 && fade >= 0.2 && (
                  <button
                    type="button"
                    data-hero-side=""
                    className="absolute inset-0 z-10 cursor-pointer rounded-sm"
                    aria-label={`${s.name} 카드를 가운데로`}
                    onClick={() => go(k)}
                  />
                )}
              </div>
            );
          })}
          {/* 폭죽 가루 층: 가운데 카드보다 아주 조금 뒤(Z)에 둬서 카드 뒷면에서 터져 나오게 하고, 옆 카드보다는 앞에 둔다 */}
          <div
            ref={confetti}
            aria-hidden="true"
            className="pointer-events-none absolute inset-0"
            style={{ transform: "translateZ(-6px)" }}
          />
        </div>
      </div>
    </div>
  );
}

/** 카드 아래의 관심 카테고리 안내. 변경을 누르면 말풍선 팝오버에서 바로 고른다 */
function InterestLine() {
  const wt = useWt();
  const me = wt.me;
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const box = useRef<HTMLDivElement>(null);
  const pop = useRef<HTMLDivElement>(null);
  // 닫을 때는 위로 접히는 모션이 끝난 뒤에 화면에서 뺀다(프로필 메뉴와 같은 열고 닫기). 모션 줄이기에서는 바로 뺀다
  const [leaving, setLeaving] = useState(false);
  const [wasOpen, setWasOpen] = useState(open);
  if (wasOpen !== open) {
    setWasOpen(open);
    setLeaving(!open && !reducedMotion());
  }
  useEffect(() => {
    if (!leaving) return;
    const t = window.setTimeout(() => setLeaving(false), 190);
    return () => window.clearTimeout(t);
  }, [leaving]);
  // 열렸는데 창이 화면 아래에 가려지면 보이는 곳까지 부드럽게 스크롤한다
  useEffect(() => {
    if (!open) return;
    const t = window.setTimeout(
      () =>
        pop.current?.scrollIntoView({
          block: "center",
          behavior: reducedMotion() ? "auto" : "smooth",
        }),
      60,
    );
    return () => window.clearTimeout(t);
  }, [open]);
  const interests = me?.interests ?? [];
  useEffect(() => {
    if (!open) return;
    const outside = (e: globalThis.PointerEvent) => {
      if (!box.current?.contains(e.target as Node)) setOpen(false);
    };
    const esc = (e: KeyboardEvent) => e.key === "Escape" && setOpen(false);
    document.addEventListener("pointerdown", outside);
    document.addEventListener("keydown", esc);
    return () => {
      document.removeEventListener("pointerdown", outside);
      document.removeEventListener("keydown", esc);
    };
  }, [open]);
  if (!me) return null;
  const toggle = async (c: CategoryId) => {
    if (busy) return;
    const next = interests.includes(c)
      ? interests.filter((x) => x !== c)
      : interests.length >= POLICY.maxCategories
        ? interests
        : [...interests, c];
    if (next === interests) return;
    setBusy(true);
    try {
      await wt.updateMe({ interests: next });
    } finally {
      setBusy(false);
    }
  };
  return (
    <div ref={box} className="relative">
      <div className="flex flex-wrap items-center justify-center gap-2 text-13 text-text-3">
        <Icon name="spark" size={14} />
        {interests.length > 0 ? (
          <>
            관심 카테고리:{" "}
            <b className="font-bold text-ink">
              {interests.map((c) => CAT[c].label).join(", ")}
            </b>{" "}
            — 급상승·인기에서 먼저 보여 드려요
          </>
        ) : (
          <>관심 카테고리를 고르면 급상승·인기에서 먼저 보여 드려요</>
        )}
        <button
          type="button"
          className="font-bold text-navy underline underline-offset-[3px]"
          aria-haspopup="dialog"
          aria-expanded={open}
          onClick={() => setOpen((o) => !o)}
        >
          {interests.length > 0 ? "변경" : "고르기"}
        </button>
      </div>
      {(open || leaving) && (
        <div
          ref={pop}
          role="dialog"
          aria-label="관심 카테고리 변경"
          inert={leaving}
          className={cx(
            "absolute top-[calc(100%+10px)] left-1/2 z-40 w-[min(320px,86vw)] -translate-x-1/2 rounded-lg border border-border bg-card p-4 shadow-pop",
            leaving ? "pointer-events-none animate-fold" : "animate-unfold",
          )}
        >
          <span
            aria-hidden="true"
            className="absolute -top-[6px] left-1/2 size-3 -translate-x-1/2 rotate-45 border-t border-l border-border bg-card"
          />
          <p className="m-0 mb-3 text-13 font-semibold">
            관심 카테고리{" "}
            <span className="font-normal text-muted">
              (최대 {POLICY.maxCategories}개)
            </span>
          </p>
          <div className="flex flex-wrap gap-2">
            {CATEGORIES.map((c) => (
              <Chip
                key={c.id}
                on={interests.includes(c.id)}
                disabled={
                  busy ||
                  (!interests.includes(c.id) &&
                    interests.length >= POLICY.maxCategories)
                }
                onClick={() => void toggle(c.id)}
              >
                {c.label}
              </Chip>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
