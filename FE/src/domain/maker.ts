import type { Service } from "@/api/types";

/**
 * 이 회원이 서비스를 만든 쪽인지. 개인 서비스는 소유자 본인, 팀 서비스는 그 팀의 구성원(역할 불문)이다.
 * 팀 소속은 `teamIds`(내가 속한 팀 id)로 판단한다. 서비스 상세·내 서비스 응답의 `viewer`가 있으면 서버 판단이 우선이다.
 */
export const isMaker = (
  s: Service,
  userId: string | null | undefined,
  teamIds?: ReadonlySet<string>,
) => {
  if (!userId) return false;
  if (s.team) return s.viewer?.canManage ?? !!teamIds?.has(s.team.id);
  return s.owner === userId;
};
