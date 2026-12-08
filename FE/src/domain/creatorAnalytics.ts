/**
 * 개인 성과 분석 대시보드(P1-4)의 응답 형식과 표시 규칙. 화면 코드가 아닌 순수 함수만 둔다.
 * 값이 null이면 "값 없음"이고 0은 실제 0건이다. 미수집·집계 중·계산 불가를 0으로 바꿔 보이지 않는다.
 */

import type { EventContext } from "./analyticsEvents";

export type Status =
  "READY" | "AGGREGATING" | "NOT_COLLECTED" | "PARTIAL" | "UNAVAILABLE";

export interface Figure {
  status: Status;
  value: number | null;
  reason: string | null;
}
export interface Rate {
  status: Status;
  numerator: number | null;
  denominator: number | null;
  rate: number | null;
}
export interface Coverage {
  status: Status;
  days: number;
  readyDays: number;
  aggregatingDays: number;
  notCollectedDays: number;
}
export interface Metrics {
  coverage: Coverage;
  official: { views: number; launches: number };
  detail: {
    detailVisitors: Figure;
    uvMethod: string;
    detailVisitSessions: Figure;
    launchSessions: Figure;
    observedLaunches: Figure;
    firstValidLaunchPairsByPath: Record<string, Figure>;
    cardDirectConversion: Rate;
    viaDetailConversion: Rate;
    launchObservedShare: Rate;
  };
}
export interface ReactionCount {
  added: number;
  cancelled: number;
}
export interface Snapshot {
  metrics: Metrics;
  reactions: {
    recommend: ReactionCount;
    notRecommend: ReactionCount;
    save: ReactionCount;
    review: ReactionCount;
  };
  impressions: { impressionEvents: Figure; detailTransition: Rate };
  visitors: { total: Figure; newVisitors: Figure; returningVisitors: Figure };
  sources: {
    status: Status;
    rows: {
      source: string;
      category: string;
      events: number;
      visitors: number;
    }[];
    groups: { category: string; events: number; visitors: number }[];
  };
}
export interface DayRow {
  day: string;
  detailStatus: Status;
  views: number;
  launches: number;
  recommend: number;
  notRecommend: number;
  save: number;
  review: number;
  detailVisits: number | null;
  detailVisitors: number | null;
}
export interface Bucket {
  key: number;
  views: number;
  launches: number;
}
export interface Marker {
  serviceId: number;
  serviceName: string;
  versionId: number;
  version: string;
  title: string;
  at: string;
  date: string;
}
export interface TargetService {
  id: number;
  name: string;
  visibility: string;
}
export interface TargetCollection {
  id: number;
  title: string;
  visibility: string;
  serviceCount: number;
  othersServiceCount: number;
}
export interface Targets {
  services: TargetService[];
  collections: TargetCollection[];
  hasTeamAssets: boolean;
}
export interface CollectionPart {
  collectionId: number;
  title: string;
  visibility: string;
  likesTotal: number;
  newLikes: number;
  previousNewLikes: number;
  serviceClicks: number;
  previousServiceClicks: number;
  clickStatus: Status;
  viewsStatus: Status;
  detailViews: number | null;
  detailVisitors: number | null;
  detailVisitorsReason: string | null;
  savesStatus: string;
  items: {
    serviceId: number;
    name: string;
    mine: boolean;
    viaClicks: number;
    previousViaClicks: number;
  }[];
  dailyClicks: { day: string; clicks: number }[];
  coverage: Coverage;
}
export interface Period {
  from: string;
  to: string;
  days: number;
}
/** 개인 프로필 방문 분석. 값이 null이면 미수집·계산 불가이고 0은 실제 0건이다. */
export interface ProfileSnapshot {
  coverage: Coverage;
  views: Figure;
  visitors: Figure;
  sources: {
    status: Status;
    rows: {
      source: string;
      category: string;
      events: number;
      visitors: number;
    }[];
    groups: { category: string; events: number; visitors: number }[];
  };
}
export interface ProfileDay {
  day: string;
  status: Status;
  views: number | null;
  visitors: number | null;
}
export interface ProfilePart {
  current: ProfileSnapshot;
  previous: ProfileSnapshot;
  daily: ProfileDay[];
}
export interface Dashboard {
  scope: "SERVICES" | "COLLECTION" | "PROFILE";
  period: Period;
  previousPeriod: Period;
  targets: TargetService[];
  current: Snapshot | null;
  previous: Snapshot | null;
  series: {
    daily: DayRow[];
    distribution: {
      weekday: Bucket[];
      hourly: Bucket[];
      hourlyPartial: boolean;
    };
  } | null;
  perService: {
    serviceId: number;
    name: string;
    views: number;
    launches: number;
    reactionsAdded: number;
    detailVisits: number | null;
  }[];
  versionMarkers: Marker[];
  collection: CollectionPart | null;
  profile: ProfilePart | null;
  generatedAt: string;
  lastAggregatedAt: string | null;
}
export interface Delta {
  before: number;
  after: number;
  diff: number;
  pct: number | null;
}
export interface VersionCompare {
  versionId: number;
  version: string;
  title: string;
  changedAt: string;
  changeDate: string;
  windowDays: number;
  comparable: boolean;
  reason: string | null;
  before: { from: string; to: string } | null;
  after: { from: string; to: string } | null;
  changes: Record<string, Delta>;
  otherVersionsInWindows: number;
}

