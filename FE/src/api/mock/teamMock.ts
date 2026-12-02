import { ApiError } from "../errors";
import { ME_ID, SEED_TEAMS, SEED_USERS } from "./seed";
import {
  canManageTeam,
  canRemoveMember,
  isTeamOwner,
  lastOwnerBlock,
  TEAM_LIMITS,
  teamNameCheck,
} from "@/domain/team";
import { contactEmailCheck } from "@/domain/contactEmail";
import { handleCheck } from "@/domain/validation";
import type {
  InvitationView,
  JoinCodeState,
  NewTeamInput,
  Page,
  TeamApi,
  TeamDetail,
  TeamMemberView,
  TeamRef,
  TeamRole,
  TeamSummary,
  UserRef,
} from "../teamTypes";

interface MockTeam {
  id: string;
  publicId: string;
  name: string;
  bio: string;
  avatarUrl: string | null;
  links: { kind: string; url: string }[];
  contactEmail: string | null;
  createdAt: string;
  members: { userId: string; role: TeamRole; joinedAt: string }[];
  invitations: InvitationView[];
  code: { code: string; expiresAt: number } | null;
  publicIdChanges: number[];
  moderated: boolean;
}

const DAY = 86_400_000;
const rule = (msg: string) => new ApiError("rule", msg);
const userRef = (id: string): UserRef => {
  const u = SEED_USERS[id];
  return { id, username: u?.handle ?? id, nickname: u?.nick ?? id };
};

