import { deleteJson, getJson, postJson, putJson } from "../auth/http";
import type { Page, TeamApi, TeamProfileInput } from "../teamTypes";
import type { Service } from "../types";
import { mapService, type BackendService } from "./serviceApi";

const e = encodeURIComponent;

/** 팀 API(계약 1장)를 서버에 요청한다 */
export const realTeamApi: TeamApi = {
  create: (input) => postJson("/api/teams", input),
  get: (id) => getJson(`/api/teams/${e(id)}`),
  update: (id, input: TeamProfileInput) =>
    putJson(`/api/teams/${e(id)}`, input),
  changePublicId: (id, publicId) =>
    putJson(`/api/teams/${e(id)}/public-id`, { publicId }),
  remove: async (id, confirm) => {
    await deleteJson(`/api/teams/${e(id)}?confirm=${e(confirm)}`);
  },
  keep: (id) => postJson(`/api/teams/${e(id)}/keep`),
  handleAvailable: async (publicId) =>
    (
      await getJson<{ available: boolean }>(
        `/api/teams/handle-available?publicId=${e(publicId)}`,
      )
    ).available,
  myTeams: () => getJson("/api/users/me/teams"),
  userTeams: (userId) => getJson(`/api/users/${e(userId)}/teams`),
  members: (id, page = 0) =>
    getJson(`/api/teams/${e(id)}/members?page=${page}&size=50`),
  setRole: (id, userId, role) =>
    putJson(`/api/teams/${e(id)}/members/${e(userId)}/role`, { role }),
  removeMember: async (id, userId) => {
    await deleteJson(`/api/teams/${e(id)}/members/${e(userId)}`);
  },
  leave: async (id) => {
    await deleteJson(`/api/teams/${e(id)}/members/me`);
  },
  invitations: (id) => getJson(`/api/teams/${e(id)}/invitations`),
  candidates: (id, q) =>
    getJson(`/api/teams/${e(id)}/invitation-candidates?q=${e(q)}`),
  invite: (id, username) =>
    postJson(`/api/teams/${e(id)}/invitations`, { username }),
  resend: (id, invitationId) =>
    postJson(`/api/teams/${e(id)}/invitations/${e(invitationId)}/resend`),
  cancelInvitation: async (id, invitationId) => {
    await deleteJson(`/api/teams/${e(id)}/invitations/${e(invitationId)}`);
  },
  joinCode: (id) => getJson(`/api/teams/${e(id)}/join-code`),
  issueJoinCode: (id) => postJson(`/api/teams/${e(id)}/join-code`),
  disableJoinCode: async (id) => {
    await deleteJson(`/api/teams/${e(id)}/join-code`);
  },
  join: (code) => postJson("/api/teams/join", { code }),
  search: (q, page = 0) => getJson(`/api/teams?q=${e(q)}&page=${page}&size=20`),
};

/** 팀의 공개 서비스 한 페이지 */
export async function fetchTeamServices(
  id: string,
  page: number,
): Promise<Page<Service>> {
  const data = await getJson<Page<BackendService>>(
    `/api/teams/${e(id)}/services?page=${page}&size=20`,
  );
  return { ...data, items: data.items.map(mapService) };
}

/** 회원 프로필의 서비스 탭 한 페이지. scope: 전체·개인 서비스·소속 팀 서비스 */
export async function fetchUserServices(
  userId: string,
  scope: "all" | "personal" | "team",
  page: number,
): Promise<Page<Service>> {
  const data = await getJson<Page<BackendService>>(
    `/api/users/${e(userId)}/services?scope=${scope}&page=${page}&size=20`,
  );
  return { ...data, items: data.items.map(mapService) };
}