export const PRESETS = [7, 30, 90] as const;
export const DEFAULT_DAYS = 30;
export const MAX_RANGE_DAYS = 366;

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

const DATE = /^\d{4}-\d{2}-\d{2}$/;
const isDate = (s: string) =>
  DATE.test(s) && shiftDate(s, 0) === s && !Number.isNaN(Date.parse(s));

/** 사용자 지정 기간 검증. 오류 문구가 없으면 사용할 수 있다. */
export function rangeError(
  from: string,
  to: string,
  now?: number,
): string | null {
  if (!isDate(from) || !isDate(to))
    return "시작일과 종료일을 모두 입력해 주세요.";
  if (to < from) return "종료일이 시작일보다 앞설 수 없어요.";
  if (to > kstToday(now)) return "종료일은 오늘(KST)까지만 선택할 수 있어요.";
  const days = (Date.parse(to) - Date.parse(from)) / DAY_MS + 1;
  if (days > MAX_RANGE_DAYS)
    return `기간은 최대 ${MAX_RANGE_DAYS}일까지 선택할 수 있어요.`;
  return null;
}

/** 직전 동일 길이 기간 */
export function previousRange(from: string, to: string) {
  const days = (Date.parse(to) - Date.parse(from)) / DAY_MS + 1;
  const pTo = shiftDate(from, -1);
  return { from: shiftDate(pTo, -(days - 1)), to: pTo };
}

export const STATUS_LABEL: Record<Status, string> = {
  READY: "집계 완료",
  AGGREGATING: "집계 중",
  NOT_COLLECTED: "미수집",
  PARTIAL: "일부 기간만 수집",
  UNAVAILABLE: "계산 불가",
};

export const fmtCount = (n: number) => n.toLocaleString("ko-KR");

/** 캠페인 성과 표시용. 컬렉션 캠페인의 이용하기·반응·전환율(NOT_APPLICABLE)은 미수집·0과 구분해 "해당 없음"으로 보인다. */
export function campaignFigureText(
  f: { status: string; value: number | null } | null | undefined,
): string {
  if (!f) return "미수집";
  if (f.status === "NOT_APPLICABLE") return "해당 없음";
  if (f.value === null) return STATUS_LABEL[f.status as Status] ?? "미수집";
  return fmtCount(f.value);
}