/** 목업 팀 저장소. 새로 고치면 처음 상태로 돌아간다 */
export function createTeamMock(meId: () => string = () => ME_ID): TeamApi {
  const now = () => Date.now();
  const iso = (t: number) => new Date(t).toISOString();
  let seq = 3;
  let createdToday = 0;
  const teams: MockTeam[] = [
    {
      id: "1",
      publicId: "webter.crew",
      name: "웹터 제작단",
      bio: "작은 도구를 함께 만드는 팀이에요.",
      avatarUrl: null,
      links: [{ kind: "github", url: "https://github.com/webter-crew-demo" }],
      contactEmail: "crew@example.com",
      createdAt: iso(now() - 30 * DAY),
      members: [
        { userId: ME_ID, role: "OWNER", joinedAt: iso(now() - 30 * DAY) },
        { userId: "u_bori", role: "ADMIN", joinedAt: iso(now() - 20 * DAY) },
        { userId: "u_mint", role: "MEMBER", joinedAt: iso(now() - 10 * DAY) },
      ],
      invitations: [],
      code: null,
      publicIdChanges: [],
      moderated: false,
    },
    {
      id: "2",
      publicId: "dawn_club",
      name: "새벽 동아리",
      bio: "",
      avatarUrl: null,
      links: [],
      contactEmail: null,
      createdAt: iso(now() - 12 * DAY),
      members: [
        { userId: "u_bori", role: "OWNER", joinedAt: iso(now() - 12 * DAY) },
        { userId: ME_ID, role: "MEMBER", joinedAt: iso(now() - 5 * DAY) },
      ],
      invitations: [],
      code: null,
      publicIdChanges: [],
      moderated: false,
    },
  ];
  for (const { ref, owner } of Object.values(SEED_TEAMS))
    teams.push({
      id: ref.id,
      publicId: ref.publicId ?? ref.id,
      name: ref.name,
      bio: "",
      avatarUrl: null,
      links: [],
      contactEmail: null,
      createdAt: iso(now() - 40 * DAY),
      members: [
        { userId: owner, role: "OWNER", joinedAt: iso(now() - 40 * DAY) },
      ],
      invitations: [],
      code: null,
      publicIdChanges: [],
      moderated: false,
    });
  const find = (id: string) => {
    const t = teams.find((x) => x.id === id);
    if (!t) throw new ApiError("notFound", "팀을 찾을 수 없어요.");
    return t;
  };
  const roleOf = (t: MockTeam, userId = meId()) =>
    t.members.find((m) => m.userId === userId)?.role ?? null;
  const need = (t: MockTeam, ok: (r: TeamRole | null) => boolean) => {
    if (!ok(roleOf(t)))
      throw new ApiError("forbidden", "이 팀에서 할 수 없는 작업이에요.");
  };
  const ref = (t: MockTeam): TeamRef => ({
    id: t.id,
    publicId: t.moderated ? null : t.publicId,
    name: t.moderated ? "비공개된 팀" : t.name,
    avatarUrl: t.moderated ? null : t.avatarUrl,
    moderated: t.moderated,
  });
  const summary = (t: MockTeam): TeamSummary => ({
    ...ref(t),
    memberCount: t.members.length,
    role: roleOf(t),
  });
  const myTeamCount = () => teams.filter((t) => roleOf(t) !== null).length;
  const expire = (t: MockTeam) =>
    t.invitations.forEach((i) => {
      if (i.status === "PENDING" && new Date(i.expiresAt).getTime() <= now())
        i.status = "EXPIRED";
    });
  const detail = (t: MockTeam): TeamDetail => {
    expire(t);
    const role = roleOf(t);
    const hidden = t.moderated && role === null;
    const owner = isTeamOwner(role);
    const recent = t.publicIdChanges.filter((c) => now() - c < 14 * DAY);
    return {
      ...summary(t),
      bio: hidden ? "" : t.bio,
      links: hidden ? [] : t.links,
      contactEmail: hidden ? null : t.contactEmail,
      serviceCount: 0,
      collectionCount: 0,
      createdAt: t.createdAt,
      manage: canManageTeam(role)
        ? {
            canDelete: owner,
            canChangePublicId: owner,
            publicIdChange: owner
              ? {
                  remaining: Math.max(0, 2 - recent.length),
                  nextChangeAt:
                    recent.length >= 2
                      ? iso(Math.min(...recent) + 14 * DAY)
                      : null,
                }
              : null,
            empty: { isEmpty: false, deleteScheduledAt: null, warnedAt: null },
            limits: {
              memberLimit: TEAM_LIMITS.members,
              inviteQuota: {
                used: t.invitations.length,
                limit: TEAM_LIMITS.invitesPer24h,
              },
            },
          }
        : null,
    };
  };
  const view = (m: MockTeam["members"][number]): TeamMemberView => {
    const u = SEED_USERS[m.userId];
    return {
      user: {
        id: m.userId,
        username: u?.handle ?? m.userId,
        nickname: u?.nick ?? m.userId,
        avatarUrl: u?.avatarImg ?? null,
      },
      role: m.role,
      joinedAt: m.joinedAt,
    };
  };
  const checkProfile = (i: {
    name: string;
    contactEmail: string | null;
    bio: string;
  }) => {
    const err =
      teamNameCheck(i.name) ??
      (i.bio.length > TEAM_LIMITS.bioMax
        ? `소개는 ${TEAM_LIMITS.bioMax}자까지 입력할 수 있어요.`
        : null) ??
      (i.contactEmail ? contactEmailCheck(i.contactEmail) : null);
    if (err) throw rule(err);
  };
  const handleTaken = (publicId: string, except?: string) =>
    teams.some(
      (t) => t.id !== except && t.publicId === publicId.toLowerCase(),
    ) ||
    Object.values(SEED_USERS).some(
      (u) => u.handle.toLowerCase() === publicId.toLowerCase(),
    );
  const checkHandle = (publicId: string, except?: string) => {
    const c = handleCheck(publicId.toLowerCase(), [], undefined, {
      required: true,
    });
    if (c.state === "format")
      throw rule(c.msg ?? "공개 아이디 형식이 올바르지 않아요.");
    if (handleTaken(publicId, except))
      throw rule("이미 사용 중인 공개 아이디예요.");
  };
  const code = (t: MockTeam): JoinCodeState => {
    if (!t.code || t.code.expiresAt <= now()) return { active: false };
    return {
      active: true,
      code: t.code.code,
      expiresAt: iso(t.code.expiresAt),
      secondsLeft: Math.floor((t.code.expiresAt - now()) / 1000),
    };
  };
  const addMember = (t: MockTeam, userId: string) => {
    if (t.members.some((m) => m.userId === userId))
      throw rule("이미 이 팀의 구성원이에요.");
    if (t.members.length >= TEAM_LIMITS.members)
      throw rule("팀 정원(200명)이 가득 찼어요.");
    if (myTeamCount() >= TEAM_LIMITS.teamsPerUser && userId === meId())
      throw rule("소속 팀은 최대 50개까지예요.");
    t.members.push({ userId, role: "MEMBER", joinedAt: iso(now()) });
    t.invitations = t.invitations.filter(
      (i) => !(i.invitee.id === userId && i.status === "PENDING"),
    );
  };
  const page = <T>(items: T[], p: number, size = 20): Page<T> => ({
    items: items.slice(p * size, (p + 1) * size),
    page: p,
    size,
    total: items.length,
  });

  return {
    create: async (input: NewTeamInput) => {
      checkProfile(input);
      checkHandle(input.publicId);
      if (createdToday >= TEAM_LIMITS.createPerDay)
        throw rule("하루에 만들 수 있는 팀은 5개까지예요.");
      if (myTeamCount() >= TEAM_LIMITS.teamsPerUser)
        throw rule("소속 팀은 최대 50개까지예요.");
      createdToday++;
      const t: MockTeam = {
        id: String(seq++),
        publicId: input.publicId.toLowerCase(),
        name: input.name.trim(),
        bio: input.bio,
        avatarUrl: input.avatarUrl,
        links: input.links,
        contactEmail: input.contactEmail?.trim() || null,
        createdAt: iso(now()),
        members: [{ userId: meId(), role: "OWNER", joinedAt: iso(now()) }],
        invitations: [],
        code: null,
        publicIdChanges: [],
        moderated: false,
      };
      teams.push(t);
      return detail(t);
    },
    get: async (id) => detail(find(id)),
    update: async (id, input) => {
      const t = find(id);
      need(t, canManageTeam);
      checkProfile(input);
      Object.assign(t, {
        name: input.name.trim(),
        bio: input.bio,
        avatarUrl: input.avatarUrl,
        links: input.links,
        contactEmail: input.contactEmail?.trim() || null,
      });
      return detail(t);
    },
    changePublicId: async (id, publicId) => {
      const t = find(id);
      need(t, isTeamOwner);
      const d = detail(t).manage?.publicIdChange;
      if (publicId.toLowerCase() === t.publicId) return detail(t);
      if (d && d.remaining === 0)
        throw rule("공개 아이디는 14일 안에 2번까지 바꿀 수 있어요.");
      checkHandle(publicId, t.id);
      t.publicId = publicId.toLowerCase();
      t.publicIdChanges.push(now());
      return detail(t);
    },
    remove: async (id, confirm) => {
      const t = find(id);
      need(t, isTeamOwner);
      if (confirm !== t.publicId)
        throw rule("확인용 공개 아이디가 팀 공개 아이디와 달라요.");
      teams.splice(teams.indexOf(t), 1);
    },
    keep: async (id) => {
      const t = find(id);
      need(t, isTeamOwner);
      return detail(t);
    },
    handleAvailable: async (publicId) => !handleTaken(publicId),
    myTeams: async () => ({
      items: teams.filter((t) => roleOf(t) !== null).map(summary),
      teamLimit: TEAM_LIMITS.teamsPerUser,
      createdToday,
      createLimit: TEAM_LIMITS.createPerDay,
    }),
    userTeams: async (userId) =>
      teams
        .filter((t) => !t.moderated && roleOf(t, userId) !== null)
        .map(summary),
    members: async (id, p = 0) => {
      const t = find(id);
      const order: TeamRole[] = ["OWNER", "ADMIN", "MEMBER"];
      const sorted = [...t.members].sort(
        (a, b) => order.indexOf(a.role) - order.indexOf(b.role),
      );
      return page(
        sorted.map((m) => view(m)),
        p,
        50,
      );
    },
    setRole: async (id, userId, role) => {
      const t = find(id);
      need(t, isTeamOwner);
      const m = t.members.find((x) => x.userId === userId);
      if (!m) throw new ApiError("notFound", "구성원이 아니에요.");
      if (role !== "OWNER") {
        const block = lastOwnerBlock(t.members, m.role, "demote");
        if (block) throw rule(block);
      }
      m.role = role;
      return view(m);
    },
    removeMember: async (id, userId) => {
      const t = find(id);
      const m = t.members.find((x) => x.userId === userId);
      if (!m) throw new ApiError("notFound", "구성원이 아니에요.");
      if (!canRemoveMember(roleOf(t), m.role))
        throw new ApiError("forbidden", "이 팀에서 할 수 없는 작업이에요.");
      const block = lastOwnerBlock(t.members, m.role, "remove");
      if (block) throw rule(block);
      t.members.splice(t.members.indexOf(m), 1);
    },
    leave: async (id) => {
      const t = find(id);
      const role = roleOf(t);
      if (!role) throw new ApiError("notFound", "구성원이 아니에요.");
      const block = lastOwnerBlock(t.members, role, "leave");
      if (block) throw rule(block);
      t.members = t.members.filter((m) => m.userId !== meId());
    },
    invitations: async (id) => {
      const t = find(id);
      need(t, canManageTeam);
      expire(t);
      return {
        items: t.invitations.filter(
          (i) => i.status === "PENDING" || i.status === "EXPIRED",
        ),
        quota: {
          used: t.invitations.length,
          limit: TEAM_LIMITS.invitesPer24h,
        },
      };
    },
    candidates: async (id, q) => {
      const t = find(id);
      need(t, canManageTeam);
      const key = q.trim().toLowerCase();
      if (key.length < 2) return [];
      return Object.keys(SEED_USERS)
        .filter(
          (uid) =>
            SEED_USERS[uid].handle.toLowerCase().startsWith(key) &&
            !t.members.some((m) => m.userId === uid) &&
            !t.invitations.some(
              (i) => i.invitee.id === uid && i.status === "PENDING",
            ),
        )
        .slice(0, 10)
        .map(userRef);
    },
    invite: async (id, username) => {
      const t = find(id);
      need(t, canManageTeam);
      const uid = Object.keys(SEED_USERS).find(
        (u) => SEED_USERS[u].handle.toLowerCase() === username.toLowerCase(),
      );
      if (!uid) throw new ApiError("notFound", "초대할 회원을 찾을 수 없어요.");
      if (uid === meId()) throw rule("자기 자신은 초대할 수 없어요.");
      if (t.members.some((m) => m.userId === uid))
        throw rule("이미 이 팀의 구성원이에요.");
      if (
        t.invitations.some(
          (i) => i.invitee.id === uid && i.status === "PENDING",
        )
      )
        throw rule("이미 초대했어요.");
      if (t.invitations.length >= TEAM_LIMITS.invitesPer24h)
        throw rule("24시간 동안 보낼 수 있는 초대는 50번까지예요.");
      const inv: InvitationView = {
        id: `${t.id}-${t.invitations.length + 1}-${now()}`,
        teamId: t.id,
        invitee: userRef(uid),
        inviter: userRef(meId()),
        status: "PENDING",
        createdAt: iso(now()),
        expiresAt: iso(now() + TEAM_LIMITS.inviteDays * DAY),
        resendCount: 0,
      };
      t.invitations.push(inv);
      return inv;
    },
    resend: async (id, invitationId) => {
      const t = find(id);
      need(t, canManageTeam);
      expire(t);
      const inv = t.invitations.find((i) => i.id === invitationId);
      if (!inv) throw new ApiError("notFound", "초대를 찾을 수 없어요.");
      if (inv.status !== "EXPIRED")
        throw rule("만료되지 않은 초대는 다시 보낼 수 없어요.");
      inv.status = "PENDING";
      inv.expiresAt = iso(now() + TEAM_LIMITS.inviteDays * DAY);
      inv.resendCount++;
      return inv;
    },
    cancelInvitation: async (id, invitationId) => {
      const t = find(id);
      need(t, canManageTeam);
      const inv = t.invitations.find((i) => i.id === invitationId);
      if (inv) inv.status = "CANCELED";
    },
    joinCode: async (id) => {
      const t = find(id);
      need(t, canManageTeam);
      return code(t);
    },
    issueJoinCode: async (id) => {
      const t = find(id);
      need(t, canManageTeam);
      t.code = {
        code:
          Math.random().toString(36).slice(2, 10).toUpperCase() +
          Math.random().toString(36).slice(2, 6).toUpperCase(),
        expiresAt: now() + TEAM_LIMITS.joinCodeHours * 3_600_000,
      };
      return code(t);
    },
    disableJoinCode: async (id) => {
      const t = find(id);
      need(t, canManageTeam);
      t.code = null;
    },
    join: async (c) => {
      const t = teams.find(
        (x) => x.code && x.code.code === c.trim() && x.code.expiresAt > now(),
      );
      if (!t) throw new ApiError("notFound", "유효하지 않은 가입 코드예요.");
      addMember(t, meId());
      return summary(t);
    },
    search: async (q, p = 0) => {
      const key = q.trim().toLowerCase();
      const hits = key
        ? teams.filter(
            (t) =>
              !t.moderated &&
              (t.name.toLowerCase().includes(key) || t.publicId.includes(key)),
          )
        : [];
      return page(hits.map(summary), p);
    },
  };
}
