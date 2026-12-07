import { realAuth } from "./auth/config";
import { deleteJson, getJson, postJson, putJson } from "./auth/http";

/** 팔로워 수와 내 팔로우 여부. 팀은 팔로잉 수가 없다 */
export interface FollowSummary {
  followerCount: number;
  followingCount: number | null;
  viewerFollowing: boolean;
}

/** 팔로워·팔로잉 목록의 한 사람 또는 팀. handle 은 회원이면 사용자 이름, 팀이면 공개 아이디다 */
export interface FollowProfile {
  kind: "USER" | "TEAM";
  id: string;
  handle: string | null;
  name: string;
  avatarUrl: string | null;
  moderated: boolean;
}

export interface FollowPage {
  items: FollowProfile[];
  nextCursor: string | null;
}

/** 재배포 요청 현황. 요청자 명단은 내려오지 않고 인원만 있다 */
export interface RedeploySummary {
  stopped: boolean;
  requestCount: number;
  viewerRequested: boolean;
}

/** 선택형 알림 종류(서버 NotificationType 이름) */
export type OptionalNotificationType =
  | "FOLLOWED_MAKER_SERVICE"
  | "COMMUNITY_LAUNCH"
  | "REDEPLOY_REQUESTED"
  | "REDEPLOY_COMPLETED"
  | "POST_NEW_OPINION"
  | "SUGGESTION_STATUS"
  | "NOTICE_GENERAL";

export interface NotificationSettings {
  optional: { type: OptionalNotificationType; enabled: boolean }[];
  required: string[];
}

/** 설정 화면에 보이는 선택형 알림 이름과 설명 */
export const OPTIONAL_NOTIFICATION_LABEL: Record<
  OptionalNotificationType,
  { label: string; desc: string }
> = {
  FOLLOWED_MAKER_SERVICE: {
    label: "팔로우한 제작자의 새 서비스",
    desc: "팔로우한 제작자나 팀이 서비스를 처음 공개하면 알려 줘요.",
  },
  COMMUNITY_LAUNCH: {
    label: "소통터 출시",
    desc: "소통터에서 서비스가 출시되면 알려 줘요.",
  },
  REDEPLOY_REQUESTED: {
    label: "다시 쓰고 싶어요",
    desc: "내 운영 중지 서비스에\n다시 쓰고 싶다는 요청이 처음 들어오면 알려 줘요.",
  },
  REDEPLOY_COMPLETED: {
    label: "서비스 운영 재개",
    desc: "내가 요청한 서비스의 운영이 다시 시작되면 알려 줘요.",
  },
  POST_NEW_OPINION: {
    label: "내 게시글의 새 의견",
    desc: "내 게시글에 새 의견이 달리면 알려 줘요.",
  },
  SUGGESTION_STATUS: {
    label: "To.웹터 처리 상태",
    desc: "내가 남긴 건의의 처리 상태가 바뀌면 알려 줘요.",
  },
  NOTICE_GENERAL: {
    label: "일반 공지",
    desc: "웹터의 일반 공지사항을 알려 줘요.",
  },
};

const DEFAULT_SETTINGS: NotificationSettings = {
  optional: (
    Object.keys(OPTIONAL_NOTIFICATION_LABEL) as OptionalNotificationType[]
  ).map((type) => ({ type, enabled: true })),
  required: ["ACCOUNT_SECURITY", "INQUIRY_ANSWER", "OPERATION_NOTICE"],
};

// 백엔드가 없는 미리보기에서만 쓰는 메모리 상태
const mockFollows = new Set<string>();
const mockRedeploy = new Set<string>();
let mockSettings: NotificationSettings = structuredClone(DEFAULT_SETTINGS);

const query = (cursor?: string) =>
  `limit=20${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ""}`;

const mockSummary = (key: string, team: boolean): FollowSummary => ({
  followerCount: mockFollows.has(key) ? 1 : 0,
  followingCount: team ? null : 0,
  viewerFollowing: mockFollows.has(key),
});

