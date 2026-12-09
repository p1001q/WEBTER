import { getJson, postJson } from "../auth/http";

export type QualityDevice = "MOBILE" | "DESKTOP";

/** 점수는 0~100, 측정하지 못한 범주는 null(0점이 아니다) */
export interface QualityScores {
  performance: number | null;
  accessibility: number | null;
  bestPractices: number | null;
  seo: number | null;
}

export interface QualityDetails {
  fetchedAt: string;
  lighthouseVersion: string;
  formFactor: string;
  environment: string;
  metrics: { id: string; label: string; value: string; score: number | null }[];
  recommendations: {
    category: string;
    id: string;
    title: string;
    value: string;
  }[];
  detailUrl: string;
}

export interface QualityReport {
  id: number;
  url: string;
  device: QualityDevice;
  status: "SUCCESS" | "FAILED";
  failureCode: string | null;
  scores: QualityScores | null;
  details: QualityDetails | null;
  measuredAt: string;
  cached: boolean;
}

export interface QualityOverview {
  available: boolean;
  url: string;
  latest: QualityReport | null;
  lastSuccess: QualityReport | null;
  nextAllowedAt: string | null;
  remainingToday: number;
}

/** 측정은 외부 진단이 끝날 때까지 최대 1분 넘게 걸릴 수 있다 */
const MEASURE_TIMEOUT_MS = 100_000;

export const qualityApi = {
  /** 서비스 등록 전 주소를 직접 측정한다(Launch Check) */
  check: (url: string, device: QualityDevice, force: boolean) =>
    postJson<QualityReport>(
      "/api/quality/check",
      { url, device, force },
      MEASURE_TIMEOUT_MS,
    ),
  overview: (serviceId: number, device: QualityDevice) =>
    getJson<QualityOverview>(
      `/api/services/${serviceId}/quality?device=${device}`,
    ),
  measure: (serviceId: number, device: QualityDevice, force: boolean) =>
    postJson<QualityReport>(
      `/api/services/${serviceId}/quality?device=${device}&force=${force}`,
      undefined,
      MEASURE_TIMEOUT_MS,
    ),
};
