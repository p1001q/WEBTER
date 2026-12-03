import { getJson, postJson, putJson } from "../auth/http";
import type {
  Campaign,
  CampaignInput,
  CampaignMetrics,
} from "../campaignTypes";

const e = encodeURIComponent;
const base = (id: number) => `/api/campaigns/${id}`;

/** 캠페인 API. 개인 소유 서비스·모음터의 제작자만 쓸 수 있다 */
export const campaignApi = {
  list: (targetType: "SERVICE" | "COLLECTION", targetId: string) =>
    getJson<Campaign[]>(
      `/api/campaigns?targetType=${targetType}&targetId=${e(targetId)}`,
    ),
  create: (input: CampaignInput) => postJson<Campaign>("/api/campaigns", input),
  update: (id: number, input: { name: string; channel: string }) =>
    putJson<Campaign>(base(id), input),
  setActive: (id: number, active: boolean) =>
    putJson<Campaign>(`${base(id)}/active`, { active }),
  end: (id: number) => postJson<Campaign>(`${base(id)}/end`),
  setQr: (id: number, active: boolean, expiresAt: string | null) =>
    putJson<Campaign>(`${base(id)}/qr`, { active, expiresAt }),
  metrics: (id: number, from: string, to: string) =>
    getJson<CampaignMetrics>(`${base(id)}/metrics?from=${e(from)}&to=${e(to)}`),
};
