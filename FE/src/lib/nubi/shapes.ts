import { LOGO_LETTERS } from "../logoShapes";
import type { Pt } from "../logoMotion";

/** 누비 윤곽(로고 원본 좌표계): 앞머리(W)·입(E)·꼬리(B)와 몸(마침표). 로고 변신과 화면 위 누비가 같은 도형을 쓴다. */
export const HAIR =
  "M420 166 Q580 54 740 166 C747 214 725 250 686 253 C635 255 603 211 580 177 C559 221 526 257 482 252 C445 248 416 211 420 166 Z";
export const BODY_TO = { cx: 580, cy: 365, r: 255 };
export const EYE_L = { cx: 454, cy: 335, r: 17 };
export const EYE_R = { cx: 707, cy: 335, r: 17 };
/** 누비 전체가 들어가는 화면 영역 */
export const NUBI_VIEWBOX = "300 90 650 550";

export function affine(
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

export const polygonPath = (points: Pt[]) =>
  points
    .map((p, i) => `${i ? "L" : "M"}${p[0].toFixed(2)} ${p[1].toFixed(2)}`)
    .join(" ") + "Z";

const loopOf = (i: number) =>
  LOGO_LETTERS[i].loops[0].map(([x, y]) => [x, y] as Pt);

/** E 입과 B 꼬리의 윤곽 */
export const MOUTH_POINTS = affine(loopOf(1), 580, 414, 94, 122);
export const TAIL_POINTS = affine(loopOf(2), 830, 365, 184, 236);
export const MOUTH_PATH = polygonPath(MOUTH_POINTS);
export const TAIL_PATH = polygonPath(TAIL_POINTS);
