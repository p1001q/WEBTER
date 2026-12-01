import type {
  CategoryId,
  Device,
  Lang,
  LinkKind,
  OwnerKind,
  Price,
  ProjectType,
  PubState,
  UseState,
} from "@/api/types";

export interface Category {
  id: CategoryId;
  label: string;
  bg: string;
  fg: string;
}

/** 서비스 카테고리(노출 순서). 하위 카테고리는 없다 */
export const CATEGORIES: Category[] = [
  { id: "play", label: "놀이", bg: "#E6EFE0", fg: "#3E6B4F" },
  { id: "creative", label: "창작", bg: "#F3EADF", fg: "#9A5236" },
  { id: "life", label: "생활", bg: "#F1E9DA", fg: "#7A5A2E" },
  { id: "learn", label: "학습", bg: "#E2ECEB", fg: "#2F5D62" },
  { id: "tools", label: "도구", bg: "#E4E8F0", fg: "#35445C" },
  { id: "etc", label: "기타", bg: "#EFEDE7", fg: "#6B6B6B" },
];
export const CAT = Object.fromEntries(
  CATEGORIES.map((c) => [c.id, c]),
) as Record<CategoryId, Category>;

/** 개편 전 카테고리 id. 예전 링크(`?cat=prod`)나 저장해 둔 초안의 값을 새 카테고리로 바꿀 때 쓴다 */
const LEGACY_CATEGORY: Record<string, CategoryId> = {
  prod: "tools",
  util: "tools",
  design: "creative",
  dev: "etc",
};

/** 화면 카테고리 id로 바꾼다. 예전 id는 새 id로 옮기고, 모르는 값은 undefined */
export function categoryIdOf(v: string | undefined): CategoryId | undefined {
  if (v === undefined) return undefined;
  if (Object.hasOwn(CAT, v)) return v as CategoryId;
  return Object.hasOwn(LEGACY_CATEGORY, v) ? LEGACY_CATEGORY[v] : undefined;
}

/** 카테고리 id 목록을 새 id로 바꾸고 모르는 값과 중복을 뺀다(처음 나온 순서 유지) */
export function normalizeCategoryIds(ids: readonly string[]): CategoryId[] {
  const out: CategoryId[] = [];
  for (const v of ids) {
    const id = categoryIdOf(v);
    if (id && !out.includes(id)) out.push(id);
  }
  return out;
}

type Opts<T extends string> = [T, string][];
export const OPT: {
  type: Opts<ProjectType>;
  devices: Opts<Device>;
  price: Opts<Price>;
  owner: Opts<OwnerKind>;
  langs: Opts<Lang>;
  use: Opts<UseState>;
} = {
  type: [
    ["toy", "토이 프로젝트"],
    ["side", "사이드 프로젝트"],
    ["pro", "정식 서비스"],
  ],
  devices: [
    ["pc", "PC"],
    ["mobile", "모바일"],
  ],
  price: [
    ["free", "무료"],
    ["paid", "유료"],
    ["partial", "일부 유료"],
  ],
  owner: [
    ["solo", "개인"],
    ["team", "팀"],
  ],
  langs: [
    ["ko", "한국어"],
    ["en", "영어"],
  ],
  use: [
    ["live", "운영 중"],
    ["stop", "운영 중지"],
  ],
};
const labels = <T extends string>(o: Opts<T>) =>
  Object.fromEntries(o) as Record<T, string>;
export const OPTL = {
  type: labels(OPT.type),
  devices: labels(OPT.devices),
  price: labels(OPT.price),
  owner: labels(OPT.owner),
  langs: labels(OPT.langs),
  use: labels(OPT.use),
};
export const TYPE_SHORT: Record<ProjectType, string> = {
  toy: "토이",
  side: "사이드",
  pro: "정식 서비스",
};

export const LINK_ICON: Record<LinkKind, string> = {
  github: "github",
  instagram: "instagram",
  velog: "pen",
  notion: "list",
  naver_blog: "globe",
  tistory: "pen",
};
export const LINK_LABEL: Record<LinkKind, string> = {
  github: "GitHub",
  instagram: "Instagram",
  velog: "Velog",
  notion: "Notion",
  naver_blog: "네이버 블로그",
  tistory: "티스토리",
};

export const STATE_LABEL: Record<UseState | PubState, string> = {
  live: "운영 중",
  stop: "운영 중지",
  private: "비공개",
  temp: "임시 비공개",
  public: "공개",
};

export const SEARCH_EXAMPLES = [
  "킬링타임용 게임",
  "공부에 도움 될만한 것",
  "업무에 쓸만한 도구",
];
