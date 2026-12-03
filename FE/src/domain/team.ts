import type { TeamRole } from "@/api/teamTypes";

/** 팀 정책 수치(정책서 3.2·3.4.1). 서버가 같은 한도를 검증한다 */
export const TEAM_LIMITS = {
  nameMax: 30,
  bioMax: 80,
  members: 200,
  teamsPerUser: 50,
  createPerDay: 5,
  inviteDays: 7,
  invitesPer24h: 50,
  joinCodeHours: 10,
} as const;

export const ROLE_LABEL: Record<TeamRole, string> = {
  OWNER: "팀 소유자",
  ADMIN: "팀 관리자",
  MEMBER: "팀원",
};

/** 정보 수정·초대·가입 코드·컬렉션 관리가 가능한 역할(정책서 3.3) */
export const canManageTeam = (role: TeamRole | null | undefined) =>
  role === "OWNER" || role === "ADMIN";

/** 서비스 삭제·팀 삭제·공개 아이디 변경·역할 변경은 소유자만(서비스 삭제는 관리자도 가능) */
export const isTeamOwner = (role: TeamRole | null | undefined) =>
  role === "OWNER";

/** 팀 서비스의 삭제 권한: 소유자·관리자 */
export const canDeleteTeamService = canManageTeam;

/** 이 역할이 대상 구성원을 내보낼 수 있는지. 소유자는 누구든(마지막 소유자 제외는 서버가 검증), 관리자는 일반 팀원만 */
export function canRemoveMember(
  actor: TeamRole | null | undefined,
  target: TeamRole,
): boolean {
  if (actor === "OWNER") return true;
  if (actor === "ADMIN") return target === "MEMBER";
  return false;
}

export const ownerCount = (members: readonly { role: TeamRole }[]) =>
  members.filter((m) => m.role === "OWNER").length;

/** 마지막 소유자는 강등·제거·탈퇴할 수 없다. 막는 이유를 돌려주고 가능하면 null */
export function lastOwnerBlock(
  members: readonly { role: TeamRole }[],
  targetRole: TeamRole,
  action: "demote" | "remove" | "leave",
): string | null {
  if (targetRole !== "OWNER" || ownerCount(members) > 1) return null;
  const what =
    action === "demote" ? "강등" : action === "remove" ? "제거" : "탈퇴";
  return `마지막 소유자는 ${what}할 수 없어요. 다른 구성원을 소유자로 지정하거나 팀을 삭제해 주세요.`;
}

/** 남은 초 → "9시간 59분 남음", 1분 미만이면 "1분 미만" */
export function remainingLabel(seconds: number): string {
  if (seconds <= 0) return "만료됨";
  const h = Math.floor(seconds / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  if (h === 0 && m === 0) return "1분 미만 남음";
  return `${h > 0 ? `${h}시간 ` : ""}${m}분 남음`;
}

/** 팀 이름 입력 검사. 오류 문구 또는 null */
export function teamNameCheck(name: string): string | null {
  const t = name.trim();
  if (!t) return "팀 이름을 입력해 주세요.";
  if (t.length > TEAM_LIMITS.nameMax)
    return `팀 이름은 ${TEAM_LIMITS.nameMax}자까지 입력할 수 있어요.`;
  return null;
}

/** 가입 코드 입력 정리: 앞뒤 공백을 지운다 */
export const cleanJoinCode = (v: string) => v.trim();

/** 회원 탈퇴를 막은 팀 목록(USER_409_04 응답의 data.teams). 모양이 다르면 빈 목록 */
export function blockedTeamsOf(data: unknown): { id: string; name: string }[] {
  const teams = (data as { teams?: unknown } | null)?.teams;
  if (!Array.isArray(teams)) return [];
  return teams.flatMap((t) =>
    t && typeof t.id === "string" && typeof t.name === "string"
      ? [{ id: t.id, name: t.name }]
      : [],
  );
}
