/**
 * 리포트(마이페이지)의 응답 형식과 표시 규칙. 화면 코드가 아닌 순수 함수만 둔다.
 * 값이 null이면 "집계 없음"이고 0은 실제 0건이다. 미수집·집계 중·계산 불가를 0으로 바꿔 보이지 않는다.
 */

export type Status =
  "READY" | "AGGREGATING" | "NOT_COLLECTED" | "PARTIAL" | "UNAVAILABLE";

export interface Figure {
  status: Status;
  value: number | null;
}
export interface Rate {
  status: Status;
  numerator: number | null;
  denominator: number | null;
  rate: number | null;
}
export interface Snapshot {
  metrics: {
    official: { views: number; launches: number };
    detail: { cardDirectConversion: Rate; viaDetailConversion: Rate };
  };
  reactions: {
    recommend: { added: number };
    notRecommend: { added: number };
  };
  impressions: { detailTransition: Rate };
}
export interface DayRow {
  day: string;
  views: number;
  launches: number;
  recommend: number;
  notRecommend: number;
}
export interface TargetService {
  id: number;
  name: string;
  visibility: string;
  /** 서비스 등록일(KST). 이 날짜 이전에는 실제 데이터가 없다. */
  registeredDate: string;
}
export interface Targets {
  services: TargetService[];
}
export interface Dashboard {
  period: { from: string; to: string; days: number };
  targets: TargetService[];
  current: Snapshot | null;
  previous: Snapshot | null;
  series: { daily: DayRow[] } | null;
}

export const PRESETS = [7, 30, 90] as const;
export type Days = (typeof PRESETS)[number];
export const DEFAULT_DAYS: Days = 30;
export const EVENT_WINDOW_DAYS = 7;
export const NO_DATA_TEXT = "집계 없음";

const DAY_MS = 86_400_000;

/** KST(UTC+9) 기준 오늘 날짜(yyyy-mm-dd). 브라우저 시간대와 무관하다. */
export function kstToday(now: number = Date.now()): string {
  return new Date(now + 9 * 3_600_000).toISOString().slice(0, 10);
}

export function shiftDate(date: string, days: number): string {
  return new Date(Date.parse(`${date}T00:00:00Z`) + days * DAY_MS)
    .toISOString()
    .slice(0, 10);
}

/** 오늘까지 포함한 최근 N일 */
export function presetRange(days: number, now?: number) {
  const to = kstToday(now);
  return { from: shiftDate(to, -(days - 1)), to };
}

export const fmtCount = (n: number) => n.toLocaleString("ko-KR");

const pct = (r: number) => `${(Math.round(r * 1000) / 10).toFixed(1)}%`;

/** 비율 문구. 분자·분모나 비율이 없으면 0%가 아니라 "집계 없음"이다. */
export function rateText(r: Rate | null | undefined): string {
  if (!r || r.numerator === null || r.denominator === null || r.rate === null)
    return NO_DATA_TEXT;
  return pct(r.rate);
}

/** 비율의 분자 / 분모. 값이 없으면 빈 문자열 */
export function rateBasis(r: Rate | null | undefined): string {
  return r && r.numerator !== null && r.denominator !== null
    ? `${fmtCount(r.numerator)} / ${fmtCount(r.denominator)}`
    : "";
}

// ---------------------------------------------------------------------------------------------------------------
// 지표 정의
// ---------------------------------------------------------------------------------------------------------------

export const COUNT_METRICS = [
  ["views", "조회수"],
  ["launches", "이용하기 수"],
  ["recommend", "좋아요 수"],
  ["notRecommend", "아쉬워요 수"],
] as const;
export type CountKey = (typeof COUNT_METRICS)[number][0];

export const RATE_METRICS = [
  ["cardToDetail", "카드 → 상세 이동률"],
  ["detailToUse", "상세 → 이용 이동률"],
  ["cardToUse", "카드에서 바로 이용률"],
] as const;
export type RateKey = (typeof RATE_METRICS)[number][0];

export function rateOf(
  s: Snapshot | null | undefined,
  key: RateKey,
): Rate | null {
  if (!s) return null;
  if (key === "cardToDetail") return s.impressions.detailTransition;
  if (key === "detailToUse") return s.metrics.detail.viaDetailConversion;
  return s.metrics.detail.cardDirectConversion;
}

export function countOf(
  s: Snapshot | null | undefined,
  key: CountKey,
): number | null {
  if (!s) return null;
  if (key === "views") return s.metrics.official.views;
  if (key === "launches") return s.metrics.official.launches;
  return key === "recommend"
    ? s.reactions.recommend.added
    : s.reactions.notRecommend.added;
}

/** 선택한 서비스들 중 가장 이른 등록일. 이보다 앞선 날짜에는 데이터가 없다. */
export function earliestRegistered(
  services: readonly TargetService[],
): string | null {
  return services.reduce<string | null>(
    (min, s) =>
      min === null || s.registeredDate < min ? s.registeredDate : min,
    null,
  );
}

