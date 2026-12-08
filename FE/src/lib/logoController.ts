import { LOGO_COLORS, LOGO_LETTERS } from "./logoShapes";
import {
  advanceProgress,
  advanceTurn,
  alignContours,
  beginTurn,
  clamp,
  createTurn,
  entryDirection,
  phase,
  smooth,
  turnTransform,
  type Pt,
} from "./logoMotion";

const NS = "http://www.w3.org/2000/svg";
const SLICES = 11;

/** 누비 윤곽의 목표(원본 좌표계): 앞머리(W)·입(E)·꼬리(B)와 몸(마침표) */
const HAIR =
  "M420 166 Q580 54 740 166 C747 214 725 250 686 253 C635 255 603 211 580 177 C559 221 526 257 482 252 C445 248 416 211 420 166 Z";
const BODY_FROM = { cx: 1962, cy: 491, r: 44 };
const BODY_TO = { cx: 580, cy: 365, r: 255 };
/** 앞머리·입·꼬리의 변신 시작·끝 시점과 이동 호의 높이 */
const PARTS = [
  { begin: 0.09, end: 0.84, arc: -85 },
  { begin: 0.22, end: 0.94, arc: 95 },
  { begin: 0.13, end: 0.8, arc: 135 },
] as const;

function affine(
  points: Pt[],
  cx: number,
  cy: number,
  w: number,
  h: number,
): Pt[] {
  const xs = points.map((p) => p[0]);
  const ys = points.map((p) => p[1]);
  const minX = Math.min(...xs);
  const minY = Math.min(...ys);
  const sw = Math.max(...xs) - minX;
  const sh = Math.max(...ys) - minY;
  return points.map(([x, y]) => [
    cx - w / 2 + ((x - minX) / sw) * w,
    cy - h / 2 + ((y - minY) / sh) * h,
  ]);
}
const polygonPath = (points: Pt[]) =>
  points
    .map((p, i) => `${i ? "L" : "M"}${p[0].toFixed(2)} ${p[1].toFixed(2)}`)
    .join(" ") + "Z";

function sampleSvgPath(svg: SVGSVGElement, d: string): Pt[] {
  const path = document.createElementNS(NS, "path");
  path.setAttribute("d", d);
  svg.append(path);
  const length = path.getTotalLength();
  const points = Array.from({ length: 160 }, (_, i) => {
    const p = path.getPointAtLength((length * i) / 160);
    return [p.x, p.y] as Pt;
  });
  path.remove();
  return points;
}

/**
 * 로고 SVG에 인터랙션을 붙인다.
 * - 글자(W·E·B·T·E·R)에 마우스가 들어오면 그 글자만 진입 방향으로 한 바퀴 돈다.
 * - 마침표를 클릭하면 누비로 변신한다. 호버만으로는 변신하지 않고, 이때는 홈 이동도 막는다.
 * 돌려주는 함수가 모든 리스너와 애니메이션을 정리한다.
 */
