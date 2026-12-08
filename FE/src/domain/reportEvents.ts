// 사용자 지정 분석 이벤트. 비교 값 계산·구간 판단은 서버가 하고, 화면은 같은 값을 문구로 보여 준다.

export const EVENT_LIMIT = 100;
export const EVENT_TITLE_MAX = 60;
const DATE_FLOOR = "2000-01-01";

/** 사용자 지정(CUSTOM)은 지울 수 있고, 버전 업데이트 자동 기록(AUTO)은 고칠 수 없다. key는 비교에서 이벤트를 가리키는 값이다. */
export interface AnalyticsEvent {
  key: string;
  kind: "CUSTOM" | "AUTO";
  id: number;
  title: string;
  date: string;
  editable: boolean;
}

export interface AnalyticsEventList {
  serviceId: number;
  registeredDate: string;
  customCount: number;
  items: AnalyticsEvent[];
}

export interface EventInput {
  title: string;
  date: string;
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
  return null;
}

export const eventKindLabel = (e: Pick<AnalyticsEvent, "kind">) =>
  e.kind === "AUTO" ? "자동 기록" : "직접 기록";
