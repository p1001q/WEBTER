import { getJson, postJson } from "../auth/http";

/** 오늘 이 회원의 기능별 사용 현황(한국 시간 매일 0시 초기화) */
export interface AiFeatureUsage {
  limit: number;
  used: number;
  remaining: number;
}

export interface AiUsage {
  autofill: AiFeatureUsage;
  launchCheck: AiFeatureUsage;
  /** 등록 자동 채우기를 지금 쓸 수 있는지(운영 설정·허용 계정·서버 키) */
  aiAvailable: boolean;
  launchCheckAvailable: boolean;
}

export type LaunchCheckDevice = "MOBILE" | "DESKTOP";
export type LaunchCheckCategory =
  "performance" | "accessibility" | "best-practices" | "seo";

export interface LaunchCheckResult {
  url: string;
  device: LaunchCheckDevice;
  /** Lighthouse 측정 시각(ISO) */
  fetchedAt: string;
  lighthouseVersion: string;
  formFactor: string;
  environment: string;
  scores: {
    performance: number | null;
    accessibility: number | null;
    bestPractices: number | null;
    seo: number | null;
  };
  metrics: { id: string; label: string; value: string; score: number | null }[];
  recommendations: {
    category: LaunchCheckCategory;
    id: string;
    title: string;
    value: string;
  }[];
  detailUrl: string;
  source: string;
  /** 24시간 임시 캐시 결과인지와 그 결과를 저장한 시각 */
  cached: boolean;
  cachedAt: string | null;
}

export const aiApi = {
  usage: () => getJson<AiUsage>("/api/ai/usage"),
  launchCheck: (input: {
    url: string;
    device: LaunchCheckDevice;
    force?: boolean;
    serviceId?: string;
  }) =>
    postJson<LaunchCheckResult>("/api/ai/launch-check", {
      url: input.url,
      device: input.device,
      force: input.force ?? false,
      serviceId: input.serviceId ? Number(input.serviceId) : undefined,
    }),
};
