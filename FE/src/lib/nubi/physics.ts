/** 누비 이동·관성·말랑한 몸 변형. 화면과 무관한 순수 함수. */

export interface Vec {
  x: number;
  y: number;
}
export interface Box {
  width: number;
  height: number;
}

/** 놓을 때 속도 추정에 쓰는 최근 구간(ms) */
export const VELOCITY_WINDOW_MS = 100;
/** 놓았을 때 이 속도(px/s) 미만이면 관성을 주지 않는다 */
export const FLING_MIN = 60;
export const MAX_SPEED = 3800;

export interface Sample {
  x: number;
  y: number;
  t: number;
}

/** 최근 움직임과 놓는 시각으로 속도를 구한다. 잠깐 멈춘 뒤 놓으면 이전 속도를 버린다. */
export function releaseVelocity(samples: readonly Sample[], now: number): Vec {
  const last = samples[samples.length - 1];
  if (!last || now - last.t > 70) return { x: 0, y: 0 };
  // 오래 잡고 있다 짧게 던진 경우 pointerdown 표본을 섞으면 속도가 거의 0으로 희석된다.
  // 최근 움직임 구간 안의 표본끼리만 계산한다.
  const recent = samples.filter((s) => now - s.t <= VELOCITY_WINDOW_MS);
  if (recent.length < 2) return { x: 0, y: 0 };
  const a = recent[0];
  const dt = (now - a.t) / 1000;
  if (dt <= 0 || a === last) return { x: 0, y: 0 };
  const v = { x: (last.x - a.x) / dt, y: (last.y - a.y) / dt };
  const speed = Math.hypot(v.x, v.y);
  if (speed < FLING_MIN) return { x: 0, y: 0 };
  const k = speed > MAX_SPEED ? MAX_SPEED / speed : 1;
  return { x: v.x * k, y: v.y * k };
}

export interface Body {
  pos: Vec;
  vel: Vec;
}

/** 화면 안에서 누비 왼쪽 위 좌표가 가질 수 있는 범위 */
export function bounds(viewport: Box, size: number, margin = 8) {
  return {
    minX: margin,
    minY: margin,
    maxX: Math.max(margin, viewport.width - size - margin),
    maxY: Math.max(margin, viewport.height - size - margin),
  };
}
export const clampTo = (pos: Vec, b: ReturnType<typeof bounds>): Vec => ({
  x: Math.min(b.maxX, Math.max(b.minX, pos.x)),
  y: Math.min(b.maxY, Math.max(b.minY, pos.y)),
});

export interface InertiaOptions {
  /** 속도 감쇠(초당). 클수록 빨리 멈춘다 */
  friction: number;
  /** 화면 밖으로 나갔을 때 안으로 끌어당기는 스프링 */
  spring: number;
  damping: number;
}
export const FREE: InertiaOptions = {
  friction: 1.25,
  spring: 42,
  damping: 6.5,
};
/** 대화를 시작해 자리를 잡는 중: 급정지하지 않고 짧게 감속한다 */
export const SETTLE: InertiaOptions = { friction: 7, spring: 120, damping: 17 };

/**
 * 관성 한 걸음. 화면 가장자리를 넘으면 바깥으로 조금 나갔다가 스프링으로 안쪽에 복귀한다.
 * 속도와 안쪽 위치 오차가 충분히 작아지면 `rest: true`.
 */
export function stepInertia(
  body: Body,
  dt: number,
  b: ReturnType<typeof bounds>,
  options: InertiaOptions = FREE,
): { body: Body; rest: boolean } {
  const vel = { ...body.vel };
  const pos = { ...body.pos };
  // 작은 고정 상한으로 나눠 30/60/144Hz에서도 같은 감속·복귀를 유지한다.
  const duration = Math.max(0, Math.min(dt, 0.1));
  const steps = Math.max(1, Math.ceil(duration * 120));
  const step = duration / steps;
  const decay = Math.exp(-options.friction * step);
  const travel = options.friction > 0 ? (1 - decay) / options.friction : step;
  for (let i = 0; i < steps; i++) {
    const inside = clampTo(pos, b);
    for (const axis of ["x", "y"] as const) {
      const out = pos[axis] - inside[axis];
      if (out !== 0) {
        // 위치를 강제로 자르지 않고 바깥으로 나간 거리만큼 힘을 주어 되돌린다.
        vel[axis] +=
          (-options.spring * out - options.damping * vel[axis]) * step;
      }
      pos[axis] += vel[axis] * travel;
      vel[axis] *= decay;
    }
  }
  const after = clampTo(pos, b);
  const gap = Math.hypot(pos.x - after.x, pos.y - after.y);
  const speed = Math.hypot(vel.x, vel.y);
  if (speed < 6 && gap < 0.5)
    return { body: { pos: after, vel: { x: 0, y: 0 } }, rest: true };
  return { body: { pos, vel }, rest: false };
}