export function campaignRateText(
  r:
    | {
        status: string;
        numerator: number | null;
        denominator: number | null;
        rate: number | null;
      }
    | null
    | undefined,
): string {
  if (!r) return "미수집";
  if (r.status === "NOT_APPLICABLE") return "해당 없음";
  if (r.numerator === null || r.denominator === null)
    return STATUS_LABEL[r.status as Status] ?? "미수집";
  if (r.rate === null) return "해당 없음";
  return `${(Math.round(r.rate * 1000) / 10).toFixed(1)}%`;
}

/** 값이 없으면 숫자 대신 상태 문구. 0은 "0"으로 보인다. */
export function figureText(f: Figure | null | undefined): string {
  if (!f) return "미수집";
  if (f.value === null) return STATUS_LABEL[f.status] ?? "미수집";
  return fmtCount(f.value);
}

export function rateText(r: Rate | null | undefined): string {
  if (!r) return "미수집";
  if (r.numerator === null || r.denominator === null)
    return STATUS_LABEL[r.status] ?? "미수집";
  if (r.rate === null) return "해당 없음";
  return `${(Math.round(r.rate * 1000) / 10).toFixed(1)}%`;
}

export function rateBasis(
  r:
    { numerator: number | null; denominator: number | null } | null | undefined,
): string {
  return r && r.numerator !== null && r.denominator !== null
    ? `${fmtCount(r.numerator)} / ${fmtCount(r.denominator)}`
    : "";
}

/** 직전 기간 대비 변화. 어느 한쪽이 숫자가 아니거나 기준값이 0이면 변화율을 계산하지 않는다. */
export function changeText(
  cur: number | null | undefined,
  prev: number | null | undefined,
): string {
  if (cur == null || prev == null || prev === 0) return "-";
  const pct = Math.round(((cur - prev) / prev) * 1000) / 10;
  return `${pct > 0 ? "+" : ""}${pct}%`;
}

/** 상태 문구가 필요한 상세 지표인지(집계 완료가 아닌 경우) */
export const statusNote = (s: Status): string | null =>
  s === "READY" ? null : STATUS_LABEL[s];

export const PATH_LABEL: Record<string, string> = {
  CARD_DIRECT: "카드에서 바로 이용",
  VIA_DETAIL: "상세 확인 후 이용",
  OTHER: "기타",
  UNKNOWN: "미확인",
};

export const SOURCE_LABEL: Record<string, string> = {
  direct: "직접 접속",
  home: "홈",
  trending: "급상승",
  popular: "인기",
  latest: "최신",
  category: "카테고리",
  search: "검색",
  collection: "컬렉션",
  profile: "프로필",
  team: "팀",
  similar: "비슷한 서비스",
  saved: "저장한 서비스",
  google: "구글",
  naver: "네이버",
  bing: "빙",
  daum: "다음",
  duckduckgo: "덕덕고",
  chatgpt: "ChatGPT",
  perplexity: "Perplexity",
  gemini: "Gemini",
  claude: "Claude",
  copilot: "Copilot",
  instagram: "인스타그램",
  youtube: "유튜브",
  x: "X",
  messenger: "메신저",
  external: "기타 외부(출처 미확인)",
};

export const SOURCE_CATEGORY_LABEL: Record<string, string> = {
  INTERNAL: "WEBTER 내부 화면",
  GENERAL_SEARCH: "일반 검색",
  AI_SEARCH: "AI 검색",
  SNS: "SNS·메신저",
  DIRECT: "직접 방문",
  UNVERIFIED: "출처 미확인",
};

