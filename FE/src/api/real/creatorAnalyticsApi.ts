import type {
  Dashboard,
  Targets,
  VersionCompare,
} from "@/domain/creatorAnalytics";
import { ApiError } from "../errors";
import { API_BASE } from "../auth/config";
import { getJson, withTimeout } from "../auth/http";

export interface DashboardQuery {
  scope: "services" | "collection" | "profile";
  /** 비우면 개인 소유 서비스 전체 */
  serviceIds?: number[];
  collectionId?: number;
  from: string;
  to: string;
}

export function dashboardQuery(q: DashboardQuery): string {
  const p = new URLSearchParams({ scope: q.scope, from: q.from, to: q.to });
  if (q.scope === "collection" && q.collectionId != null)
    p.set("collectionId", String(q.collectionId));
  if (q.scope === "services" && q.serviceIds?.length)
    p.set("serviceIds", q.serviceIds.join(","));
  return p.toString();
}

export const creatorAnalyticsApi = {
  targets: (cancel?: AbortSignal) =>
    getJson<Targets>("/api/creator-analytics/targets", cancel),
  dashboard: (q: DashboardQuery, cancel?: AbortSignal) =>
    getJson<Dashboard>(
      `/api/creator-analytics/dashboard?${dashboardQuery(q)}`,
      cancel,
    ),
  versions: (serviceId: number, window: number, cancel?: AbortSignal) =>
    getJson<VersionCompare[]>(
      `/api/creator-analytics/services/${serviceId}/versions?window=${window}`,
      cancel,
    ),
};

/**
 * PDF·CSV를 만들어 내려받는다. 서버가 요청마다 권한을 다시 확인하고 같은 조건으로 집계한다(보관함 없음).
 * 파일은 메모리에서만 다루고, 오류(한도 초과 등)는 서버 문구를 그대로 보여 줄 수 있게 ApiError 로 던진다.
 */
export async function downloadReport(
  format: "pdf" | "csv",
  q: DashboardQuery,
): Promise<void> {
  const guard = withTimeout(undefined, 60_000);
  let res: Response;
  try {
    res = await fetch(
      `${API_BASE}/api/creator-analytics/report?format=${format}&${dashboardQuery(q)}`,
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
        message = "리포트 요청이 너무 많아요. 잠시 뒤에 다시 시도해 주세요.";
      else if (res.status === 400)
        message =
          "이 조건으로는 리포트를 만들 수 없어요. 기간을 줄이거나 서비스 수를 줄여 주세요.";
      throw new ApiError(kind, kind === "rule" ? message : undefined);
    }
    const blob = await res.blob();
    const name =
      /filename="?([^";]+)"?/.exec(
        res.headers.get("Content-Disposition") ?? "",
      )?.[1] ?? `webter-analytics.${format}`;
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
