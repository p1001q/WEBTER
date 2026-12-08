/** 최근 검색어. 브라우저(localStorage)에만 저장하며 서버로 보내지 않는다. */
export const MAX_KEYWORDS = 10;
const PREFIX = "webter:recent-search:";

/** 계정별 저장 키. 비로그인은 공용 키를 쓴다 */
export const recentKeywordsKey = (userId?: string | null) =>
  `${PREFIX}${userId ?? "guest"}`;

/** 저장된 값을 문자열 목록으로 읽는다. 깨진 값·접근 불가는 빈 목록 */
export function loadKeywords(
  storage: Pick<Storage, "getItem"> | null | undefined,
  key: string,
): string[] {
  try {
    const parsed: unknown = JSON.parse(storage?.getItem(key) ?? "[]");
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((v): v is string => typeof v === "string" && v.trim() !== "")
      .slice(0, MAX_KEYWORDS);
  } catch {
    return [];
  }
}

/** 검색한 말을 맨 앞에 넣는다. 같은 말은 하나만 남기고 최대 10개까지 둔다 */
export function withKeyword(prev: readonly string[], keyword: string) {
  const target = keyword.trim();
  if (!target) return [...prev];
  return [target, ...prev.filter((v) => v !== target)].slice(0, MAX_KEYWORDS);
}

export const withoutKeyword = (prev: readonly string[], keyword: string) =>
  prev.filter((v) => v !== keyword);

/** 7글자(공백 포함) 이상이면 앞 6글자와 말줄임표만 보인다 */
export function shortKeyword(keyword: string) {
  const chars = Array.from(keyword);
  return chars.length >= 7 ? `${chars.slice(0, 6).join("")}…` : keyword;
}

function save(key: string, list: readonly string[]) {
  try {
    localStorage.setItem(key, JSON.stringify(list));
  } catch {
    // 저장이 막힌 환경에서는 화면에서만 유지한다
  }
}

/** 검색을 실행하는 순간 호출한다(입력 중에는 저장하지 않는다) */
export function rememberKeyword(key: string, keyword: string) {
  if (typeof localStorage === "undefined") return;
  save(key, withKeyword(loadKeywords(localStorage, key), keyword));
}

export function forgetKeyword(key: string, keyword: string) {
  if (typeof localStorage === "undefined") return [];
  const next = withoutKeyword(loadKeywords(localStorage, key), keyword);
  save(key, next);
  return next;
}