/** 이용 경로 비중(최초 유효 이용 쌍). 분모는 네 경로 합이며 전환율 분모와 다르다. 값이 없으면 null. */
export function pathShares(
  paths: Record<string, Figure> | undefined,
): { key: string; count: number; share: number }[] | null {
  if (!paths) return null;
  const keys = ["CARD_DIRECT", "VIA_DETAIL", "OTHER", "UNKNOWN"];
  const vals = keys.map((k) => paths[k]);
  if (vals.some((v) => !v || v.value === null)) return null;
  const total = vals.reduce((s, v) => s + (v!.value ?? 0), 0);
  return keys.map((key, i) => {
    const count = vals[i]!.value ?? 0;
    return { key, count, share: total === 0 ? 0 : count / total };
  });
}

export interface MetricHelp {
  name: string;
  numerator: string;
  denominator: string;
  source: string;
}

/** 화면 도움말: 지표 정의(분자·분모·원천) */
export const METRIC_HELP: MetricHelp[] = [
  {
    name: "상세 조회(공식)",
    numerator: "집계에 포함된 상세 조회 수",
    denominator: "-",
    source:
      "서비스 조회 기록. 분석 동의와 무관한 전체 성과이며 본인·팀원 조회와 제한 건은 제외",
  },
  {
    name: "이용하기 클릭 수(공식)",
    numerator: "집계에 포함된 이용하기 버튼 클릭 수",
    denominator: "-",
    source:
      "서비스 이용 기록. 외부 서비스에 실제로 접속하거나 가입에 성공했다는 뜻이 아닙니다",
  },
  {
    name: "순방문자 · 신규 · 재방문",
    numerator:
      "순방문자: 상세 방문 행위자 수(중복 제거). 신규: 기간 시작 전 방문 기록이 없는 순방문자. 재방문: 있는 순방문자",
    denominator: "-",
    source:
      "분석 동의한 방문자의 상세 방문. 선택한 서비스 전체에서 중복을 제거하며 날짜별 값을 더하지 않습니다. 보관 범위를 넘는 기간은 계산하지 않습니다",
  },
  {
    name: "카드 노출 · 상세 이동률",
    numerator: "노출이 있은 뒤 같은 세션에서 상세를 방문한 (세션, 서비스) 쌍",
    denominator: "카드 노출이 있던 (세션, 서비스) 쌍",
    source: "분석 동의한 방문자. 카드가 면적 50% 이상 1초 이상 보이면 노출",
  },
  {
    name: "상세 방문 후 이용하기 전환율",
    numerator: "상세 방문 뒤 최초 유효 이용하기를 클릭한 (세션, 서비스) 쌍",
    denominator: "상세 방문이 있는 (세션, 서비스) 쌍",
    source:
      "분석 동의한 방문자. 같은 세션·서비스의 첫 유효 클릭만 센 값으로 공식 클릭 수와 다릅니다",
  },
  {
    name: "카드 직접 이용 전환율",
    numerator: "상세 방문 없이 카드에서 최초 유효 이용한 (세션, 서비스) 쌍",
    denominator: "카드 노출이 있던 (세션, 서비스) 쌍",
    source: "분석 동의한 방문자",
  },
  {
    name: "이용 경로 비중",
    numerator: "경로별 최초 유효 이용 쌍 수(카드 직접·상세 경유·기타·미확인)",
    denominator: "네 경로 합계",
    source:
      "분석 동의한 방문자. 상세를 본 뒤 목록으로 돌아와 카드에서 눌러도 상세 경유로 봅니다. 기타·미확인은 두 유형에 넣지 않습니다",
  },
  {
    name: "분석 포괄 비율",
    numerator: "분석 세션이 연결된 공식 이용하기 클릭 수",
    denominator: "공식 이용하기 클릭 수",
    source: "동의 기반 수치가 전체 중 얼마나 포괄하는지 보는 값",
  },
  {
    name: "좋아요 · 아쉬워요 · 저장 · 리뷰",
    numerator: "기간 안 신규 횟수(취소는 따로 표시)",
    denominator: "-",
    source:
      "반응 이력. 현재 유효한 반응 수가 아니라 기간 안 신규·취소 횟수입니다",
  },
  {
    name: "유입 경로",
    numerator: "경로별 상세 방문 수와 경로 안 순방문자 수",
    denominator: "-",
    source:
      "분석 동의한 방문자. 경로별 순방문자는 경로 간에 더할 수 없고 컬렉션 경유는 경로로만 보이며 합계에 다시 더하지 않습니다",
  },
  {
    name: "일별 · 요일별 · 시간대별",
    numerator: "공식 조회와 이용하기 클릭 수(한국 시간 기준)",
    denominator: "-",
    source:
      "서비스 조회·이용 기록. 일별 상세 방문은 집계 상태에 따라 값이 없을 수 있습니다",
  },
];

