import { getJson } from "../auth/http";
import type { CategoryId, Service, User } from "../types";
import type { TagCount } from "@/domain/discovery";
import { CODE_BY_ID } from "./codes";
import { makersOf, mapService, type BackendService } from "./serviceApi";

type Get = <T>(path: string, cancel?: AbortSignal) => Promise<T>;

const codes = (cats: readonly CategoryId[]) =>
  cats.flatMap((c) => CODE_BY_ID[c] ?? []);

/** 서비스와 그 제작자(화면 상태에 더해 둘 정보) */
export interface FoundServices {
  services: Service[];
  makers: User[];
}

/** 카테고리(비면 전체)별 태그 상위 목록. `minServices` 는 태그를 쓰는 서비스 수의 하한이다(탐색 1, 등록 추천 2) */
export function popularTagsPath(
  cats: readonly CategoryId[],
  minServices: number,
  limit: number,
) {
  const params = new URLSearchParams({
    minServices: String(minServices),
    limit: String(limit),
  });
  if (cats.length) params.set("category", codes(cats).join(","));
  return `/api/services/tags/popular?${params}`;
}

export const fetchPopularTags = (
  cats: readonly CategoryId[],
  minServices: number,
  limit: number,
  cancel?: AbortSignal,
  get: Get = getJson,
) => get<TagCount[]>(popularTagsPath(cats, minServices, limit), cancel);

/** 유사 서비스(최대 6개, 서버가 고른 순서) */
export async function fetchSimilar(
  id: string,
  cancel?: AbortSignal,
  get: Get = getJson,
): Promise<FoundServices> {
  const items = await get<BackendService[]>(
    `/api/services/${encodeURIComponent(id)}/similar`,
    cancel,
  );
  return { services: items.map(mapService), makers: items.flatMap(makersOf) };
}

export interface RandomResponse {
  service: Service | null;
  makers: User[];
  candidates: number;
  reset: boolean;
}

/** 랜덤 발견 요청 경로. `recent` 는 이 브라우저 세션에서 최근 발견한 서비스 id(최근 것부터)다 */
export function randomPath(
  cats: readonly CategoryId[],
  mobileOnly: boolean,
  recent: readonly string[],
) {
  const params = new URLSearchParams();
  if (cats.length) params.set("category", codes(cats).join(","));
  if (mobileOnly) params.set("mobile", "true");
  if (recent.length) params.set("exclude", recent.join(","));
  const q = params.toString();
  return `/api/services/random${q ? `?${q}` : ""}`;
}

export async function fetchRandom(
  cats: readonly CategoryId[],
  mobileOnly: boolean,
  recent: readonly string[],
  cancel?: AbortSignal,
  get: Get = getJson,
): Promise<RandomResponse> {
  const data = await get<{
    service: BackendService | null;
    candidates: number;
    reset: boolean;
  }>(randomPath(cats, mobileOnly, recent), cancel);
  return {
    service: data.service ? mapService(data.service) : null,
    makers: data.service ? makersOf(data.service) : [],
    candidates: data.candidates,
    reset: data.reset,
  };
}
