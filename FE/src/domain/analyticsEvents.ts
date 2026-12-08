// 사용자 지정 분석 이벤트(5차 A-6). 비교 값 계산·구간 판단은 서버가 하고, 화면은 같은 값을 문구로 보여 준다.

export const EVENT_LIMIT = 100;
export const EVENT_TITLE_MAX = 60;
export const EVENT_DESC_MAX = 500;
export const EVENT_WINDOW_DAYS = 7;
const DATE_FLOOR = "2000-01-01";

/** 사용자 지정(CUSTOM)은 고칠 수 있고, 버전 업데이트 자동 기록(AUTO)은 고칠 수 없다. key는 비교·리포트에서 이벤트를 가리키는 값이다. */
export interface AnalyticsEvent {
  key: string;
  kind: "CUSTOM" | "AUTO";
  id: number;
  title: string;
  date: string;
  description: string | null;
  editable: boolean;
  version: string | null;
}

export interface AnalyticsEventList {
  serviceId: number;
  serviceName: string;
  registeredDate: string;
  customCount: number;
  limit: number;
  items: AnalyticsEvent[];
}

/** READY 실제 데이터가 있는 완료 구간, NO_DATA 서비스 등록 이전, PARTIAL 일부가 등록 이전, NOT_COMPLETE 아직 끝나지 않음 */
export type WindowState = "READY" | "NO_DATA" | "PARTIAL" | "NOT_COMPLETE";

export interface EventWindow {
  from: string;
  to: string;
  state: WindowState;
}

/** AROUND: 이벤트 전 7일(기준)·후 7일(현재). PAIR: 이벤트 A 이후(기준)·이벤트 B 이후(현재) */
export interface EventContext {
  mode: "AROUND" | "PAIR";
  event: AnalyticsEvent;
  other: AnalyticsEvent | null;
  windowDays: number;
  base: EventWindow;
  current: EventWindow;
  comparable: boolean;
  reason: string | null;
}

export interface EventInput {
  title: string;
  date: string;
  description: string;
}

export function eventFormError(v: EventInput, today: string): string | null {
  const title = v.title.trim();
  if (!title) return "제목을 입력해 주세요.";
  if ([...title].length > EVENT_TITLE_MAX)
    return `제목은 ${EVENT_TITLE_MAX}자까지 입력할 수 있어요.`;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(v.date)) return "날짜를 선택해 주세요.";
  if (v.date < DATE_FLOOR)
    return "2000년 1월 1일 이후 날짜만 선택할 수 있어요.";
  if (v.date > today) return "오늘(KST) 이후 날짜는 선택할 수 없어요.";
  if ([...v.description.trim()].length > EVENT_DESC_MAX)
    return `설명은 ${EVENT_DESC_MAX}자까지 입력할 수 있어요.`;
  return null;
}

/** 서비스 등록일보다 이른 이벤트 날짜는 허용하지만 그 시기에는 실제 성과 데이터가 없다. */
export const beforeRegistration = (date: string, registeredDate: string) =>
  date < registeredDate;

/** 같은 날짜의 이벤트를 하나의 표시로 묶는다(그래프 마커용). 날짜 오름차순. */
export interface EventMark {
  date: string;
  items: AnalyticsEvent[];
  hasCustom: boolean;
}

export function groupByDate(
  items: readonly AnalyticsEvent[],
  from?: string,
  to?: string,
): EventMark[] {
  const by = new Map<string, AnalyticsEvent[]>();
  for (const e of items) {
    if ((from && e.date < from) || (to && e.date > to)) continue;
    by.set(e.date, [...(by.get(e.date) ?? []), e]);
  }
  return [...by.entries()]
    .sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0))
    .map(([date, list]) => ({
      date,
      items: list,
      hasCustom: list.some((e) => e.kind === "CUSTOM"),
    }));
}

/** 마커 이름: 첫 이벤트 제목을 줄이고 같은 날 나머지는 개수로 표시한다. */
export function markLabel(m: EventMark, max = 8): string {
  const first = [...m.items[0].title];
  const t =
    first.length > max ? `${first.slice(0, max).join("")}…` : m.items[0].title;
  return m.items.length > 1 ? `${t} 외 ${m.items.length - 1}` : t;
}

export const WINDOW_STATE_TEXT: Record<WindowState, string> = {
  READY: "실제 데이터 있음",
  NO_DATA: "서비스 등록 이전이라 실제 데이터 없음",
  PARTIAL: "일부가 서비스 등록 이전이라 데이터 부족",
  NOT_COMPLETE: "아직 끝나지 않은 기간(미래 포함)",
};

const REASON_SUBJECT: Record<string, string> = {
  BEFORE: "이벤트 이전 7일",
  AFTER: "이벤트 이후 7일",
  FIRST: "첫 번째 이벤트 이후 7일",
  SECOND: "두 번째 이벤트 이후 7일",
};

const REASON_TAIL: Record<string, string> = {
  NO_DATA:
    "이 서비스가 등록되기 전이라 실제 데이터가 없어요. 없는 데이터를 0건으로 보여 주지 않고 비교하지 않아요.",
  PARTIAL:
    "일부가 서비스 등록 이전이라 같은 길이로 비교할 수 없어요. 데이터가 부족한 구간은 0건으로 채우지 않아요.",
  NOT_COMPLETE:
    "아직 끝나지 않았어요. 오늘 이후는 집계하지 않으므로 기간이 모두 지난 뒤에 비교할 수 있어요.",
};

/** 비교할 수 없는 이유 문구(서버가 준 reason: 구간 접두어_상태). */
export function compareReasonText(reason: string | null): string {
  if (!reason) return "";
  const i = reason.indexOf("_");
  const subject = REASON_SUBJECT[reason.slice(0, i)];
  const tail = REASON_TAIL[reason.slice(i + 1)];
  return subject && tail
    ? `${subject} 구간: ${tail}`
    : "비교 기간의 실제 데이터가 부족해 비교할 수 없어요.";
}

export function eventWindowLabels(ctx: EventContext): {
  base: string;
  current: string;
} {
  return ctx.mode === "PAIR"
    ? {
        base: `이벤트 A 이후 ${ctx.windowDays}일`,
        current: `이벤트 B 이후 ${ctx.windowDays}일`,
      }
    : {
        base: `이벤트 이전 ${ctx.windowDays}일`,
        current: `이벤트 이후 ${ctx.windowDays}일`,
      };
}

export const eventKindLabel = (e: Pick<AnalyticsEvent, "kind">) =>
  e.kind === "AUTO" ? "자동 기록" : "직접 기록";

export const EVENT_NOTICES = [
  "이벤트는 내가 직접 기록한 날짜(KST)이며, 외부 서비스의 실제 변경·배포 시각을 보증하지 않아요. 이벤트를 만들고 고치고 지워도 성과 집계 값은 바뀌지 않아요.",
  "이벤트 전후 비교는 당일을 뺀 이전 7일과 이후 7일, 두 이벤트 비교는 각 이벤트 다음 날부터 7일씩 같은 길이로 비교해요.",
  "서비스 등록 이전이거나 아직 끝나지 않은 기간은 실제 데이터가 없으므로 0건으로 채우지 않고 비교하지 않아요.",
  "전후의 차이는 관찰된 값이에요. 이벤트 때문에 생긴 변화라고 단정할 수 없어요.",
];
