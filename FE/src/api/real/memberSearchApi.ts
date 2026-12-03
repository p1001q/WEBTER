import { getJson } from "../auth/http";
import type { User } from "../types";

interface BackendMember {
  id: string;
  username: string;
  nickname: string;
  avatarUrl?: string | null;
  bio: string;
}

export interface MemberSearchPage {
  items: User[];
  page: number;
  size: number;
  total: number;
}

export async function searchMembers(
  q: string,
  page = 0,
): Promise<MemberSearchPage> {
  const params = new URLSearchParams({ q, page: String(page), size: "20" });
  const result = await getJson<
    Omit<MemberSearchPage, "items"> & {
      items: BackendMember[];
    }
  >(`/api/users/search?${params}`);
  return {
    ...result,
    items: result.items.map((user) => ({
      id: user.id,
      nick: user.nickname,
      handle: user.username,
      avatarImg: user.avatarUrl ?? null,
      bio: user.bio ?? "",
      color: "#E3E8F0",
      links: [],
    })),
  };
}

/**
 * 서비스 검색어와 가장 잘 맞는 회원 한 명(없으면 null). 아이디 완전 일치 → 닉네임 완전 일치 → 부분 일치 순이며,
 * 같은 닉네임이 여럿이거나 부분 일치 비율이 같은 회원이 여럿이면 고르지 않는다.
 */
export async function fetchServiceOwner(q: string): Promise<User | null> {
  const params = new URLSearchParams({ q });
  const { user } = await getJson<{ user: BackendMember | null }>(
    `/api/users/search/service-owner?${params}`,
  );
  return user
    ? {
        id: user.id,
        nick: user.nickname,
        handle: user.username,
        avatarImg: user.avatarUrl ?? null,
        bio: user.bio ?? "",
        color: "#E3E8F0",
        links: [],
      }
    : null;
}
