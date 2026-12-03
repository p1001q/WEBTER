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
import { useWt } from "@/providers/context";

type Kind = "latest" | "trending" | "popular";
/** 카드 더미에 올리는 서비스 수 */
const DECK_SIZE = 10;
/** 중앙에서 얼마나 옆으로 벌어져 보일지(카드 너비 대비 %) */
const SPREAD = 58;
/** 드래그가 이 거리(px)를 넘으면 한 장 넘긴다 */
const DRAG_THRESHOLD = 60;
const DRAG_START = 6;

const reducedMotion = () =>
  typeof window !== "undefined" &&
  window.matchMedia("(prefers-reduced-motion: reduce)").matches;

/**
 * 홈 상단 카드 탐색. 서비스 하나가 가운데에서 크게 보이고 좌우 뒤편에 다음·이전 후보가 겹쳐 보인다.
 * 드래그하거나 뒤편 카드를 눌러 가운데로 가져오고, 랜덤 버튼은 카드가 룰렛처럼 돌다 한 서비스에 멈춘다.
 * 종류(최신·급상승·인기)를 바꾸면 새 카드 더미가 아래에서 올라온다.
 * 카드를 돌리거나 넘기는 동작은 조회 수·이용하기 수를 세지 않는다(가운데 카드를 열거나 이용하기를 눌렀을 때만 기존대로 센다).
 */
