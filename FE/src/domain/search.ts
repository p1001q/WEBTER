import type { Service } from "@/api/types";

export interface KeywordHit {
  s: Service;
  score: number;
}
export function keywordSearch(services: Service[], q: string): KeywordHit[] {
  const words = q.trim().toLowerCase().split(/\s+/).filter(Boolean);
  if (!words.length) return [];
  return services
    .map((s) => {
      const name = s.name.toLowerCase(),
        tl = (s.tagline + " " + s.desc).toLowerCase(),
        tg = s.tags.join(" ").toLowerCase();
      let score = 0;
      words.forEach((w) => {
        if (name.includes(w)) score += 3;
        if (tg.includes(w)) score += 2;
        if (tl.includes(w)) score += 1;
      });
      return { s, score };
    })
    .filter((x) => x.score > 0);
}

/** 검색 결과의 순서와 구성(서버 검색 결과 또는 목업의 키워드 검색 결과) */
export interface SearchOrder {
  /** 관련도순 서비스 id */
  ids: readonly string[];
  /** 앞에서부터 직접 일치한 서비스 수. 나머지는 표현으로 연결한 카테고리의 서비스 */
  directCount: number;
}

/**
 * 검색 결과를 화면의 목록(필터를 거친 서비스)에 맞춰 직접 일치와 카테고리 연결로 나눈다.
 * `compare` 가 있으면 두 묶음을 각각 그 순서로 정렬해, 카테고리로만 찾은 서비스가 직접 일치한 서비스보다 앞서지 않게 한다.
 */
export function arrangeSearchResults<T extends { id: string }>(
  order: SearchOrder,
  pool: readonly T[],
  compare?: (a: T, b: T) => number,
): { direct: T[]; mapped: T[] } {
  const byId = new Map(pool.map((s) => [s.id, s]));
  const pick = (ids: readonly string[]) =>
    ids.flatMap((id) => {
      const s = byId.get(id);
      return s ? [s] : [];
    });
  const direct = pick(order.ids.slice(0, order.directCount));
  const mapped = pick(order.ids.slice(order.directCount));
  if (compare) {
    direct.sort(compare);
    mapped.sort(compare);
  }
  return { direct, mapped };
}

/** 받침이 있으면 "과", 없으면 "와". 한글로 끝나지 않으면 둘 다 보여 준다 */
function withParticle(word: string): string {
  const code = word.charCodeAt(word.length - 1) - 0xac00;
  if (code < 0 || code > 11171) return `${word}'와(과)`;
  return `${word}'${code % 28 === 0 ? "와" : "과"}`;
}

/** 표현으로만 찾은 결과가 있을 때 보여 주는 안내. 예: '심심'과 관련된 놀이 서비스예요 */
export function mappedResultNote(q: string, categoryLabels: string[]): string {
  return `'${withParticle(q.trim())} 관련된 ${categoryLabels.join(", ")} 서비스예요`;
}
