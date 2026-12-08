import type { MockFollowContext } from "@/api/social";
import type { WtStore } from "@/providers/types";

/** 목업 팔로우가 현재 회원과 회원·팀 표시 정보를 알 수 있게 앱 상태에서 만든다 */
export function mockFollowContext(
  wt: Pick<WtStore, "me" | "users" | "services" | "myTeams">,
): MockFollowContext {
  return {
    viewer: wt.me?.id ?? null,
    profile: (kind, id) => {
      if (kind === "user") {
        const u = wt.users[id];
        return u
          ? {
              kind: "USER",
              id: u.id,
              handle: u.handle,
              name: u.nick,
              avatarUrl: u.avatarImg ?? null,
              moderated: !!u.profileModerated,
            }
          : null;
      }
      const t =
        wt.myTeams.find((x) => x.id === id) ??
        wt.services.find((s) => s.team?.id === id)?.team;
      return t
        ? {
            kind: "TEAM",
            id: t.id,
            handle: t.publicId ?? null,
            name: t.name,
            avatarUrl: "avatarUrl" in t ? (t.avatarUrl ?? null) : null,
            moderated: "moderated" in t ? !!t.moderated : false,
          }
        : null;
    },
  };
}
