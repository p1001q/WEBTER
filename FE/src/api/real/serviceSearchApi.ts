import { getJson } from "../auth/http";
import type { CategoryId } from "../types";
import { ID_BY_CODE } from "./codes";
import type { BackendServicePage } from "./serviceApi";

/**
 * 서비스 검색 결과의 순서와 구성. 앞의 directCount개는 이름·소개·설명·태그·카테고리 이름과 직접 일치한 서비스이고,
 * 나머지는 검색어의 표현과 연결된 카테고리(mappedCats)로만 찾은 서비스다.
 */
export interface ServiceSearchResult {
  ids: string[];
  directCount: number;
  mappedCats: CategoryId[];
}

const PAGE_SIZE = 100;
/** 한 번에 모으는 검색 결과의 상한(목록·필터를 화면에서 처리하는 동안의 안전장치) */
const MAX_RESULTS = 1000;

/** 백엔드 검색 결과(관련도순) 페이지를 모아 서비스 id 순서와 구성으로 바꾼다 */
export async function searchServices(
  q: string,
  get: <T>(path: string) => Promise<T> = getJson,
): Promise<ServiceSearchResult> {
  const pages: BackendServicePage[] = [];
  for (let page = 0; page * PAGE_SIZE < MAX_RESULTS; page++) {
    const params = new URLSearchParams({
      q,
      page: String(page),
      size: String(PAGE_SIZE),
    });
    const data = await get<BackendServicePage>(`/api/services?${params}`);
    pages.push(data);
    if ((page + 1) * PAGE_SIZE >= data.total) break;
  }
  return toSearchResult(pages);
}

export function toSearchResult(
  pages: readonly BackendServicePage[],
): ServiceSearchResult {
  const ids = pages.flatMap((p) => p.items.map((s) => s.id));
  const search = pages[0]?.search;
  return {
    ids,
    directCount: Math.min(search?.directTotal ?? ids.length, ids.length),
    mappedCats: (search?.mappedCategories ?? []).flatMap((c) =>
      ID_BY_CODE[c] ? [ID_BY_CODE[c]] : [],
    ),
  };
}
