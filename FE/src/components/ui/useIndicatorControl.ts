"use client";

import {
  useCallback,
  useRef,
  type CSSProperties,
  type MouseEvent,
  type PointerEvent,
  type RefObject,
} from "react";

/** 표시자(알약·밑줄)가 선택 항목 위치로 움직이는 시간 */
const MOVE_MS = 280;
const DRAG_START_PX = 5;

interface Options<T> {
  root: RefObject<HTMLElement | null>;
  indicator: RefObject<HTMLElement | null>;
  /** 선택지 버튼을 값 순서대로 고르는 선택자 */
  itemSelector: string;
  /** 선택된 버튼을 가리키는 선택자 */
  selectedSelector: string;
  values: readonly T[];
  value: T;
  onChange: (v: T) => void;
  /** 표시자를 선택된 버튼 위치에 맞춘다. animate=false 이면 바로 옮긴다 */
  place: (animate: boolean) => void;
  /** 선택지가 3개 이상일 때 같은 버튼을 연속해서 누르면 오른쪽 칸으로 순환한다 */
  cycle?: boolean;
  /** true 이면 드래그를 시작하지 않는다(가로 스크롤 중인 탭 등) */
  dragDisabled?: () => boolean;
  /** 선택 표시자가 움직이는 방향. 기본 x(가로), 세로 목록은 y */
  axis?: "x" | "y";
}

/*
 * 표시자·컨트롤 요소를 직접 바꾸는 동작은 컴포넌트 밖의 함수로 둔다(React Compiler 가 훅 인자의 변경을 막는다).
 */
type DragState = {
  pointerId: number;
  start: number;
  startPos: number;
  moved: boolean;
};
const setRef = <V>(ref: { current: V }, value: V) => {
  ref.current = value;
};
const markMoved = (d: DragState) => {
  d.moved = true;
};
function beginDrag(r: HTMLElement, p: HTMLElement, pointerId: number) {
  r.setPointerCapture(pointerId);
  p.style.transition = "none";
  r.dataset.dragging = "";
}
function moveIndicator(p: HTMLElement, x: number, y: boolean) {
  p.style.transform = y ? `translateY(${x}px)` : `translateX(${x}px)`;
}
function endDrag(r: HTMLElement, p: HTMLElement, pointerId: number) {
  delete r.dataset.dragging;
  if (r.hasPointerCapture(pointerId)) r.releasePointerCapture(pointerId);
  p.style.transition = "";
}
/** 놓은 위치(표시자 중심)에서 가장 가까운 칸의 번호 */
function nearestIndex(list: HTMLElement[], p: HTMLElement, y: boolean): number {
  const m = /translate[XY]\((-?[\d.]+)px\)/.exec(p.style.transform);
  const pos = (el: HTMLElement) => (y ? el.offsetTop : el.offsetLeft);
  const size = (el: HTMLElement) => (y ? el.offsetHeight : el.offsetWidth);
  const mid = (m ? Number(m[1]) : pos(p)) + size(p) / 2;
  return list.reduce(
    (best, el, i) => {
      const gap = Math.abs(pos(el) + size(el) / 2 - mid);
      return gap < best.gap ? { gap, i } : best;
    },
    { gap: Infinity, i: 0 },
  ).i;
}

/** 끝→처음 순환: 지금 표시자는 오른쪽으로 빠져나가고, 새 표시자는 왼쪽에서 들어온다 */
function playWrap(
  r: HTMLElement,
  p: HTMLElement,
  place: (animate: boolean) => void,
  y: boolean,
) {
  const T = y ? "translateY" : "translateX";
  const oldTransform = p.style.transform;
  const ghost = p.cloneNode(true) as HTMLElement;
  ghost.style.transition = "none";
  ghost.style.transform = oldTransform;
  ghost.setAttribute("data-ghost", "");
  r.appendChild(ghost);
  ghost
    .animate(
      [
        { transform: oldTransform },
        { transform: `${T}(${y ? r.clientHeight : r.clientWidth}px)` },
      ],
      { duration: MOVE_MS, easing: "ease-in", fill: "forwards" },
    )
    .finished.then(() => ghost.remove())
    .catch(() => ghost.remove());
  place(false);
  const target = p.style.transform;
  p.animate(
    [
      { transform: `${T}(${-(y ? p.offsetHeight : p.offsetWidth)}px)` },
      { transform: target },
    ],
    { duration: MOVE_MS, easing: "ease-out" },
  );
}

/**
 * 클릭 결과. 다른 버튼을 누르면 그 버튼으로 바로 가고, 선택지가 3개 이상일 때 같은 버튼을 연속해서 누르면
 * 현재 선택의 오른쪽 칸으로 순환한다(끝에서는 처음으로, wrapped=true).
 * 예) 칸이 1·2·3·4이고 1에서 시작해 3을 네 번 누르면 3 → 4 → 1 → 2, 3 다음 2를 누르면 3 → 2.
 */
export function resolveClick<T>(
  values: readonly T[],
  value: T,
  lastClicked: T | null,
  clicked: T,
  cycle: boolean,
): { next: T; wrapped: boolean } {
  const n = values.length;
  if (cycle && n >= 3 && lastClicked === clicked) {
    const i = (values.indexOf(value) + 1) % n;
    return { next: values[i], wrapped: i === 0 };
  }
  return { next: clicked, wrapped: false };
}

const reducedMotion = () =>
  typeof window !== "undefined" &&
  window.matchMedia("(prefers-reduced-motion: reduce)").matches;

