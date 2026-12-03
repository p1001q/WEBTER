/* 팀 API 계약(p0-1-api-contract.md 1장)의 값 모양. 실제 서버와 목업이 같은 모양을 쓴다. */

export type TeamRole = "OWNER" | "ADMIN" | "MEMBER";

export interface UserRef {
  id: string;
  username: string;
  nickname: string;
}

/** 서비스·컬렉션의 제작자 표기(팀). 제재된 팀은 이름이 "비공개된 팀"이고 아이디·이미지는 null */
export interface TeamRef {
  id: string;
  publicId: string | null;
  name: string;
  avatarUrl: string | null;
  moderated: boolean;
}

export interface TeamSummary extends TeamRef {
  memberCount: number;
  /** 조회한 로그인 회원의 역할. 구성원이 아니면 null */
  role: TeamRole | null;
}

export interface TeamManageInfo {
  canDelete: boolean;
  canChangePublicId: boolean;
  publicIdChange: { remaining: number; nextChangeAt: string | null } | null;
  empty: {
    isEmpty: boolean;
    deleteScheduledAt: string | null;
    warnedAt: string | null;
  };
  limits: {
    memberLimit: number;
    inviteQuota: { used: number; limit: number };
  };
}

export interface TeamDetail extends TeamSummary {
  bio: string;
  links: { kind: string; url: string }[];
  contactEmail: string | null;
  serviceCount: number;
  collectionCount: number;
  createdAt: string;
  /** 소유자·관리자에게만 있다 */
  manage: TeamManageInfo | null;
}

export interface TeamMemberView {
  user: {
    id: string;
    username: string;
    nickname: string;
    avatarUrl: string | null;
  };
  role: TeamRole;
  joinedAt: string;
}

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  total: number;
}

export type InvitationStatus =
  "PENDING" | "ACCEPTED" | "DECLINED" | "CANCELED" | "EXPIRED";

export interface InvitationView {
  id: string;
  teamId: string;
  invitee: UserRef;
  inviter: UserRef | null;
  status: InvitationStatus;
  createdAt: string;
  expiresAt: string;
  resendCount: number;
}

export type JoinCodeState =
  | { active: false }
  | { active: true; code: string; expiresAt: string; secondsLeft: number };

/** 팀 만들기·정보 수정에 쓰는 값 */
export interface TeamProfileInput {
  name: string;
  bio: string;
  avatarUrl: string | null;
  links: { kind: string; url: string }[];
  contactEmail: string | null;
}
export interface NewTeamInput extends TeamProfileInput {
  publicId: string;
}

/** 서비스·컬렉션 등록 때 고르는 소유 주체 */
export type Ownership =
  | { type: "PERSONAL" }
  | { type: "TEAM"; teamId: string }
  | { type: "NEW_TEAM"; team: NewTeamInput };

export interface MyTeams {
  items: TeamSummary[];
  teamLimit: number;
  createdToday: number;
  createLimit: number;
}

/** 팀을 다루는 API. 실제 서버(`real/teamApi`)와 목업(`mock/teamMock`)이 같은 모양으로 구현한다 */
export interface TeamApi {
  create(input: NewTeamInput): Promise<TeamDetail>;
  get(id: string): Promise<TeamDetail>;
  update(id: string, input: TeamProfileInput): Promise<TeamDetail>;
  changePublicId(id: string, publicId: string): Promise<TeamDetail>;
  remove(id: string, confirm: string): Promise<void>;
  keep(id: string): Promise<TeamDetail>;
  handleAvailable(publicId: string): Promise<boolean>;
  myTeams(): Promise<MyTeams>;
  userTeams(userId: string): Promise<TeamSummary[]>;
  members(id: string, page?: number): Promise<Page<TeamMemberView>>;
  setRole(id: string, userId: string, role: TeamRole): Promise<TeamMemberView>;
  removeMember(id: string, userId: string): Promise<void>;
  leave(id: string): Promise<void>;
  invitations(id: string): Promise<{
    items: InvitationView[];
    quota: { used: number; limit: number };
  }>;
  candidates(id: string, q: string): Promise<UserRef[]>;
  invite(id: string, username: string): Promise<InvitationView>;
  resend(id: string, invitationId: string): Promise<InvitationView>;
  cancelInvitation(id: string, invitationId: string): Promise<void>;
  joinCode(id: string): Promise<JoinCodeState>;
  issueJoinCode(id: string): Promise<JoinCodeState>;
  disableJoinCode(id: string): Promise<void>;
  join(code: string): Promise<TeamSummary>;
  search(q: string, page?: number): Promise<Page<TeamSummary>>;
}
