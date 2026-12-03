import type { CategoryId, Service } from "@/api/types";

/**
 * 탐색(랜덤 발견·유사 추천·태그 탐색) 규칙. 서버가 같은 규칙을 SQL 로 적용하며(정책 Q001~035),
 * 이 모듈은 서버가 없는 목업 모드와 서버가 준 결과의 화면 처리에 쓴다.
 */

/** 랜덤 발견이 제외하는 최근 발견 서비스 수 */
export const RECENT_LIMIT = 10;
/** 유사 추천 최대 개수 */
export const SIMILAR_LIMIT = 6;
/** 태그 탐색·등록 추천 태그 최대 개수 */
export const TAG_LIMIT = 10;
/** 등록 추천이 서버에서 받아 오는 태그 수. 추가한 태그(최대 10개)를 뺀 뒤에도 10개를 채우기 위한 고정 조회 범위다 */
export const TAG_FETCH_LIMIT = 20;

/** 서버와 같이 앞의 #·공백을 떼고 대소문자는 구분하지 않는다 */
export const normalizeTag = (tag: string) =>
  tag.trim().replace(/^#+/, "").trim().toLowerCase();

/** 주소의 `?tag=` 값. 비어 있거나 길면(태그는 최대 30자) 쓰지 않는다 */
export function searchTagParam(raw: string | undefined | null): string | null {
  const tag = normalizeTag(raw ?? "");
  return tag && tag.length <= 30 ? tag : null;
}

/** 공개이고 운영 중인 서비스(탐색 대상) */
export const isEligible = (s: Service) =>
  s.pub === "public" && s.use === "live";

export interface TagCount {
  name: string;
  /** 이 태그를 쓰는 서로 다른 공개·운영 중 서비스 수 */
  services: number;
}

/**
 * 카테고리(비면 전체)의 공개·운영 중 서비스에서 태그를 서로 다른 서비스 수로 센다.
 * 서비스 수 내림차순, 같으면 이름순이고 `limit` 개까지다. 모자라도 다른 태그로 채우지 않는다.
 */
export function rankTags(
  services: readonly Service[],
  cats: readonly CategoryId[],
  { minServices = 1, limit = TAG_LIMIT } = {},
): TagCount[] {
  const count = new Map<string, TagCount>();
  for (const s of services) {
    if (!isEligible(s)) continue;
    if (cats.length && !s.cats.some((c) => cats.includes(c))) continue;
    const seen = new Set<string>();
    for (const tag of s.tags) {
      const key = normalizeTag(tag);
      if (!key || seen.has(key)) continue;
      seen.add(key);
      const cur = count.get(key);
      if (cur) cur.services += 1;
      else count.set(key, { name: tag, services: 1 });
    }
  }
  return [...count.values()]
    .filter((t) => t.services >= minServices)
    .sort(
      (a, b) =>
        b.services - a.services ||
        (normalizeTag(a.name) < normalizeTag(b.name) ? -1 : 1),
    )
    .slice(0, limit);
}

/** 등록 화면의 추천 태그 한 개. `services` 가 null 이면 고정 추천(실제 사용 사례를 뜻하지 않는다) */
export interface RegistrationTag {
  name: string;
  services: number | null;
}

/**
 * 등록 추천 태그. 서비스 2개 이상에 쓰인 실제 태그를 서비스 수 순으로 먼저 두고,
 * 모자라면 선택한 카테고리의 고정 추천으로 보완해 최대 10개다. 이미 추가한 태그는 뺀다.
 * `real` 은 선택한 모든 카테고리 기준으로 한 번씩만 센 목록이다.
 */
export function registrationTags(
  real: readonly TagCount[],
  /** 선택한 카테고리의 고정 추천 태그(보완용, 우선순위 순) */
  fixed: readonly string[],
  added: readonly string[],
  limit = TAG_LIMIT,
): RegistrationTag[] {
  const seen = new Set(added.map(normalizeTag));
  const out: RegistrationTag[] = [];
  for (const t of real) {
    const key = normalizeTag(t.name);
    if (out.length >= limit || t.services < 2 || seen.has(key)) continue;
    seen.add(key);
    out.push({ name: t.name, services: t.services });
  }
  for (const name of fixed) {
    const key = normalizeTag(name);
    if (out.length >= limit) break;
    if (seen.has(key)) continue;
    seen.add(key);
    out.push({ name, services: null });
  }
  return out;
}

/**
 * 유사 추천(목업 모드용, 서버와 같은 규칙). 공통 태그나 공통 카테고리가 있는 공개·운영 중 서비스만 후보이며
 * 공통 태그가 있는 서비스가 카테고리만 겹치는 서비스보다 앞이다. 같은 단계에서는 점수
 * (공통 태그 3점, 현재 서비스의 대표 카테고리 2점, 그 밖의 카테고리 1점), 월간 인기, 최신 순이다.
 * 자기 자신은 뺀다. 같은 제작자의 서비스는 넣는다. 모자라도 채우지 않는다.
 */
export function similarServices(
  current: Service,
  all: readonly Service[],
  limit = SIMILAR_LIMIT,
): Service[] {
  const mine = new Set(current.tags.map(normalizeTag));
  const rows = all.flatMap((s) => {
    if (s.id === current.id || !isEligible(s)) return [];
    const tags = new Set(s.tags.map(normalizeTag));
    const sharedTags = [...mine].filter((t) => tags.has(t)).length;
    const catPoints = s.cats.reduce(
      (sum, c) =>
        current.cats.includes(c) ? sum + (c === current.cats[0] ? 2 : 1) : sum,
      0,
    );
    return sharedTags > 0 || catPoints > 0
      ? [{ s, sharedTags, score: sharedTags * 3 + catPoints }]
      : [];
  });
  return rows
    .sort(
      (a, b) =>
        Number(b.sharedTags > 0) - Number(a.sharedTags > 0) ||
        b.score - a.score ||
        b.s.sc[2] - a.s.sc[2] ||
        b.s.created.localeCompare(a.s.created) ||
        Number(b.s.id) - Number(a.s.id),
    )
    .slice(0, limit)
    .map((r) => r.s);
}

/** 최근 발견한 서비스 id(최근 것부터)에 한 개를 더한다. 같은 서비스는 한 번만 두고 최대 10개다 */
export function pushRecent(recent: readonly string[], id: string): string[] {
  return [id, ...recent.filter((r) => r !== id)].slice(0, RECENT_LIMIT);
}

export interface RandomOptions {
  /** 비면 전체 */
  cats: readonly CategoryId[];
  mobileOnly: boolean;
}

export interface RandomPick {
  service: Service | null;
  /** 조건에 맞는 서비스 수 */
  candidates: number;
  /** 최근 목록을 비우고 다시 뽑았는지 */
  reset: boolean;
}

/**
 * 랜덤 발견(목업 모드용, 서버와 같은 규칙). 후보마다 확률이 같고, 최근 목록을 뺀 후보가 있으면 그중에서 뽑는다.
 * 모두 소진되면 목록을 비우고(방금 본 것만 뺀다) 다시 뽑으며, 후보가 하나뿐이면 그 서비스를 돌려준다.
 */
export function pickRandom(
  all: readonly Service[],
  { cats, mobileOnly }: RandomOptions,
  recent: readonly string[],
  rng: () => number = Math.random,
): RandomPick {
  const candidates = all.filter(
    (s) =>
      isEligible(s) &&
      (!cats.length || s.cats.some((c) => cats.includes(c))) &&
      (!mobileOnly || s.devices.includes("mobile")),
  );
  const choose = (list: Service[]) => list[Math.floor(rng() * list.length)];
  if (!candidates.length) return { service: null, candidates: 0, reset: false };
  const used = new Set(recent.slice(0, RECENT_LIMIT));
  const fresh = candidates.filter((s) => !used.has(s.id));
  if (fresh.length)
    return {
      service: choose(fresh),
      candidates: candidates.length,
      reset: false,
    };
  const others =
    candidates.length > 1
      ? candidates.filter((s) => s.id !== recent[0])
      : candidates;
  return {
    service: choose(others),
    candidates: candidates.length,
    reset: true,
  };
}

/** 브라우저 세션 안에서만 쓰는 최근 발견 기록(영구 방문 이력이 아니다) */
const RECENT_KEY = "webter.random.recent";

type SessionStore = Pick<Storage, "getItem" | "setItem">;

const browserStore = (): SessionStore | null => {
  try {
    return typeof window === "undefined" ? null : window.sessionStorage;
  } catch {
    return null;
  }
};

/** 저장소를 쓸 수 없을 때를 위한 메모리 기록(페이지를 새로 열기 전까지 화면 이동에도 유지된다) */
let memoryRecent: string[] = [];

export function loadRecent(store: SessionStore | null = browserStore()) {
  if (!store) return [...memoryRecent];
  let raw: string | null;
  try {
    raw = store.getItem(RECENT_KEY);
  } catch {
    // 저장소가 막혀 있으면 메모리 기록을 쓴다
    return [...memoryRecent];
  }
  try {
    const list: unknown = raw ? JSON.parse(raw) : [];
    return Array.isArray(list)
      ? list
          .filter((x): x is string => typeof x === "string")
          .slice(0, RECENT_LIMIT)
      : [];
  } catch {
    return [];
  }
}

export function saveRecent(
  recent: readonly string[],
  store: SessionStore | null = browserStore(),
) {
  const kept = recent.slice(0, RECENT_LIMIT);
  memoryRecent = [...kept];
  try {
    store?.setItem(RECENT_KEY, JSON.stringify(kept));
  } catch {
    // 저장소를 쓸 수 없으면 메모리 기록만 쓴다
  }
}