export function attachLogo(svg: SVGSVGElement): () => void {
  const q = <T extends Element>(sel: string) => svg.querySelector<T>(sel);
  const reduced = () => matchMedia("(prefers-reduced-motion: reduce)").matches;
  const turns = Array.from({ length: 6 }, createTurn);
  const slices: SVGPathElement[][] = [];
  const groups = Array.from({ length: 6 }, (_, i) =>
    q<SVGGElement>(`[data-letter="${i}"]`),
  );
  const faces = Array.from({ length: 6 }, (_, i) =>
    q<SVGPathElement>(`[data-face="${i}"]`),
  );
  const hits = Array.from({ length: 7 }, (_, i) =>
    q<SVGPathElement>(`[data-hit="${i}"]`),
  );
  const dot = q<SVGPathElement>("[data-dot]");
  const body = q<SVGCircleElement>("[data-body]");
  const parts = [0, 1, 2].map((i) => q<SVGPathElement>(`[data-morph="${i}"]`));
  const eyeL = q<SVGEllipseElement>('[data-eye="l"]');
  const eyeR = q<SVGEllipseElement>('[data-eye="r"]');
  if (!dot || !body || !eyeL || !eyeR || parts.some((p) => !p)) return () => {};

  let prevX = 0;
  let progress = 0;
  let target: 0 | 1 = 0;
  let frame = 0;
  let last = 0;
  svg.dataset.logoState = "logo";

  // 변신 윤곽(앞머리·입·꼬리)을 글자 윤곽과 맞춘다
  const loopOf = (i: number) =>
    LOGO_LETTERS[i].loops[0].map(([x, y]) => [x, y] as Pt);
  const targets = [
    sampleSvgPath(svg, HAIR),
    affine(loopOf(1), 580, 414, 94, 122),
    affine(loopOf(2), 830, 365, 184, 236),
  ];
  const contours = [0, 1, 2].map((i) => alignContours(loopOf(i), targets[i]));

  function ensureSlices(i: number) {
    if (slices[i]) return slices[i];
    const g = groups[i];
    const face = faces[i];
    const holder = document.createElementNS(NS, "g");
    holder.setAttribute("data-slices", String(i));
    holder.setAttribute("display", "none");
    const d = face?.getAttribute("d") ?? "";
    const list = Array.from({ length: SLICES }, () => {
      const p = document.createElementNS(NS, "path");
      p.setAttribute("d", d);
      p.setAttribute("fill", LOGO_COLORS[i].side);
      p.setAttribute("fill-rule", "evenodd");
      holder.append(p);
      return p;
    });
    g?.insertBefore(holder, face ?? null);
    slices[i] = list;
    return list;
  }

  function drawTurn(i: number) {
    const state = turns[i];
    const holder = groups[i]?.querySelector<SVGGElement>("[data-slices]");
    const face = faces[i];
    if (!face) return;
    if (!state.busy) {
      face.removeAttribute("transform");
      holder?.setAttribute("display", "none");
      return;
    }
    const t = turnTransform(state.angle, LOGO_LETTERS[i].bounds[3]);
    holder?.removeAttribute("display");
    slices[i]?.forEach((el, j) => {
      el.setAttribute("transform", t.slice((j / (SLICES - 1) - 0.5) * t.depth));
    });
    face.setAttribute("transform", t.face);
  }

  function drawMorph() {
    const p = progress;
    const travel = smooth(clamp(phase(p, 0, 0.77)));
    body!.setAttribute(
      "cx",
      String(BODY_FROM.cx + (BODY_TO.cx - BODY_FROM.cx) * travel),
    );
    body!.setAttribute(
      "cy",
      String(
        BODY_FROM.cy +
          (BODY_TO.cy - BODY_FROM.cy) * travel -
          Math.sin(Math.PI * travel) * 92,
      ),
    );
    body!.setAttribute(
      "r",
      String(BODY_FROM.r + (BODY_TO.r - BODY_FROM.r) * phase(p, 0.02, 0.81)),
    );
    body!.setAttribute("opacity", String(phase(p, 0, 0.09)));
    dot!.setAttribute("opacity", String(1 - phase(p, 0, 0.07)));
    contours.forEach((c, i) => {
      const part = PARTS[i];
      const t = phase(p, part.begin, part.end);
      const arc = Math.sin(Math.PI * t) * part.arc;
      const pts = c.from.map(
        (a, k) =>
          [
            a[0] + (c.to[k][0] - a[0]) * t,
            a[1] + (c.to[k][1] - a[1]) * t + arc,
          ] as Pt,
      );
      parts[i]!.setAttribute("d", polygonPath(pts));
      const appear = phase(p, part.begin, part.begin + 0.13);
      parts[i]!.setAttribute("opacity", String(appear));
      groups[i]?.setAttribute("opacity", String(1 - appear));
    });
    const eyes = phase(p, 0.78, 1);
    eyeL!.setAttribute("opacity", String(eyes));
    eyeR!.setAttribute("opacity", String(eyes));
    svg.dataset.logoState = p === 0 ? "logo" : p >= 1 ? "nubi" : "forming";
  }

  function tick(now: number) {
    frame = 0;
    const delta = last ? now - last : 0;
    last = now;
    let keep = false;
    turns.forEach((s, i) => {
      if (advanceTurn(s, now)) drawTurn(i);
      keep ||= s.busy;
    });
    if (progress !== target) {
      progress = advanceProgress(progress, target, delta, reduced());
      drawMorph();
      keep ||= progress !== target;
    }
    if (keep) frame = requestAnimationFrame(tick);
    else last = 0;
  }
  const wake = () => {
    if (!frame) frame = requestAnimationFrame(tick);
  };

  const cleanups: Array<() => void> = [];
  const on = <K extends keyof SVGElementEventMap>(
    el: Element | null,
    type: K,
    fn: (e: SVGElementEventMap[K]) => void,
  ) => {
    el?.addEventListener(type, fn as EventListener);
    cleanups.push(() => el?.removeEventListener(type, fn as EventListener));
  };

  on(svg, "pointermove", (e) => {
    prevX = (e as PointerEvent).clientX;
  });
  hits.slice(0, 6).forEach((hit, i) => {
    on(hit, "pointerenter", (ev) => {
      const e = ev as PointerEvent;
      if (e.pointerType === "touch" || reduced()) return;
      // 누비로 바뀌는 글자(W·E·B)는 변신이 시작되면 돌지 않는다
      if (i < 3 && target === 1) return;
      const rect = hit!.getBoundingClientRect();
      const dir = entryDirection(prevX, e.clientX, rect.left + rect.width / 2);
      ensureSlices(i);
      if (beginTurn(turns[i], dir, performance.now())) {
        drawTurn(i);
        wake();
      }
    });
  });
  on(hits[6], "click", (e) => {
    if (target === 1) return;
    // 마침표 클릭은 홈 이동이 아니라 변신이다
    e.preventDefault();
    e.stopPropagation();
    target = 1;
    hits[6]!.style.pointerEvents = "none";
    for (const i of [0, 1, 2]) {
      turns[i].busy = false;
      turns[i].angle = 0;
      drawTurn(i);
    }
    wake();
  });

  return () => {
    cleanups.forEach((fn) => fn());
    if (frame) cancelAnimationFrame(frame);
  };
}