export const BASIC_NOTICES = [
  "이용하기 클릭은 외부 서비스에 실제로 접속하거나 가입에 성공했다는 뜻이 아닙니다.",
  "미수집·집계 중은 0건이 아닙니다. 수집 기록이 없는 기간은 미수집, 오늘이나 아직 집계되지 않은 날은 집계 중으로 표시합니다.",
  "공식 지표는 분석 동의와 무관한 전체 성과이고, 동의 기반 지표는 분석에 동의한 방문자만의 값입니다.",
  "비교 기간은 선택한 기간과 같은 길이의 바로 앞 기간입니다. 모든 날짜는 한국 시간(KST) 기준입니다.",
];

export const PROFILE_NOTICES = [
  "프로필 조회와 순방문자는 분석 수집에 동의한 방문자만의 값이며, 본인과 소속 팀원의 방문은 제외합니다.",
  "미수집·집계 중은 0건이 아닙니다. 수집 기록이 없는 기간은 미수집, 오늘이나 아직 집계되지 않은 날은 집계 중으로 표시합니다.",
  "순방문자는 선택한 기간 전체에서 중복을 제거한 값이며 날짜별 값을 더하지 않습니다. 보관 범위(13개월)를 넘는 기간은 계산하지 않습니다.",
  "비교 기간은 선택한 기간과 같은 길이의 바로 앞 기간입니다. 모든 날짜는 한국 시간(KST) 기준입니다.",
  "개인 프로필 분석만 제공합니다. 팀 프로필 분석은 제공하지 않습니다.",
];

/** 일별 값 표시. 값이 없으면 숫자 대신 그날의 상태 문구(미수집·집계 중). 0은 "0". */
export function dayValueText(value: number | null, status: Status): string {
  return value === null ? (STATUS_LABEL[status] ?? "미수집") : fmtCount(value);
}

export const VERSION_WINDOWS = [7, 14, 30] as const;

export const VERSION_REASON: Record<string, string> = {
  AFTER_PERIOD_NOT_COMPLETE:
    "변경 이후 기간이 아직 다 지나지 않아 같은 길이로 비교할 수 없어요.",
  BEFORE_SERVICE_CREATED:
    "변경 이전 기간에 서비스 등록 전 날짜가 포함돼 같은 길이로 비교할 수 없어요.",
};

export const VERSION_METRIC_LABEL: Record<string, string> = {
  views: "상세 조회",
  launches: "이용하기 클릭",
  recommend: "신규 좋아요",
  notRecommend: "신규 아쉬워요",
  save: "신규 저장",
  review: "신규 리뷰",
};

// ---------------------------------------------------------------------------------------------------------------
// 기간 비교·월별 추이·규칙 기반 인사이트·출시 성과(P1-7). 값 계산은 서버가 하고 화면은 같은 값을 보여 준다.
// ---------------------------------------------------------------------------------------------------------------

/** 값의 종류: VALUE는 실제 값(0 포함), 나머지는 값이 없는 이유다. 0과 섞어 보이지 않는다. */
export type ValueKind =
  | "VALUE"
  | "NOT_COLLECTED"
  | "OUT_OF_RETENTION"
  | "UNAVAILABLE"
  | "ZERO_DENOMINATOR"
  | "AGGREGATING"
  | "PARTIAL"
  | "NOT_APPLICABLE";

