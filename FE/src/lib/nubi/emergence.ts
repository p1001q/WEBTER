import type { Vec } from "./physics";
import { BODY_TO, NUBI_VIEWBOX } from "./shapes";

export interface SourceRect {
  x: number;
  y: number;
  width: number;
  height: number;
}

const [, , viewWidth, viewHeight] = NUBI_VIEWBOX.split(" ").map(Number);
const [viewX, viewY] = NUBI_VIEWBOX.split(" ").map(Number);
const smooth = (n: number) => {
  const t = Math.max(0, Math.min(1, n));
  return t * t * (3 - 2 * t);
};
export const EMERGE_GROW_MS = 480;
const HANDOFF_MS = 100;

/** 로고의 몸 원과 화면 누비의 몸 원을 같은 위치·크기로 맞춘 뒤 커지고 이동한다. */
export function emergenceFrame(
  from: SourceRect,
  to: Vec,
  size: number,
  elapsed: number,
) {
  // 정사각형 SVG 안의 viewBox는 위아래 여백이 생긴다. 몸 중심은 박스 중심과 가로 위치가 다르다.
  const anchor = {
    x: ((BODY_TO.cx - viewX) / viewWidth) * size,
    y: ((BODY_TO.cy - viewY + (viewWidth - viewHeight) / 2) / viewWidth) * size,
  };
  const center = { x: from.x + from.width / 2, y: from.y + from.height / 2 };
  const startScale = (from.width * viewWidth) / (BODY_TO.r * 2 * size);
  const grownScale = Math.max(1, startScale);
  const grow = smooth((elapsed - HANDOFF_MS) / EMERGE_GROW_MS);
  const launch = { x: center.x, y: center.y + 24 };
  const target = { x: to.x + anchor.x, y: to.y + anchor.y };
  const distance = Math.hypot(target.x - launch.x, target.y - launch.y);
  const flightMs = Math.min(1450, Math.max(800, distance * 0.7));
  const departure = HANDOFF_MS + EMERGE_GROW_MS;
  const flight = smooth((elapsed - departure) / flightMs);
  const scale =
    elapsed <= departure
      ? startScale + (grownScale - startScale) * grow
      : grownScale + (1 - grownScale) * flight;
  const c =
    elapsed <= departure
      ? { x: center.x, y: center.y + 24 * grow }
      : {
          x: launch.x + (target.x - launch.x) * flight,
          y:
            launch.y +
            (target.y - launch.y) * flight -
            Math.sin(Math.PI * flight) ** 2 * Math.min(55, distance * 0.08),
        };
  return {
    pos: { x: c.x - anchor.x * scale, y: c.y - anchor.y * scale },
    scale,
    done: elapsed >= departure + flightMs,
  };
}
