import type { Metadata } from "next";
import { absoluteUrl, shareMetadata } from "@/lib/shareMetadata";
import { robotsMeta, seoDescription, seoTitle } from "@/lib/seo";
import { fetchPublicJson, type Fetched } from "./publicSeo";
import type { BackendService } from "./serviceApi";

const SERVICE_ID = /^\d{1,18}$/;

/**
 * 서버 렌더링에서 공개 서비스 한 건을 로그인 없이 읽는다.
 * 비공개·임시 비공개·제재·삭제 서비스는 서버가 404 를 주므로 `missing` 이고(정보가 미리보기·HTML 로 새지 않는다),
 * 일시 장애는 `error` 로 구분한다. 운영 중지 서비스도 공개 상태면 `ok` 이다.
 */
export async function fetchPublicService(
  id: string,
): Promise<Fetched<BackendService>> {
  if (!SERVICE_ID.test(id)) return { state: "missing" };
  const r = await fetchPublicJson<BackendService>(`/api/services/${id}`);
  if (r.state === "ok" && r.data.visibility !== "PUBLIC")
    return { state: "missing" };
  return r;
}

/** 서비스 대표 이미지: 썸네일, 없으면 아이콘. 절대 주소만 */
export const serviceImage = (s: BackendService) =>
  absoluteUrl(s.thumbnailUrl) ?? absoluteUrl(s.iconUrl);

/** 서비스 상세의 제목·설명·canonical·OG·트위터 카드. 운영 중지 서비스는 설명에 상태를 밝힌다 */
export function serviceMetadata(s: BackendService): Metadata {
  const stopped = s.availability === "UNAVAILABLE";
  const description = seoDescription(
    stopped ? `${s.tagline} (현재 운영이 중지된 서비스예요.)` : s.tagline,
    s.name,
  );
  return {
    title: seoTitle(s.name),
    description,
    robots: robotsMeta(true),
    ...shareMetadata({
      title: s.name,
      description,
      path: `/services/${s.id}`,
      image: serviceImage(s),
    }),
  };
}
