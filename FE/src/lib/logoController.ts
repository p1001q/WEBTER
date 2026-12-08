import { LOGO_COLORS, LOGO_LETTERS } from "./logoShapes";
import { BODY_TO, HAIR, affine, polygonPath } from "./nubi/shapes";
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
const BODY_FROM = { cx: 1962, cy: 491, r: 44 };
/** 앞머리·입·꼬리의 변신 시작·끝 시점과 이동 호의 높이 */
const PARTS = [
  { begin: 0.09, end: 0.84, arc: -85 },
  { begin: 0.22, end: 0.94, arc: 95 },
  { begin: 0.13, end: 0.8, arc: 135 },
] as const;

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
export interface LogoHooks {
  /** 마침표 클릭이 누비 호출이 될 수 있는지(로그인 회원·홈·누비가 숨겨진 상태) */
  canSummon: () => boolean;
  /** 변신이 끝나 누비가 화면으로 나올 때. 로고 속 누비의 화면 영역을 넘긴다 */
  onSummon: (rect: {
    x: number;
    y: number;
    width: number;
    height: number;
  }) => void;
  /** 로고 W·E·B·마침표가 돌아오는 시각(ms). 없으면 null */
  restoreAt: () => number | null;
  clearRestore: () => void;
}

/** 누비가 로고에서 빠져나간 뒤 글자가 서서히 돌아오는 시간 */
export const RESTORE_FADE_MS = 800;
const NUBI_FADE_MS = 250;

export function attachLogo(svg: SVGSVGElement, hooks: LogoHooks): () => void {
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
  let summoned = false;
  let nubiAlpha = 1;
  let nubiFadeStart = 0;
  let wakeTimer: ReturnType<typeof setTimeout> | undefined;
  /** W·E·B·마침표의 보임 정도. 누비를 부른 뒤 5초 동안 0 이고 그 뒤 서서히 1 로 돌아온다 */
  const logoAlpha = () => {
    const at = hooks.restoreAt();
    return at === null ? 1 : clamp((Date.now() - at) / RESTORE_FADE_MS);
  };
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
    const la = logoAlpha();
    const bodyAlpha = nubiAlpha;
    body!.setAttribute("opacity", String(phase(p, 0, 0.09) * bodyAlpha));
    dot!.setAttribute("opacity", String((1 - phase(p, 0, 0.07)) * la));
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
      parts[i]!.setAttribute("opacity", String(appear * bodyAlpha));
      groups[i]?.setAttribute("opacity", String((1 - appear) * la));
    });
    const eyes = phase(p, 0.78, 1);
    eyeL!.setAttribute("opacity", String(eyes * bodyAlpha));
    eyeR!.setAttribute("opacity", String(eyes * bodyAlpha));
    hits[6]!.style.pointerEvents = la < 1 || p > 0 ? "none" : "";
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
    if (target === 1 && progress === 1 && !summoned) {
      // 누비가 완성되면 화면으로 내보내고 로고에는 TER 만 남긴다
      summoned = true;
      hooks.onSummon(body!.getBoundingClientRect().toJSON());
      nubiFadeStart = now;
    }
    if (summoned) {
      nubiAlpha = reduced()
        ? 0
        : clamp(1 - (now - nubiFadeStart) / NUBI_FADE_MS);
      if (nubiAlpha === 0) {
        // 로고 속 누비를 치우고 글자 상태를 처음으로 되돌린다(글자는 복원 시각까지 숨김)
        summoned = false;
        target = 0;
        progress = 0;
        nubiAlpha = 1;
        turns.forEach((st, i) => {
          st.busy = false;
          st.angle = 0;
          drawTurn(i);
        });
      }
      drawMorph();
      keep = true;
    }
    if (hooks.restoreAt() !== null) {
      const at = hooks.restoreAt() as number;
      const rest = at + RESTORE_FADE_MS;
      if (Date.now() >= rest) {
        hooks.clearRestore();
        drawMorph();
      } else if (Date.now() >= at) {
        drawMorph();
        keep = true;
      } else if (!summoned) {
        drawMorph();
        // 복원 시각까지 기다리는 동안은 매 프레임 그리지 않고 그때 깨운다
        clearTimeout(wakeTimer);
        wakeTimer = setTimeout(wake, Math.max(0, at - Date.now()));
      }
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
      // 누비로 바뀌는 글자(W·E·B)는 변신이 시작되거나 숨겨진 동안 돌지 않는다
      if (i < 3 && (target === 1 || logoAlpha() < 1)) return;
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
    // 마침표 클릭은 홈 이동이 아니다. 누비를 부를 수 있을 때만 변신하고, 아니면 아무 일도 하지 않는다
    e.preventDefault();
    e.stopPropagation();
    if (target === 1 || logoAlpha() < 1 || !hooks.canSummon()) return;
    target = 1;
    for (const i of [0, 1, 2]) {
      turns[i].busy = false;
      turns[i].angle = 0;
      drawTurn(i);
    }
    wake();
  });

  // 이미 복원 대기 중이면(새로고침·페이지 이동 뒤) 지금 시각에 맞는 로고 상태를 바로 그린다
  if (hooks.restoreAt() !== null) {
    drawMorph();
    wake();
  }

  return () => {
    cleanups.forEach((fn) => fn());
    if (frame) cancelAnimationFrame(frame);
    clearTimeout(wakeTimer);
  };
}