export type ChangeKind =
  "COMPUTED" | "BASE_ZERO" | "BOTH_ZERO" | "POINTS" | "NOT_COMPARABLE";

export const KIND_LABEL: Record<string, string> = {
  VALUE: "값",
  NOT_COLLECTED: "미수집",
  OUT_OF_RETENTION: "보관 범위 밖",
  UNAVAILABLE: "계산 불가",
  ZERO_DENOMINATOR: "분모 0",
  AGGREGATING: "집계 중",
  PARTIAL: "일부 기간만 수집",
  NOT_APPLICABLE: "해당 없음",
};

/** cur는 기간 B(현재), prev는 기간 A(기준). 값이 숫자가 아니면 상태 문구다. */
export interface CompareRow {
  name: string;
  cur: number | string | null;
  prev: number | string | null;
  changePct: number | null;
  status: string;
  basis: string;
  definition: string;
  curKind: ValueKind;
  prevKind: ValueKind;
  curAvg: number | null;
  prevAvg: number | null;
  changeKind: ChangeKind;
  changePoints: number | null;
}

export interface ComparePeriodInfo {
  requestedFrom: string;
  requestedTo: string;
  from: string;
  to: string;
  days: number;
  requestedDays: number;
  inProgress: boolean;
  trimmedForEqualDays: boolean;
}

export interface MonthPoint {
  month: string;
  from: string;
  to: string;
  days: number;
  inProgress: boolean;
  coverage: Coverage;
  values: Record<string, Figure>;
}

export interface InsightItem {
  rule: string;
  title: string;
  observation: string;
  suggestion: string | null;
  basis: string;
}

export interface InsightLimited {
  rule: string;
  title: string;
  reason: string;
  have: number | null;
  need: number | null;
}

export interface Insights {
  items: InsightItem[];
  limited: InsightLimited[];
  thresholds: {
    minSample: number;
    changeThreshold: number;
    minViewsForSave: number;
    minSearchVisits: number;
    searchChangeThreshold: number;
  };
}

export interface Comparison {
  dashboard: Dashboard;
  compare: {
    mode: "PREVIOUS" | "CUSTOM";
    equalDays: boolean;
    overlapping: boolean;
    base: ComparePeriodInfo;
    current: ComparePeriodInfo;
    monthly: MonthPoint[];
    insights: Insights;
    /** 분석 이벤트 기준 비교일 때만 있다 */
    event?: EventContext | null;
  };
  rows: CompareRow[];
}

export const LIMITED_REASON: Record<string, string> = {
  INSUFFICIENT_SAMPLE: "표본 부족",
  NOT_COLLECTED: "미수집",
  OUT_OF_RETENTION: "보관 범위 밖",
  RETENTION_PARTIAL: "원본 보관 범위 일부만 남음",
  BEFORE_SERVICE_CREATED: "서비스 등록 전 기간 포함",
  AFTER_PERIOD_NOT_COMPLETE: "비교 기간이 아직 끝나지 않음",
  UNAVAILABLE: "계산 불가",
  NOT_COMPARABLE: "비교 불가",
};

export const CATEGORY_ORDER = [
  "GENERAL_SEARCH",
  "AI_SEARCH",
  "SNS",
  "INTERNAL",
  "DIRECT",
  "UNVERIFIED",
] as const;

/** yyyy-mm 월의 첫날·마지막 날(진행 중인 달의 종료일은 서버가 오늘로 줄여 집계한다) */
export function monthRange(month: string): { from: string; to: string } | null {
  if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(month)) return null;
  const first = `${month}-01`;
  const next = new Date(Date.parse(`${first}T00:00:00Z`));
  next.setUTCMonth(next.getUTCMonth() + 1);
  return { from: first, to: shiftDate(next.toISOString().slice(0, 10), -1) };
}

