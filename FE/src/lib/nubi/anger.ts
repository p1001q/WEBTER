/** 누비 연타·화남 상태. 화면(DOM)과 무관한 순수 함수라 시험할 수 있다. */

/** 이 간격(ms) 이상 입력이 끊기면 연타 누적을 끝낸다 */
export const ANGER_GAP_MS = 3000;
/** 이 횟수부터 점차 붉어진다 */
export const BLUSH_FROM = 10;
/** 이 횟수에 화난 상태가 된다 */
export const ANGRY_AT = 30;
/** 화난 상태가 저절로 풀리기까지 */
export const ANGRY_MS = 3 * 60 * 1000;

export interface AngerState {
  count: number;
  lastClick: number;
  /** 화난 상태가 풀릴 시각. null 이면 화나지 않음 */
  angryUntil: number | null;
}
export type CalmReason = "timeout" | "apology";

export const createAnger = (): AngerState => ({
  count: 0,
  lastClick: 0,
  angryUntil: null,
});

export const isAngry = (s: AngerState) => s.angryUntil !== null;

/**
 * 클릭 한 번을 반영한다. 화난 상태에서는 풀리는 시각을 늘리지 않는다.
 * 직전 클릭과 3초 이상 떨어져 있으면 새로 센다.
 */
export function clickAnger(s: AngerState, now: number): AngerState {
  if (isAngry(s)) return { ...s, lastClick: now };
  const fresh = s.count === 0 || now - s.lastClick >= ANGER_GAP_MS;
  const count = fresh ? 1 : s.count + 1;
  return count >= ANGRY_AT
    ? { count, lastClick: now, angryUntil: now + ANGRY_MS }
    : { count, lastClick: now, angryUntil: null };
}

/** 시간이 흐른 뒤의 상태. 3초 입력이 없으면 카운트를 비우고, 3분이 지나면 화를 푼다. */
export function tickAnger(
  s: AngerState,
  now: number,
): { state: AngerState; calmed?: CalmReason } {
  if (isAngry(s)) {
    return now >= (s.angryUntil as number)
      ? { state: createAnger(), calmed: "timeout" }
      : { state: s };
  }
  if (s.count > 0 && now - s.lastClick >= ANGER_GAP_MS)
    return { state: createAnger() };
  return { state: s };
}

/** 사과를 받으면 바로 푼다 */
export const apologize = (): AngerState => createAnger();

/** 몸이 붉어지는 정도(0~1). 10회 이후 점차 늘어 30회에 1 이다. */
export function heatOf(s: AngerState): number {
  if (isAngry(s)) return 1;
  if (s.count < BLUSH_FROM) return 0;
  return Math.min(1, (s.count - BLUSH_FROM + 1) / (ANGRY_AT - BLUSH_FROM + 1));
}

/** 다음에 상태가 바뀔 수 있는 시각(타이머용). 바뀔 일이 없으면 null */
export function nextAngerCheck(s: AngerState): number | null {
  if (isAngry(s)) return s.angryUntil;
  return s.count > 0 ? s.lastClick + ANGER_GAP_MS : null;
}

/** 로컬 장난 확률(화난 상태에서 사과가 아닌 질문) */
export const JOKE_RATE = 0.4;

/**
 * 외부 AI 호출 전에 로컬에서 장난 답변을 쓸지 정한다. 사과 판별이 항상 먼저다.
 * 연속 사용을 막지 않는다.
 */
export function decideJoke(
  angry: boolean,
  apology: boolean,
  random: () => number = Math.random,
): boolean {
  if (!angry || apology) return false;
  return random() < JOKE_RATE;
}
