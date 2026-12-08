import type { Dashboard, Targets } from "@/domain/creatorReport";
import { ApiError } from "../errors";
import { API_BASE } from "../auth/config";
import { deleteJson, getJson, postJson, withTimeout } from "../auth/http";
import type {
  AnalyticsEvent,
  AnalyticsEventList,
  EventInput,
} from "@/domain/reportEvents";

export interface DashboardQuery {
  /** 비우면 개인 소유 서비스 전체 */
  serviceIds?: number[];
  from: string;
  to: string;
  /** 두 기간 비교의 기준 기간(둘 다 있어야 한다) */
  baseFrom?: string;
  baseTo?: string;
}

/** 대시보드·비교·내려받기가 같은 대상·기간 조건을 쓰도록 만든 쿼리 */
export function dashboardQuery(q: DashboardQuery): string {
  const p = new URLSearchParams({ scope: "services", from: q.from, to: q.to });
  if (q.serviceIds?.length) p.set("serviceIds", q.serviceIds.join(","));
  return p.toString();
}

/** 두 기간 비교. 월별 추이는 쓰지 않으므로 1개월만 요청한다. */
export function compareQuery(q: DashboardQuery): string {
  const p = new URLSearchParams(dashboardQuery(q));
  if (q.baseFrom && q.baseTo) {
    p.set("baseFrom", q.baseFrom);
    p.set("baseTo", q.baseTo);
  }
  p.set("trendMonths", "1");
  return p.toString();
}

/** 이전·이후 비교 응답(개별 이벤트 비교와 두 기간 비교가 같은 형식) */
export interface Comparison {
  dashboard: Dashboard;
}

export interface EventCompareResult {
  context: {
    base: { from: string; to: string };
    current: { from: string; to: string };
    comparable: boolean;
    reason: string | null;
  };
  /** 비교할 수 없으면(데이터 부족·등록 이전·미완료) 없다 */
  comparison: Comparison | null;
}

const eventsPath = (serviceId: number) =>
  `/api/creator-analytics/services/${serviceId}/events`;

export const creatorAnalyticsApi = {
  events: (serviceId: number, cancel?: AbortSignal) =>
    getJson<AnalyticsEventList>(eventsPath(serviceId), cancel),
  createEvent: (serviceId: number, v: EventInput) =>
    postJson<AnalyticsEvent>(eventsPath(serviceId), {
      title: v.title.trim(),
      date: v.date,
      description: null,
    }),
  deleteEvent: (serviceId: number, id: number) =>
    deleteJson<null>(`${eventsPath(serviceId)}/${id}`),
  compareEvent: (serviceId: number, event: string, cancel?: AbortSignal) =>
    getJson<EventCompareResult>(
      `${eventsPath(serviceId)}/compare?event=${encodeURIComponent(event)}`,
      cancel,
    ),
  targets: (cancel?: AbortSignal) =>
    getJson<Targets>("/api/creator-analytics/targets", cancel),
  dashboard: (q: DashboardQuery, cancel?: AbortSignal) =>
    getJson<Dashboard>(
      `/api/creator-analytics/dashboard?${dashboardQuery(q)}`,
      cancel,
    ),
  compare: (q: DashboardQuery, cancel?: AbortSignal) =>
    getJson<Comparison>(
      `/api/creator-analytics/compare?${compareQuery(q)}`,
      cancel,
    ),
};

/**
 * PDF를 만들어 내려받는다. 서버가 요청마다 권한을 다시 확인하고 같은 조건으로 집계한다(보관함 없음).
 * 파일은 메모리에서만 다루고, 오류(한도 초과 등)는 서버 문구를 그대로 보여 줄 수 있게 ApiError 로 던진다.
 */
export async function downloadReport(q: DashboardQuery): Promise<void> {
  const guard = withTimeout(undefined, 60_000);
  let res: Response;
  try {
    res = await fetch(
      `${API_BASE}/api/creator-analytics/report?format=pdf&${dashboardQuery(q)}`,
      { credentials: "include", signal: guard.signal },
    );
  } catch {
    guard.release();
    throw new ApiError("network");
  }
  try {
    if (!res.ok) {
      const kind =
        res.status === 401
          ? "auth"
          : res.status === 403
            ? "forbidden"
            : res.status === 404
              ? "notFound"
              : res.status >= 500
                ? "server"
                : "rule";
      let message: string | undefined;
      if (res.status === 429)
        message =
          "분석 리포트 요청이 너무 많아요. 잠시 뒤에 다시 시도해 주세요.";
      else if (res.status === 400)
        message =
          "이 조건으로는 분석 리포트를 만들 수 없어요. 기간을 줄이거나 서비스 수를 줄여 주세요.";
      throw new ApiError(kind, kind === "rule" ? message : undefined);
    }
    const blob = await res.blob();
    const name =
      /filename="?([^";]+)"?/.exec(
        res.headers.get("Content-Disposition") ?? "",
      )?.[1] ?? `webter-report.pdf`;
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = name;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 10_000);
  } finally {
    guard.release();
  }
}