export const kstMonth = (now?: number) => kstToday(now).slice(0, 7);

export function previousMonth(month: string): string {
  const [y, m] = month.split("-").map(Number);
  const d = new Date(Date.UTC(y, m - 2, 1));
  return d.toISOString().slice(0, 7);
}

/** 두 달 선택 검증: 오늘이 속한 달까지만 고를 수 있다. */
export function monthError(month: string, now?: number): string | null {
  if (!monthRange(month)) return "월을 선택해 주세요.";
  if (month > kstMonth(now)) return "이번 달까지만 선택할 수 있어요.";
  return null;
}

/** 두 기간 직접 지정 검증. 종료일은 오늘 이후여도 서버가 오늘까지만 집계하지만 시작일은 오늘 이후일 수 없다. */
export function compareRangeError(
  from: string,
  to: string,
  now?: number,
): string | null {
  if (!isDate(from) || !isDate(to))
    return "시작일과 종료일을 모두 입력해 주세요.";
  if (to < from) return "종료일이 시작일보다 앞설 수 없어요.";
  if (from > kstToday(now)) return "시작일은 오늘(KST) 이후일 수 없어요.";
  const days = (Date.parse(to) - Date.parse(from)) / DAY_MS + 1;
  if (days > MAX_RANGE_DAYS)
    return `기간은 최대 ${MAX_RANGE_DAYS}일까지 선택할 수 있어요.`;
  return null;
}

/** 지표 칸 문구. 숫자는 그대로, 비율은 %, 값이 없으면 서버가 준 상태 문구(미수집·보관 범위 밖 등)다. */
export function compareCellText(
  value: number | string | null,
  kind: ValueKind,
  isRate: boolean,
): string {
  if (kind !== "VALUE")
    return typeof value === "string" && value
      ? value
      : (KIND_LABEL[kind] ?? "-");
  if (value === null || value === undefined) return "-";
  if (typeof value === "number")
    return isRate ? `${value.toFixed(1)}%` : fmtCount(value);
  return value;
}

/** 변화 칸 문구. 기준값 0이나 값이 없으면 변화율을 만들지 않고 이유를 보인다. */
export function compareChangeText(row: {
  changeKind: ChangeKind;
  changePct: number | null;
  changePoints: number | null;
}): string {
  switch (row.changeKind) {
    case "COMPUTED":
      return row.changePct === null
        ? "-"
        : `${row.changePct > 0 ? "+" : ""}${row.changePct}%`;
    case "POINTS":
      return row.changePoints === null
        ? "-"
        : `${row.changePoints > 0 ? "+" : ""}${row.changePoints}%p`;
    case "BASE_ZERO":
      return "기준 0 (변화율 없음)";
    case "BOTH_ZERO":
      return "변화 없음";
    default:
      return "비교 불가";
  }
}

export const isRateRow = (name: string) => name.includes("(%)");

export const avgText = (v: number | null) => (v === null ? "-" : String(v));

/** 기간 정보 한 줄: 실제 집계 범위와 요청 범위가 다르면 이유를 함께 보인다. */
export function periodSummary(p: ComparePeriodInfo): string {
  let t = `${p.from} ~ ${p.to} (${p.days}일)`;
  if (p.inProgress)
    t += ` · 진행 중이라 오늘까지만 집계(요청 ${p.requestedFrom} ~ ${p.requestedTo})`;
  if (p.trimmedForEqualDays)
    t += ` · 동일 일수 비교로 요청 ${p.requestedDays}일 중 앞 ${p.days}일만 사용`;
  return t;
}

export interface CompareQueryInput {
  baseFrom?: string;
  baseTo?: string;
  equalDays?: boolean;
  trendMonths?: number;
  /** 분석 이벤트 기준 리포트: 이벤트 키(c-{id}·v-{id}). otherEventKey까지 있으면 두 이벤트 이후 비교 */
  eventKey?: string;
  otherEventKey?: string;
}