/**
 * 선택 표시자를 쓰는 컨트롤의 공통 동작.
 * - 클릭: 다른 버튼은 그 위치로 바로 이동, 선택지가 3개 이상이면 같은 버튼 연속 클릭은 오른쪽 칸으로 순환
 * - 끝 → 처음 순환: 표시자가 오른쪽으로 빠져나가고 왼쪽에서 들어온다
 * - 드래그: 선택된 버튼을 잡고 컨트롤 안에서만 움직이며, 놓은 위치에서 가장 가까운 칸을 선택한다
 * 드래그 직후에 따라오는 클릭은 버려서 링크나 버튼이 함께 눌리지 않게 한다.
 */
export function useIndicatorControl<T>({
  root,
  indicator,
  itemSelector,
  selectedSelector,
  values,
  value,
  onChange,
  place,
  cycle,
  dragDisabled,
  axis = "x",
}: Options<T>) {
  const vertical = axis === "y";
  const lastClicked = useRef<T | null>(null);
  const wrapping = useRef(false);
  const drag = useRef<DragState | null>(null);
  const suppressClick = useRef(false);

  const items = useCallback(
    () =>
      Array.from(
        root.current?.querySelectorAll<HTMLElement>(itemSelector) ?? [],
      ),
    [root, itemSelector],
  );

  /** 선택이 바뀐 뒤 표시자를 맞춘다. 끝→처음 순환이면 나가고 들어오는 모션을 쓴다 */
  const settle = useCallback(
    (animate: boolean) => {
      const r = root.current;
      const p = indicator.current;
      const wrap = wrapping.current;
      setRef(wrapping, false);
      if (!wrap || !animate || !r || !p || reducedMotion()) {
        place(animate);
        return;
      }
      playWrap(r, p, place, vertical);
    },
    [root, indicator, place, vertical],
  );

  const onItemClick = useCallback(
    (v: T) => {
      const { next, wrapped } = resolveClick(
        values,
        value,
        lastClicked.current,
        v,
        !!cycle,
      );
      if (wrapped) setRef(wrapping, true);
      setRef(lastClicked, v);
      if (next !== value) onChange(next);
    },
    [cycle, value, values, onChange],
  );

  const onPointerDown = useCallback(
    (e: PointerEvent<HTMLElement>) => {
      if (e.pointerType === "mouse" && e.button !== 0) return;
      if (dragDisabled?.()) return;
      // 세로 목록은 터치 스크롤과 겹치므로 마우스·펜으로만 끌 수 있다
      if (vertical && e.pointerType === "touch") return;
      const hit = (e.target as HTMLElement).closest(itemSelector);
      const selected =
        root.current?.querySelector<HTMLElement>(selectedSelector);
      if (!hit || !selected || hit !== selected) return;
      drag.current = {
        pointerId: e.pointerId,
        start: vertical ? e.clientY : e.clientX,
        startPos: vertical ? selected.offsetTop : selected.offsetLeft,
        moved: false,
      };
    },
    [dragDisabled, itemSelector, root, selectedSelector, vertical],
  );

  const onPointerMove = useCallback(
    (e: PointerEvent<HTMLElement>) => {
      const d = drag.current;
      const r = root.current;
      const p = indicator.current;
      if (!d || e.pointerId !== d.pointerId || !r || !p) return;
      const dx = (vertical ? e.clientY : e.clientX) - d.start;
      if (!d.moved) {
        if (Math.abs(dx) < DRAG_START_PX) return;
        markMoved(d);
        beginDrag(r, p, e.pointerId);
      }
      const list = items();
      if (!list.length) return;
      const last = list[list.length - 1];
      const min = vertical ? list[0].offsetTop : list[0].offsetLeft;
      const max = vertical
        ? last.offsetTop + last.offsetHeight - p.offsetHeight
        : last.offsetLeft + last.offsetWidth - p.offsetWidth;
      const x = Math.min(Math.max(d.startPos + dx, min), max);
      moveIndicator(p, x, vertical);
    },
    [indicator, items, root, vertical],
  );

  const finishDrag = useCallback(
    (e: PointerEvent<HTMLElement>, cancelled: boolean) => {
      const d = drag.current;
      const r = root.current;
      const p = indicator.current;
      setRef(drag, null);
      if (!d || e.pointerId !== d.pointerId || !r || !p) return;
      if (!d.moved) return;
      setRef(suppressClick, true);
      // 클릭이 오지 않는 경우(취소·캡처 해제)에도 다음 입력에는 영향이 없게 한다
      window.setTimeout(() => setRef(suppressClick, false), 0);
      endDrag(r, p, e.pointerId);
      setRef(lastClicked, null);
      if (cancelled) {
        place(true);
        return;
      }
      const next = values[nearestIndex(items(), p, vertical)];
      if (next !== value) onChange(next);
      else place(true);
    },
    [indicator, items, onChange, place, root, value, values, vertical],
  );

  const rootProps = {
    onPointerDown,
    onPointerMove,
    onPointerUp: (e: PointerEvent<HTMLElement>) => finishDrag(e, false),
    onPointerCancel: (e: PointerEvent<HTMLElement>) => finishDrag(e, true),
    onClickCapture: (e: MouseEvent<HTMLElement>) => {
      if (!suppressClick.current) return;
      setRef(suppressClick, false);
      e.stopPropagation();
      e.preventDefault();
    },
    // 가로 드래그는 컨트롤이, 세로 스크롤은 페이지가 맡는다
    style: { touchAction: vertical ? "auto" : "pan-y" } as CSSProperties,
  };

  return { settle, onItemClick, rootProps };
}