export interface DayPoint {
  day: string;
  /** 서비스 등록 이전이라 집계가 없으면 null(0건이 아니다) */
  value: number | null;
}

/** 일별 값. 등록일 이전 날짜는 0이 아니라 null("집계 없음")이다. */
export function dailySeries(
  rows: readonly DayRow[],
  key: CountKey,
  registered: string | null,
): DayPoint[] {
  return rows.map((r) => ({
    day: r.day,
    value: registered !== null && r.day < registered ? null : r[key],
  }));
}

/** 값이 있는 날만 더한다. 값이 있는 날이 하나도 없으면 null */
export function sumPoints(points: readonly DayPoint[]): number | null {
  const have = points.filter((p) => p.value !== null);
  return have.length === 0
    ? null
    : have.reduce((s, p) => s + (p.value ?? 0), 0);
}

// ---------------------------------------------------------------------------------------------------------------
// 이벤트 전후 비교
// ---------------------------------------------------------------------------------------------------------------

export interface EventRange {
  from: string;
  to: string;
}

/** 기준 날짜 당일을 뺀 이전 7일(기준)과 이후 7일(현재) */
export function aroundRanges(date: string): {
  before: EventRange;
  after: EventRange;
} {
  return {
    before: {
      from: shiftDate(date, -EVENT_WINDOW_DAYS),
      to: shiftDate(date, -1),
    },
    after: {
      from: shiftDate(date, 1),
      to: shiftDate(date, EVENT_WINDOW_DAYS),
    },
  };
}

/**
 * 비교할 수 없는 이유(서버가 주는 reason과 같은 형식: BEFORE_·AFTER_ + 상태). 비교할 수 있으면 null.
 * 서버(AnalyticsEventService.window)와 같은 규칙이다: 오늘까지 끝나지 않은 구간은 NOT_COMPLETE,
 * 등록일 이전이면 NO_DATA, 일부만 걸치면 PARTIAL.
 */
export function aroundReason(
  date: string,
  registered: string | null,
  today: string,
): string | null {
  const { before, after } = aroundRanges(date);
  const state = (r: EventRange) =>
    r.to >= today
      ? "NOT_COMPLETE"
      : registered === null
        ? "NO_DATA"
        : r.to < registered
          ? "NO_DATA"
          : r.from < registered
            ? "PARTIAL"
            : "READY";
  const b = state(before);
  if (b !== "READY") return `BEFORE_${b}`;
  const a = state(after);
  return a !== "READY" ? `AFTER_${a}` : null;
}

const REASON_SUBJECT: Record<string, string> = {
  BEFORE: "이전 7일",
  AFTER: "이후 7일",
};
const REASON_TAIL: Record<string, string> = {
  NO_DATA: "서비스 등록 전이라 데이터가 없어요.",
  PARTIAL: "일부가 서비스 등록 전이라 비교할 수 없어요.",
  NOT_COMPLETE: "아직 끝나지 않았어요. 모두 지난 뒤에 비교할 수 있어요.",
};

/** 비교할 수 없는 이유 문구 */
export function reasonText(reason: string | null): string {
  if (!reason) return "";
  const i = reason.indexOf("_");
  const subject = REASON_SUBJECT[reason.slice(0, i)];
  const tail = REASON_TAIL[reason.slice(i + 1)];
  return subject && tail
    ? `${subject}: ${tail}`
    : "데이터가 부족해 비교할 수 없어요.";
}

export interface CompareRow {
  key: string;
  label: string;
  before: string;
  after: string;
  change: string;
}

const countText = (n: number | null) =>
  n === null ? NO_DATA_TEXT : fmtCount(n);

/** 개수 변화율. 기준이 0이거나 값이 없으면 "-" */
export function countChange(
  before: number | null,
  after: number | null,
): string {
  if (before === null || after === null || before === 0) return "-";
  const p = Math.round(((after - before) / before) * 1000) / 10;
  return `${p > 0 ? "+" : ""}${p}%`;
}

/** 비율 변화는 퍼센트포인트 차이 */
export function rateChange(before: Rate | null, after: Rate | null): string {
  if (before?.rate == null || after?.rate == null) return "-";
  const p = Math.round((after.rate - before.rate) * 1000) / 10;
  return `${p > 0 ? "+" : ""}${p}%p`;
}

/** 이전·이후 구간의 지표 일곱 가지를 표 한 줄씩으로 만든다 */
export function compareRows(
  before: Snapshot | null,
  after: Snapshot | null,
): CompareRow[] {
  return [
    ...COUNT_METRICS.map(([key, label]) => {
      const b = countOf(before, key);
      const a = countOf(after, key);
      return {
        key,
        label,
        before: countText(b),
        after: countText(a),
        change: countChange(b, a),
      };
    }),
    ...RATE_METRICS.map(([key, label]) => {
      const b = rateOf(before, key);
      const a = rateOf(after, key);
      return {
        key,
        label,
        before: rateText(b),
        after: rateText(a),
        change: rateChange(b, a),
      };
    }),
  ];
}