/** 월별 추이 한 점의 값 문구(값이 없으면 상태 문구) */
export function trendValueText(f: Figure | undefined): string {
  if (!f) return "-";
  if (f.value !== null) return fmtCount(f.value);
  if (f.reason === "RETENTION_EXPIRED") return KIND_LABEL.OUT_OF_RETENTION;
  if (f.reason?.startsWith("RAW_EXPIRED")) return KIND_LABEL.OUT_OF_RETENTION;
  return STATUS_LABEL[f.status] ?? "-";
}

export interface LaunchBefore {
  state: "RECORDED" | "NOT_RECORDED";
  capturedAt: string | null;
  voters: number | null;
  yes: number | null;
  conditional: number | null;
  no: number | null;
  yesRate: number | null;
  conditionalRate: number | null;
  noRate: number | null;
  subscribers: number | null;
  opinions: number | null;
  notifiedRecipients: number;
}

export interface LaunchRow {
  postId: number;
  postTitle: string;
  serviceId: number | null;
  serviceName: string | null;
  sentAt: string;
  sentDate: string;
  state: "READY" | "NOT_STARTED" | "SERVICE_REMOVED" | "TEAM_SERVICE_HELD";
  before: LaunchBefore;
  afterPeriod: Period;
  afterComplete: boolean;
  after: Snapshot | null;
}

export interface LaunchPerformance {
  windowDays: number;
  launches: LaunchRow[];
}

export const LAUNCH_WINDOWS = [7, 14, 30] as const;

export const LAUNCH_STATE_TEXT: Record<string, string> = {
  NOT_STARTED: "출시 후 구간이 아직 시작되지 않았어요(발송 다음 날부터 집계).",
  SERVICE_REMOVED: "연결한 서비스가 삭제돼 출시 후 성과를 보여 줄 수 없어요.",
  TEAM_SERVICE_HELD: "팀 소유 서비스의 상세 분석은 제공하지 않아요(보류).",
};

export const pctText = (r: number | null) =>
  r === null ? "-" : `${(Math.round(r * 1000) / 10).toFixed(1)}%`;

export const COMPARE_NOTICES = [
  "두 기간은 각각 집계해 비교합니다. 순방문자는 각 기간의 실제 모집단에서 중복을 제거하고, 전환율은 각 기간의 분자·분모로 계산하며 일별 값을 더하거나 평균하지 않습니다.",
  "진행 중인 기간은 오늘(KST)까지만 집계하고 실제 집계 범위를 표시합니다. 일평균은 집계한 일수로 나눈 값(상세 지표는 수집한 날만)이고, 동일 일수 비교를 켜면 짧은 쪽 일수에 맞춰 앞에서부터 자릅니다.",
  "기준값이 0이거나 값이 없으면 변화율을 계산하지 않습니다. 실제 0건, 미수집, 보관 범위 밖(원본 13개월 경과), 계산 불가, 분모 0은 서로 다른 상태입니다.",
  "인사이트는 규칙으로 계산한 관측 사실과 점검 제안이며 원인을 단정하지 않습니다. 표본이 부족하면 제공하지 않습니다.",
];

export const LAUNCH_NOTICES = [
  "출시 전 값은 출시 알림을 보낸 시점에 보존한 집계이며, 이후 바뀐 현재 집계와 다릅니다. 보존 이전에 보낸 알림은 당시 값을 복원할 수 없어 '미기록'으로 표시합니다.",
  "알림 발송 시각은 WEBTER에 기록된 시각이며 외부 서비스의 실제 배포 시각이 아닙니다.",
  "출시 후 값은 발송 다음 날부터 WEBTER 안에서 측정한 기존 지표입니다. 투표한 개인과 실제 이용을 연결하거나 외부 서비스 이용 여부를 추적하지 않습니다.",
];