export function HomeHero() {
  const wt = useWt();
  const [kind, setKind] = useState<Kind>("trending");
  const interests = wt.me?.interests ?? [];
  const interestKey = interests.join(",");
  const deck = useMemo(() => {
    const live = wt.publicServices.filter((s) => s.use === "live");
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
    // interests 는 배열이라 내용이 같아도 새로 만들어지므로 문자열 키로 비교한다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [wt.publicServices, kind, interestKey]);
  if (deck.length === 0) return null;
  return (
    <section
      className="mt-6"
      aria-label="서비스 카드 탐색"
      data-component="home-hero"
    >
      {/* 종류가 바뀌면 key 가 달라져 새 더미가 아래에서 올라온다. 이전 더미의 타이머·상태는 함께 사라진다 */}
      <HeroDeck key={kind} deck={deck} />
      <div className="mt-4 flex flex-col items-center gap-3">
        <InterestLine />
        <SegmentedControl
          label="카드 종류"
          value={kind}
          onChange={setKind}
          options={[
            ["latest", "최신"],
            ["trending", "급상승"],
            ["popular", "인기"],
          ]}
        />
      </div>
    </section>
  );
}

function HeroDeck({ deck }: { deck: Service[] }) {
  const n = deck.length;
  const [pos, setPos] = useState(0);
  const [dragX, setDragX] = useState(0);
  const [dragging, setDragging] = useState(false);
  const [spinning, setSpinning] = useState(false);
  const drag = useRef<{
    id: number;
    startX: number;
    moved: boolean;
  } | null>(null);
  const suppress = useRef(false);
  const timers = useRef<number[]>([]);
  const wrap = useCallback((i: number) => ((i % n) + n) % n, [n]);
  const cancelSpin = useCallback(() => {
    timers.current.forEach(window.clearTimeout);
    timers.current = [];
    setSpinning(false);
  }, []);
  useEffect(() => cancelSpin, [cancelSpin]);

  const go = (delta: number) => {
    cancelSpin();
    setPos((p) => wrap(p + delta));
  };
  /** 룰렛: 한 바퀴 이상 돌며 점점 느려지다 무작위 카드에서 멈춘다. 연속으로 눌러도 이전 회전은 취소된다 */
  const spin = () => {
    if (n < 2) return;
    cancelSpin();
    const target = wrap(pos + 1 + Math.floor(Math.random() * (n - 1)));
    if (reducedMotion()) {
      setPos(target);
      return;
    }
    const distance = wrap(target - pos) + n;
    setSpinning(true);
    let at = 0;
    let t = 0;
    for (let step = 1; step <= distance; step++) {
      const left = distance - step;
      t += left > 6 ? 70 : 70 + (6 - left) * 55;
      at = step;
      const index = wrap(pos + at);
      timers.current.push(
        window.setTimeout(() => {
          setPos(index);
          if (step === distance) setSpinning(false);
        }, t),
      );
    }
  };

  const down = (e: PointerEvent<HTMLDivElement>) => {
    if (e.pointerType === "mouse" && e.button !== 0) return;
    drag.current = { id: e.pointerId, startX: e.clientX, moved: false };
  };
  const move = (e: PointerEvent<HTMLDivElement>) => {
    const d = drag.current;
    if (!d || e.pointerId !== d.id) return;
    const dx = e.clientX - d.startX;
    if (!d.moved) {
      if (Math.abs(dx) < DRAG_START) return;
      d.moved = true;
      cancelSpin();
      e.currentTarget.setPointerCapture(e.pointerId);
      setDragging(true);
    }
    setDragX(dx);
  };
  const up = (e: PointerEvent<HTMLDivElement>, cancelled = false) => {
    const d = drag.current;
    drag.current = null;
    if (!d || e.pointerId !== d.id || !d.moved) return;
    suppress.current = true;
    window.setTimeout(() => (suppress.current = false), 0);
    if (e.currentTarget.hasPointerCapture(e.pointerId))
      e.currentTarget.releasePointerCapture(e.pointerId);
    const dx = cancelled ? 0 : e.clientX - d.startX;
    setDragging(false);
    setDragX(0);
    if (dx <= -DRAG_THRESHOLD) setPos((p) => wrap(p + 1));
    else if (dx >= DRAG_THRESHOLD) setPos((p) => wrap(p - 1));
  };

  // 보이는 카드: 가운데(0)와 좌우 한두 칸. 카드 수가 적으면 겹치지 않게 있는 만큼만 그린다
  const reach = n >= 5 ? 2 : n >= 3 ? 1 : 0;
  const slots: { k: number; s: Service }[] = [];
  for (let k = -reach; k <= reach; k++)
    slots.push({ k, s: deck[wrap(pos + k)] });
  if (n === 2) slots.push({ k: 1, s: deck[wrap(pos + 1)] });
  const seen = new Set<string>();
  const cards = slots.filter(({ s }) =>
    seen.has(s.id) ? false : (seen.add(s.id), true),
  );
  return (
    <div
      className="hero-rise relative"
      role="group"
      aria-roledescription="카드 목록"
      aria-label="서비스 카드. 좌우로 끌거나 뒤편 카드를 눌러 넘겨요"
    >
      <div className="absolute top-0 right-0 z-30">
        <button
          type="button"
          className="inline-flex h-ctl-sm items-center gap-1.5 rounded-pill border border-border bg-card px-3.5 text-13 font-semibold text-ink hover:border-border-strong disabled:opacity-60"
          onClick={spin}
          disabled={n < 2}
          aria-label="랜덤으로 서비스 고르기"
          aria-busy={spinning}
        >
          <Icon name="spark" size={14} />
          랜덤
        </button>
      </div>
      <div
        className="relative mx-auto h-[min(500px,calc(100vw*1.15))] max-w-[860px] touch-pan-y select-none [perspective:1400px] @max-[560px]/app:h-[430px]"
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
        onKeyDown={(e) => {
          if (e.key === "ArrowLeft") go(-1);
          if (e.key === "ArrowRight") go(1);
        }}
      >
        {cards.map(({ k, s }) => {
          const a = Math.abs(k);
          const style: CSSProperties = {
            transform: `translateX(-50%) translateX(calc(${k * SPREAD}% + ${dragX}px)) scale(${1 - 0.14 * a}) rotateY(${-k * 14}deg)`,
            zIndex: 20 - a,
            opacity: a >= 2 ? 0 : a === 1 ? 0.92 : 1,
            pointerEvents: a >= 2 ? "none" : undefined,
          };
          return (
            <div
              key={s.id}
              className={cx(
                "hero-card absolute top-8 left-1/2 w-[min(400px,74%)]",
                dragging && "transition-none!",
              )}
              style={style}
              data-slot={k}
            >
              <ServiceCard s={s} heading="h2" previewOnly={k !== 0} />
              {k !== 0 && a < 2 && (
                <button
                  type="button"
                  className="absolute inset-0 z-10 cursor-pointer rounded-sm"
                  aria-label={`${s.name} 카드를 가운데로`}
                  onClick={() => go(k)}
                />
              )}
            </div>
          );
        })}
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
      {open && (
        <div
          role="dialog"
          aria-label="관심 카테고리 변경"
          className="animate-pop absolute top-[calc(100%+10px)] left-1/2 z-40 w-[min(320px,86vw)] -translate-x-1/2 rounded-lg border border-border bg-card p-4 shadow-pop"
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
