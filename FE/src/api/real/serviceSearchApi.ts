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

export type SearchSort = "rel" | "pop" | "new" | "trend";

/** 서버에 보내는 검색 조건. 검색어·필터·정렬이 모두 서버 조회의 조건이다 */
export interface ServiceSearchQuery {
  q: string;
  filter: FilterState;
  /** 모바일에서 「모바일 지원 서비스만 보기」를 켠 상태 */
  mobileOnly: boolean;
  sort: SearchSort;
  /** 인기순의 집계 기간(d 오늘·w 주간·m 월간·all 전체). 인기순이 아니면 쓰지 않는다 */
  period?: "d" | "w" | "m" | "all";
  /** 정렬 방향을 통째로 뒤집는다 */
  reverse?: boolean;
  /** 이 카테고리의 서비스를 먼저 놓는다(관심 카테고리 우선 노출. reverse 이면 나중에 놓인다) */
  prefer?: CategoryId[];
}

/** 한 번에 받아 오는 검색 결과 수. 다음 결과는 「더 보기」로 이어서 받는다 */
export const SEARCH_PAGE_SIZE = 24;

const SORT_CODE: Record<SearchSort, string> = {
  rel: "RELEVANCE",
  pop: "POPULAR",
  new: "LATEST",
  trend: "TRENDING",
};

const PERIOD_CODE = { d: "DAY", w: "WEEK", m: "MONTH", all: "ALL" } as const;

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
  if (sort === "pop" && query.period)
    params.set("period", PERIOD_CODE[query.period]);
  if (query.reverse) params.set("reverse", "true");
  set(
    "preferCategory",
    (query.prefer ?? []).flatMap((c) => CODE_BY_ID[c] ?? []),
  );
  // 등록 주체는 개인과 팀을 모두 고르면 조건이 아니다(서버가 거른다)
  const solo = f.owner.includes("solo");
  const team = f.owner.includes("team");
  if (solo !== team) params.set("ownerKind", team ? "TEAM" : "SOLO");
  // 정확히 일치하는 태그 하나. 검색어(q)의 부분 일치와 별개다
  if (f.tag) params.set("tag", f.tag);
  set("type", pick(f.type, PROJECT_TYPE_CODE));
  set("device", pick(deviceFilter(query).devices, DEVICE_CODE));
  set("price", pick(f.price, PRICE_CODE));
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

/** 서버가 준 검색 결과 한 페이지. 서비스는 서버 응답 그대로이고 직접 일치와 표현 연결로 나뉘어 있다 */
export interface ServiceSearchPage {
  /** 직접 일치한 서비스(서버 순서) */
  direct: Service[];
  /** 검색어의 표현으로 연결한 카테고리로만 찾은 서비스(서버 순서) */
  mapped: Service[];
  makers: User[];
  page: number;
  /** 조건에 맞는 서버의 전체 서비스 수. 다음 페이지가 있는지 판단하는 데 쓴다 */
  total: number;
  mappedCats: CategoryId[];
  /** 받은 서비스 중 일부를 화면에서 걸렀는지(모바일 지원만 보기). 걸렀다면 화면 개수는 total 이 아니다 */
  filtered: boolean;
}

/**
 * 응답을 직접 일치와 표현 연결로 먼저 나눈 뒤(서버 정렬에서 앞의 directTotal개가 직접 일치, 위치는 페이지를 이은 순번)
 * 화면에서 거를 항목이 있으면 두 묶음에 각각 적용한다. 거른 뒤에 구분하면 직접 일치가 빠질 때 구분이 어긋난다.
 */
export function toSearchPage(
  data: BackendServicePage,
  mobileCheck = false,
  /** 서버가 등록 주체 조건을 받지 않으므로 받은 결과에서 개인(solo) 또는 팀(team)만 남긴다 */
  owner: "solo" | "team" | null = null,
): ServiceSearchPage {
  const directTotal = data.search?.directTotal ?? data.total;
  const start = data.page * data.size;
  const keep = (s: BackendServicePage["items"][number]) =>
    (!mobileCheck || s.devices.includes("MOBILE")) &&
    (!owner || (owner === "team" ? !!s.team : !s.team));
  const direct = data.items.filter(
    (s, i) => start + i < directTotal && keep(s),
  );
  const mapped = data.items.filter(
    (s, i) => start + i >= directTotal && keep(s),
  );
  return {
    direct: direct.map(mapService),
    mapped: mapped.map(mapService),
    makers: [...direct, ...mapped].flatMap(makersOf),
    page: data.page,
    total: data.total,
    mappedCats: (data.search?.mappedCategories ?? []).flatMap((c) =>
      ID_BY_CODE[c] ? [ID_BY_CODE[c]] : [],
    ),
    filtered: mobileCheck || !!owner,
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
  // 등록 주체는 서버가 거르므로 받은 결과에서 다시 거르지 않는다
  return toSearchPage(data, deviceFilter(query).mobileCheck);
}

/** 지금까지 받은 결과 */
export interface ServiceSearchResults {
  direct: Service[];
  mapped: Service[];
  /** 서버의 전체 수(다음 페이지 판단용) */
  total: number;
  mappedCats: CategoryId[];
  /** 마지막으로 받은 페이지 번호 */
  page: number;
  filtered: boolean;
}

/** 첫 페이지 */
export const startResults = (p: ServiceSearchPage): ServiceSearchResults => ({
  direct: p.direct,
  mapped: p.mapped,
  total: p.total,
  mappedCats: p.mappedCats,
  page: p.page,
  filtered: p.filtered,
});

/** 다음 페이지를 이어 붙인다. 페이지 사이에 순서가 밀려 겹친 서비스는 한 번만 둔다 */
export function appendResults(
  prev: ServiceSearchResults,
  p: ServiceSearchPage,
): ServiceSearchResults {
  const seen = new Set([...prev.direct, ...prev.mapped].map((s) => s.id));
  const fresh = (list: Service[]) => list.filter((s) => !seen.has(s.id));
  return {
    ...prev,
    direct: [...prev.direct, ...fresh(p.direct)],
    mapped: [...prev.mapped, ...fresh(p.mapped)],
    total: p.total,
    mappedCats: p.mappedCats,
    page: p.page,
    filtered: p.filtered,
  };
}

/** 더 받을 결과가 있는지(서버가 아는 전체 수 기준) */
export const hasMoreResults = (r: ServiceSearchResults) =>
  (r.page + 1) * SEARCH_PAGE_SIZE < r.total;

/** 툴바에 보일 결과 수. 화면에서 걸렀고 더 받을 페이지가 있으면 아직 알 수 없다(null) */
export const shownCount = (r: ServiceSearchResults): number | null => {
  if (!r.filtered) return r.total;
  return hasMoreResults(r) ? null : r.direct.length + r.mapped.length;
};
