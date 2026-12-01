import { getJson } from "../auth/http";
import type { FilterState } from "@/domain/filter";
import type { CategoryId, Service, User } from "../types";
import {
  CODE_BY_ID,
  DEVICE_CODE,
  ID_BY_CODE,
  LANG_CODE,
  PRICE_CODE,
  PROJECT_TYPE_CODE,
} from "./codes";
import { makersOf, mapService, type BackendServicePage } from "./serviceApi";

export type SearchSort = "rel" | "pop" | "new";

/** 서버에 보내는 검색 조건. 검색어·필터·정렬이 모두 서버 조회의 조건이다 */
export interface ServiceSearchQuery {
  q: string;
  filter: FilterState;
  /** 모바일에서 「모바일 지원 서비스만 보기」를 켠 상태 */
  mobileOnly: boolean;
  sort: SearchSort;
}

/** 한 번에 받아 오는 검색 결과 수. 다음 결과는 「더 보기」로 이어서 받는다 */
export const SEARCH_PAGE_SIZE = 20;

const SORT_CODE: Record<SearchSort, string> = {
  rel: "RELEVANCE",
  pop: "POPULAR",
  new: "LATEST",
};

const pick = <K extends string>(
  keys: readonly K[],
  codes: Record<string, string>,
) => keys.flatMap((k) => (codes[k] ? [codes[k]] : []));

/** 검색 조건을 `/api/services` 의 쿼리 문자열로 바꾼다. 앞의 항목 안은 OR, 항목 사이는 AND 다 */
export function searchParams(query: ServiceSearchQuery, page: number) {
  const { q, filter: f, sort } = query;
  const params = new URLSearchParams({
    q,
    sort: SORT_CODE[sort],
    page: String(page),
    size: String(SEARCH_PAGE_SIZE),
  });
  const set = (name: string, values: string[]) => {
    if (values.length) params.set(name, values.join(","));
  };
  set(
    "category",
    f.cats.flatMap((c) => CODE_BY_ID[c as CategoryId] ?? []),
  );
  set("type", pick(f.type, PROJECT_TYPE_CODE));
  set("device", pick(deviceFilter(query).devices, DEVICE_CODE));
  set("price", pick(f.price, PRICE_CODE));
  set(
    "registrant",
    f.owner.flatMap((o) =>
      o === "team" ? ["TEAM"] : o === "solo" ? ["INDIVIDUAL"] : [],
    ),
  );
  set("language", pick(f.langs, LANG_CODE));
  set(
    "availability",
    f.use.flatMap((u) =>
      u === "live" ? ["AVAILABLE"] : u === "stop" ? ["UNAVAILABLE"] : [],
    ),
  );
  return params;
}

/**
 * 기기 조건. 모바일 지원만 보기는 「고른 기기 중 하나 AND 모바일 지원」이다. 서버는 기기 조건 하나만 받으므로
 * 모바일을 고르지 않은 채 켜져 있으면 고른 기기로 찾고 모바일 지원 여부는 받은 결과에서 걸러낸다.
 */
function deviceFilter({ filter: f, mobileOnly }: ServiceSearchQuery) {
  if (!mobileOnly) return { devices: f.devices, mobileCheck: false };
  if (!f.devices.length || f.devices.includes("mobile"))
    return { devices: ["mobile"], mobileCheck: false };
  return { devices: f.devices, mobileCheck: true };
}

/** 서버가 준 검색 결과 한 페이지. 서비스는 서버 응답 그대로다 */
export interface ServiceSearchPage {
  services: Service[];
  makers: User[];
  page: number;
  /** 조건에 맞는 전체 서비스 수 */
  total: number;
  /** 정렬 순서에서 앞의 directTotal개가 직접 일치한 서비스, 나머지는 표현으로 연결한 카테고리의 서비스 */
  directTotal: number;
  mappedCats: CategoryId[];
}

export function toSearchPage(
  data: BackendServicePage,
  mobileCheck = false,
): ServiceSearchPage {
  const items = mobileCheck
    ? data.items.filter((s) => s.devices.includes("MOBILE"))
    : data.items;
  return {
    services: items.map(mapService),
    makers: items.flatMap(makersOf),
    page: data.page,
    total: data.total,
    directTotal: Math.min(data.search?.directTotal ?? data.total, data.total),
    mappedCats: (data.search?.mappedCategories ?? []).flatMap((c) =>
      ID_BY_CODE[c] ? [ID_BY_CODE[c]] : [],
    ),
  };
}

/** 서버 검색 결과 한 페이지(0부터)를 받는다 */
export async function fetchSearchPage(
  query: ServiceSearchQuery,
  page: number,
  get: <T>(path: string, cancel?: AbortSignal) => Promise<T> = getJson,
  cancel?: AbortSignal,
): Promise<ServiceSearchPage> {
  const data = await get<BackendServicePage>(
    `/api/services?${searchParams(query, page)}`,
    cancel,
  );
  return toSearchPage(data, deviceFilter(query).mobileCheck);
}

/** 지금까지 받은 결과 */
export interface ServiceSearchResults {
  services: Service[];
  total: number;
  directTotal: number;
  mappedCats: CategoryId[];
  /** 마지막으로 받은 페이지 번호 */
  page: number;
}

/** 첫 페이지 */
export const startResults = (p: ServiceSearchPage): ServiceSearchResults => ({
  services: p.services,
  total: p.total,
  directTotal: p.directTotal,
  mappedCats: p.mappedCats,
  page: p.page,
});

/** 다음 페이지를 이어 붙인다. 페이지 사이에 순서가 밀려 겹친 서비스는 한 번만 둔다 */
export function appendResults(
  prev: ServiceSearchResults,
  p: ServiceSearchPage,
): ServiceSearchResults {
  const seen = new Set(prev.services.map((s) => s.id));
  return {
    ...prev,
    services: [...prev.services, ...p.services.filter((s) => !seen.has(s.id))],
    total: p.total,
    directTotal: p.directTotal,
    mappedCats: p.mappedCats,
    page: p.page,
  };
}

/** 더 받을 결과가 있는지(서버가 아는 전체 수 기준) */
export const hasMoreResults = (r: ServiceSearchResults) =>
  (r.page + 1) * SEARCH_PAGE_SIZE < r.total;
