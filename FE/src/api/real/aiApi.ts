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

export interface AutofillResult {
  name: string;
  tagline: string;
  description: string;
  /** 백엔드 카테고리 코드(허용값만) */
  categories: string[];
  tags: string[];
  images: { url: string }[];
  sources: { page: boolean; github: boolean; text: boolean; markdown: boolean };
  notices: string[];
  cached: boolean;
  cachedAt: string | null;
}

export interface AutofillInput {
  url: string;
  description?: string;
  markdown?: string;
  githubUrl?: string;
  force?: boolean;
  serviceId?: string;
}

/** 서버가 외부 서비스(PageSpeed·AI)를 기다리므로 기본 10초보다 길게 기다린다(서버 쪽 제한은 각각 80초·40초) */
const LAUNCH_CHECK_TIMEOUT_MS = 100_000;
const AUTOFILL_TIMEOUT_MS = 75_000;

export const aiApi = {
  usage: () => getJson<AiUsage>("/api/ai/usage"),
  launchCheck: (input: {
    url: string;
    device: LaunchCheckDevice;
    force?: boolean;
    serviceId?: string;
  }) =>
    postJson<LaunchCheckResult>(
      "/api/ai/launch-check",
      {
        url: input.url,
        device: input.device,
        force: input.force ?? false,
        serviceId: input.serviceId ? Number(input.serviceId) : undefined,
      },
      LAUNCH_CHECK_TIMEOUT_MS,
    ),
  autofill: (input: AutofillInput) =>
    postJson<AutofillResult>(
      "/api/ai/autofill",
      {
        url: input.url,
        description: input.description || null,
        markdown: input.markdown || null,
        githubUrl: input.githubUrl || null,
        force: input.force ?? false,
        serviceId: input.serviceId ? Number(input.serviceId) : undefined,
      },
      AUTOFILL_TIMEOUT_MS,
    ),
  /** OG 이미지 후보를 서버가 안전하게 가져와 data 주소로 돌려 준다 */
  importImage: (url: string, serviceId?: string) =>
    postJson<{ dataUrl: string; contentType: string }>(
      "/api/ai/autofill/image",
      { url, serviceId: serviceId ? Number(serviceId) : undefined },
    ),
};