/** 제작자 팔로우. kind 는 개인 제작자(user)와 팀(team) */
export const followApi = {
  summary: (kind: "user" | "team", id: string): Promise<FollowSummary> =>
    realAuth
      ? getJson<FollowSummary>(`/api/${kind}s/${id}/follow-summary`)
      : Promise.resolve(mockSummary(`${kind}:${id}`, kind === "team")),
  follow: (kind: "user" | "team", id: string): Promise<FollowSummary> => {
    if (realAuth) return postJson<FollowSummary>(`/api/${kind}s/${id}/follow`);
    mockFollows.add(`${kind}:${id}`);
    return Promise.resolve(mockSummary(`${kind}:${id}`, kind === "team"));
  },
  unfollow: (kind: "user" | "team", id: string): Promise<FollowSummary> => {
    if (realAuth)
      return deleteJson<FollowSummary>(`/api/${kind}s/${id}/follow`);
    mockFollows.delete(`${kind}:${id}`);
    return Promise.resolve(mockSummary(`${kind}:${id}`, kind === "team"));
  },
  /** 팔로워(user·team 모두) */
  followers: (
    kind: "user" | "team",
    id: string,
    cursor?: string,
  ): Promise<FollowPage> =>
    realAuth
      ? getJson<FollowPage>(`/api/${kind}s/${id}/followers?${query(cursor)}`)
      : Promise.resolve({ items: [], nextCursor: null }),
  /** 개인 제작자가 팔로우하는 제작자·팀 */
  following: (id: string, cursor?: string): Promise<FollowPage> =>
    realAuth
      ? getJson<FollowPage>(`/api/users/${id}/following?${query(cursor)}`)
      : Promise.resolve({ items: [], nextCursor: null }),
};

/** 운영 중지 서비스의 재배포 요청 */
export const redeployApi = {
  summary: (sid: string): Promise<RedeploySummary> =>
    realAuth
      ? getJson<RedeploySummary>(`/api/services/${sid}/redeploy-requests`)
      : Promise.resolve({
          stopped: true,
          requestCount: mockRedeploy.has(sid) ? 1 : 0,
          viewerRequested: mockRedeploy.has(sid),
        }),
  request: (sid: string): Promise<RedeploySummary> => {
    if (realAuth)
      return postJson<RedeploySummary>(
        `/api/services/${sid}/redeploy-requests`,
      );
    mockRedeploy.add(sid);
    return redeployApi.summary(sid);
  },
  cancel: (sid: string): Promise<RedeploySummary> => {
    if (realAuth)
      return deleteJson<RedeploySummary>(
        `/api/services/${sid}/redeploy-requests`,
      );
    mockRedeploy.delete(sid);
    return redeployApi.summary(sid);
  },
};

/** 알림 수신 설정과 알림 클릭 시 접근 확인 */
export const notificationSettingsApi = {
  get: (): Promise<NotificationSettings> =>
    realAuth
      ? getJson<NotificationSettings>("/api/notifications/settings")
      : Promise.resolve(structuredClone(mockSettings)),
  set: async (
    type: OptionalNotificationType,
    enabled: boolean,
  ): Promise<void> => {
    if (realAuth) {
      await putJson<unknown>(`/api/notifications/settings/${type}`, {
        enabled,
      });
      return;
    }
    mockSettings = {
      ...mockSettings,
      optional: mockSettings.optional.map((o) =>
        o.type === type ? { ...o, enabled } : o,
      ),
    };
  },
  /** 알림이 가리키는 화면에 지금도 접근할 수 있는지 서버가 최신 상태로 답한다 */
  access: async (id: string): Promise<boolean> =>
    realAuth
      ? (
          await getJson<{ accessible: boolean }>(
            `/api/notifications/${id}/access`,
          )
        ).accessible
      : true,
};
