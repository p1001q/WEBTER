import { getJson, postJson } from "../auth/http";

/** 오늘 이 회원의 기능별 사용 현황(한국 시간 매일 0시 초기화) */
export interface AiFeatureUsage {
  limit: number;
  used: number;
  remaining: number;
}

export interface AiUsage {
  autofill: AiFeatureUsage;
  /** 등록 자동 채우기를 지금 쓸 수 있는지(운영 설정·허용 계정·서버 키) */
  aiAvailable: boolean;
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
  /** 배포 페이지의 소개 정보 준비도(페이지를 읽지 못했거나 예전 결과면 없다) */
  readiness?: { score: number; missing: string[] } | null;
}

export interface AutofillInput {
  url: string;
  description?: string;
  markdown?: string;
  githubUrl?: string;
  force?: boolean;
  serviceId?: string;
}

/** 서버가 외부 AI를 기다리므로 기본 10초보다 길게 기다린다(서버 쪽 제한은 40초) */
const AUTOFILL_TIMEOUT_MS = 75_000;

export const aiApi = {
  usage: () => getJson<AiUsage>("/api/ai/usage"),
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
