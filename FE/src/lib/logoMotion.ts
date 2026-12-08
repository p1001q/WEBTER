/** 로고 인터랙션의 값 계산. 화면(DOM)과 무관한 순수 함수라 시험할 수 있다. */

/** 글자 한 바퀴 회전 시간 */
export const TURN_MS = 500;
/** 회전 때 보이는 입체감(글자 높이 대비) */
export const TURN_DEPTH = 0.05;
/** 마침표 클릭 뒤 누비가 완성되기까지 */
export const MORPH_MS = 700;

export const clamp = (v: number, min = 0, max = 1) =>
  Math.max(min, Math.min(max, v));
export const smooth = (value: number) => {
  const t = clamp(value);
  return t * t * (3 - 2 * t);
};
export const phase = (p: number, start: number, end: number) =>
  smooth((p - start) / (end - start));

/**
 * 진입 방향. 마우스가 오른쪽으로 들어오면 1, 왼쪽이면 -1.
 * 움직임이 거의 없으면 글자 중심의 어느 쪽에서 들어왔는지로 정한다.
 */
export function entryDirection(
  previousX: number,
  currentX: number,
  centerX: number,
): 1 | -1 {
  const delta = currentX - previousX;
  if (Math.abs(delta) > 0.25) return delta > 0 ? 1 : -1;
  return currentX < centerX ? 1 : -1;
}

export interface TurnState {
  busy: boolean;
  direction: 1 | -1;
  start: number;
  duration: number;
  angle: number;
}
export const createTurn = (): TurnState => ({
  busy: false,
  direction: 1,
  start: 0,
  duration: TURN_MS,
  angle: 0,
});

/** 회전 중이면 거절한다(시작한 회전은 끝까지 가고 추가 입력은 무시). */
export function beginTurn(
  state: TurnState,
  direction: 1 | -1,
  now: number,
  duration = TURN_MS,
): boolean {
  if (state.busy) return false;
  state.busy = true;
  state.direction = direction;
  state.start = now;
  state.duration = duration;
  state.angle = 0;
  return true;
}

export function advanceTurn(state: TurnState, now: number): boolean {
  if (!state.busy) return false;
  const t = clamp((now - state.start) / state.duration);
  state.angle = state.direction * Math.PI * 2 * smooth(t);
  if (t === 1) {
    state.angle = 0;
    state.busy = false;
  }
  return true;
}

export interface TurnTransform {
  /** 면과 옆면 조각에 곱하는 [a b c d e f] 행렬 */
  slice: (z: number) => string;
  face: string;
  depth: number;
}

/** 회전 각도에서 얇은 입체감을 주는 변환. 실제 3D 대신 평면 글자를 가로로 눌러 옆면을 겹친다. */
export function turnTransform(
  angle: number,
  letterHeight: number,
  depthRatio = TURN_DEPTH,
): TurnTransform {
  const c = Math.cos(angle);
  const sin = Math.sin(angle);
  const cos = Math.abs(c) < 0.015 ? 0.015 * (c < 0 ? -1 : 1) : c;
  const depth = letterHeight * depthRatio;
  const shear = sin * 0.055;
  return {
    depth,
    slice: (z) => `matrix(${cos} ${shear} 0 1 ${z * sin} 0)`,
    face: `matrix(${cos} ${shear} 0 1 ${depth * 0.5 * sin} 0)`,
  };
}

// ---- 윤곽 변신 ----
export type Pt = [number, number];

export function resample(points: readonly Pt[], count = 120): Pt[] {
  const lengths = [0];
  for (let i = 0; i < points.length; i++) {
    const a = points[i];
    const b = points[(i + 1) % points.length];
    lengths.push(
      lengths[lengths.length - 1] + Math.hypot(b[0] - a[0], b[1] - a[1]),
    );
  }
  let edge = 0;
  return Array.from({ length: count }, (_, i) => {
    const d = (lengths[lengths.length - 1] * i) / count;
    while (edge < points.length - 1 && lengths[edge + 1] < d) edge++;
    const a = points[edge];
    const b = points[(edge + 1) % points.length];
    const t = (d - lengths[edge]) / (lengths[edge + 1] - lengths[edge] || 1);
    return [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t] as Pt;
  });
}
const area = (points: readonly Pt[]) =>
  points.reduce((s, a, i) => {
    const b = points[(i + 1) % points.length];
    return s + a[0] * b[1] - b[0] * a[1];
  }, 0);
function normalized(points: readonly Pt[]): Pt[] {
  const xs = points.map((p) => p[0]);
  const ys = points.map((p) => p[1]);
  const x = Math.min(...xs);
  const y = Math.min(...ys);
  const w = Math.max(...xs) - x;
  const h = Math.max(...ys) - y;
  return points.map(
    (p) => [(p[0] - x) / (w || 1), (p[1] - y) / (h || 1)] as Pt,
  );
}

/** 두 윤곽의 점 수와 방향·시작점을 맞춰 서로 보간할 수 있게 한다. */
export function alignContours(
  source: readonly Pt[],
  target: readonly Pt[],
  count = 120,
): { from: Pt[]; to: Pt[] } {
  const from = resample(source, count);
  const to = resample(
    area(source) * area(target) < 0 ? [...target].reverse() : target,
    count,
  );
  const a = normalized(from);
  const b = normalized(to);
  let shift = 0;
  let best = Infinity;
  for (let offset = 0; offset < count; offset++) {
    let error = 0;
    for (let i = 0; i < count; i++) {
      const p = a[i];
      const q = b[(i + offset) % count];
      error += (p[0] - q[0]) ** 2 + (p[1] - q[1]) ** 2;
    }
    if (error < best) {
      best = error;
      shift = offset;
    }
  }
  return { from, to: to.map((_, i) => to[(i + shift) % count]) };
}

/** 변신 진행도(0~1). 줄이기 설정이면 바로 끝까지 간다. */
export function advanceProgress(
  progress: number,
  target: 0 | 1,
  deltaMs: number,
  reduced = false,
  duration = MORPH_MS,
): number {
  if (reduced) return target;
  return clamp(
    progress + (target ? 1 : -1) * (Math.max(0, deltaMs) / duration),
  );
}
