import type { Service } from "@/api/types";
import { normalizeTag } from "./discovery";

export interface FilterState {
  cats: string[];
  type: string[];
  devices: string[];
  price: string[];
  owner: string[];
  langs: string[];
  use: string[];
  /** 선택한 태그 하나(정확히 일치). 서비스 용도를 바꾸면 해제된다 */
  tag?: string | null;
}
export type FilterKey = Exclude<keyof FilterState, "tag">;

export const FILTER_DEFAULT: FilterState = {
  cats: [],
  type: [],
  devices: [],
  price: [],
  owner: [],
  langs: [],
  use: ["live"],
};

/** 항목별로 최대 1개만 고르는 필터. 고르지 않으면 전체다 */
export const SINGLE_FILTER_KEYS: readonly FilterKey[] = ["owner", "use"];

/** 필터 — 그룹 안은 OR, 그룹 간은 AND (제안) */
export function applyFilter(
  list: Service[],
  f: FilterState,
  mobileOnly: boolean,
): Service[] {
  return list.filter((s) => {
    if (f.cats.length && !s.cats.some((c) => f.cats.includes(c))) return false;
    if (f.type.length && !f.type.includes(s.type)) return false;
    if (f.devices.length && !s.devices.some((d) => f.devices.includes(d)))
      return false;
    if (f.price.length && !f.price.includes(s.price)) return false;
    if (f.owner.length && !f.owner.includes(s.team ? "team" : "solo"))
      return false;
    if (f.langs.length && !s.langs.some((l) => f.langs.includes(l)))
      return false;
    if (f.tag && !s.tags.some((t) => normalizeTag(t) === normalizeTag(f.tag!)))
      return false;
    // 운영 상태를 고르지 않으면 전체다
    if (f.use.length && !f.use.includes(s.use)) return false;
    if (mobileOnly && !s.devices.includes("mobile")) return false;
    return true;
  });
}
/** 두 서비스 용도 선택이 같은지(순서 무관) */
export const sameCategories = (a: readonly string[], b: readonly string[]) =>
  a.length === b.length && a.every((c) => b.includes(c));

/** 내 서비스·저장한 서비스는 운영 중지 서비스도 처음부터 보여 준다 */
export const FILTER_DEFAULT_ALL: FilterState = {
  ...FILTER_DEFAULT,
  use: ["live", "stop"],
};

/** 필터 버튼에 보이는 개수. 운영 상태는 `base`(기본 상태)와 다를 때만 1로 센다 */
export const filterCount = (
  f: FilterState,
  base: FilterState = FILTER_DEFAULT,
) =>
  (["type", "devices", "price", "owner", "langs"] as const).reduce(
    (a, k) => a + f[k].length,
    0,
  ) +
  (f.use.length === base.use.length && f.use.every((u) => base.use.includes(u))
    ? 0
    : 1);