/** 말랑한 몸. j 는 몸이 한쪽으로 쏠린 정도(스프링 변위)이며 감쇠 진동한다. */
export interface Jelly {
  jx: number;
  jy: number;
  vx: number;
  vy: number;
}
export const createJelly = (): Jelly => ({ jx: 0, jy: 0, vx: 0, vy: 0 });

/**
 * 몸 변형을 한 걸음 진행한다. accel 은 누비의 가속도(px/s², 감속이면 반대 방향)이다.
 * 가속·감속에 반응해 늘어나고, 멈추면 출렁이다가 가라앉는다.
 */
export function stepJelly(
  j: Jelly,
  accel: Vec,
  dt: number,
  stiffness = 190,
  damping = 11,
  gain = 0.00018,
): Jelly {
  const step = Math.min(dt, 1 / 30);
  const vx =
    j.vx +
    (-stiffness * j.jx - damping * j.vx - accel.x * gain * stiffness) * step;
  const vy =
    j.vy +
    (-stiffness * j.jy - damping * j.vy - accel.y * gain * stiffness) * step;
  return clampJelly({ jx: j.jx + vx * step, jy: j.jy + vy * step, vx, vy });
}
const clampJelly = (j: Jelly): Jelly => {
  const m = Math.hypot(j.jx, j.jy);
  const max = 0.42;
  return m > max ? { ...j, jx: (j.jx / m) * max, jy: (j.jy / m) * max } : j;
};

/** 변형 크기와 늘어나는 방향(도)을 가로·세로 배율로 바꾼다 */
export function jellyScale(j: Jelly): {
  sx: number;
  sy: number;
  angle: number;
} {
  const m = Math.hypot(j.jx, j.jy);
  const angle = (Math.atan2(j.jy, j.jx) * 180) / Math.PI;
  // 늘어나는 방향은 길게, 수직 방향은 부피를 맞춰 얇게
  return { sx: 1 + m, sy: 1 / (1 + m), angle: m < 1e-4 ? 0 : angle };
}

export const jellyEnergy = (j: Jelly) =>
  Math.hypot(j.jx, j.jy) + Math.hypot(j.vx, j.vy) * 0.01;

/** 말풍선·입력창이 놓일 자리 */
export interface PanelPlacement {
  side: "right" | "left";
  left: number;
  /** 화면 아래에서부터의 거리(입력창 아래 가장자리) */
  bottom: number;
  width: number;
  /** 말풍선 최대 높이 */
  bubbleMax: number;
}

/**
 * 누비 오른쪽에 입력창을 두고 그 위에 말풍선을 쌓는다. 오른쪽에 자리가 없으면 왼쪽, 좁으면 폭을 줄인다.
 * viewport.height 는 키보드를 뺀 보이는 높이.
 */
export function placePanel(
  nubi: Vec,
  size: number,
  viewport: Box,
  inputHeight = 44,
  gap = 10,
  edge = 10,
  wanted = 280,
): PanelPlacement {
  const roomRight = viewport.width - (nubi.x + size + gap) - edge;
  const roomLeft = nubi.x - gap - edge;
  const side =
    roomRight >= Math.min(wanted, 200) || roomRight >= roomLeft
      ? "right"
      : "left";
  const room = side === "right" ? roomRight : roomLeft;
  const width = Math.max(140, Math.min(wanted, room));
  const left = side === "right" ? nubi.x + size + gap : nubi.x - gap - width;
  const centerY = nubi.y + size / 2;
  const inputTop = Math.min(
    viewport.height - edge - inputHeight,
    Math.max(edge + 120, centerY - inputHeight / 2),
  );
  const bottom = viewport.height - (inputTop + inputHeight);
  const bubbleMax = Math.max(96, Math.min(320, inputTop - edge - 8));
  return { side, left: Math.max(edge, left), bottom, width, bubbleMax };
}
