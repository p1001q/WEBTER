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
  | "NOTICE_GENERAL"
  | "SERVICE_NEWS"
  | "NEW_FOLLOWER";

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
  NEW_FOLLOWER: {
    label: "새 팔로워",
    desc: "누군가 나를 팔로우하면 알려 줘요.",
  },
  SERVICE_NEWS: {
    label: "구독한 서비스의 새소식",
    desc: "알림을 받기로 한 서비스에 제작 일지가 공개되거나 버전이 추가되면 알려 줘요.",
  },
};

const DEFAULT_SETTINGS: NotificationSettings = {
  optional: (
    Object.keys(OPTIONAL_NOTIFICATION_LABEL) as OptionalNotificationType[]
  ).map((type) => ({ type, enabled: true })),
  required: ["ACCOUNT_SECURITY", "INQUIRY_ANSWER", "OPERATION_NOTICE"],
};

// 백엔드가 없는 미리보기에서만 쓰는 메모리 상태(새로고침하면 처음으로 돌아간다)
const mockRedeploy = new Set<string>();
let mockSettings: NotificationSettings = structuredClone(DEFAULT_SETTINGS);

/**
 * 목업 팔로우 관계: 팔로우하는 회원 id → 대상(`user:id`·`team:id`) 목록(팔로우한 순서).
 * 요약 숫자·목록·팔로우 상태가 모두 이 한 곳에서 나오고, 조회하는 회원(viewer)별로 다르다.
 */
const mockFollows = new Map<string, string[]>();

/** 목업이 현재 회원과 대상 표시 정보를 알려 주는 방법(서버 연결에서는 쓰지 않는다) */
export interface MockFollowContext {
  viewer: string | null;
  profile: (kind: "user" | "team", id: string) => FollowProfile | null;
}

const targetKey = (kind: "user" | "team", id: string) => `${kind}:${id}`;
const followersOf = (key: string) =>
  [...mockFollows.entries()]
    .filter(([, targets]) => targets.includes(key))
    .map(([who]) => who);

const query = (cursor?: string) =>
  `limit=20${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ""}`;

const MOCK_PAGE = 20;
const pageOf = (items: FollowProfile[], cursor?: string): FollowPage => {
  const from = cursor ? Number(cursor) || 0 : 0;
  const next = from + MOCK_PAGE;
  return {
    items: items.slice(from, next),
    nextCursor: next < items.length ? String(next) : null,
  };
};

const mockSummary = (
  kind: "user" | "team",
  id: string,
  viewer: string | null,
): FollowSummary => ({
  followerCount: followersOf(targetKey(kind, id)).length,
  followingCount: kind === "team" ? null : (mockFollows.get(id)?.length ?? 0),
  viewerFollowing:
    !!viewer && !!mockFollows.get(viewer)?.includes(targetKey(kind, id)),
});

/** 제작자 팔로우. kind 는 개인 제작자(user)와 팀(team). 목업은 조회하는 회원 정보를 `mock` 으로 받는다 */
export const followApi = {
  summary: (
    kind: "user" | "team",
    id: string,
    mock?: MockFollowContext,
  ): Promise<FollowSummary> =>
    realAuth
      ? getJson<FollowSummary>(`/api/${kind}s/${id}/follow-summary`)
      : Promise.resolve(mockSummary(kind, id, mock?.viewer ?? null)),
  follow: (
    kind: "user" | "team",
    id: string,
    mock?: MockFollowContext,
  ): Promise<FollowSummary> => {
    if (realAuth) return postJson<FollowSummary>(`/api/${kind}s/${id}/follow`);
    const viewer = mock?.viewer ?? null;
    const key = targetKey(kind, id);
    if (viewer && viewer !== id) {
      const mine = mockFollows.get(viewer) ?? [];
      if (!mine.includes(key)) mockFollows.set(viewer, [...mine, key]);
    }
    return Promise.resolve(mockSummary(kind, id, viewer));
  },
  unfollow: (
    kind: "user" | "team",
    id: string,
    mock?: MockFollowContext,
  ): Promise<FollowSummary> => {
    if (realAuth)
      return deleteJson<FollowSummary>(`/api/${kind}s/${id}/follow`);
    const viewer = mock?.viewer ?? null;
    if (viewer) {
      const key = targetKey(kind, id);
      mockFollows.set(
        viewer,
        (mockFollows.get(viewer) ?? []).filter((k) => k !== key),
      );
    }
    return Promise.resolve(mockSummary(kind, id, viewer));
  },
  /** 팔로워(user·team 모두) */
  followers: (
    kind: "user" | "team",
    id: string,
    cursor?: string,
    mock?: MockFollowContext,
  ): Promise<FollowPage> =>
    realAuth
      ? getJson<FollowPage>(`/api/${kind}s/${id}/followers?${query(cursor)}`)
      : Promise.resolve(
          pageOf(
            followersOf(targetKey(kind, id))
              .reverse()
              .flatMap((who) => mock?.profile("user", who) ?? []),
            cursor,
          ),
        ),
  /** 개인 제작자가 팔로우하는 제작자·팀 */
  following: (
    id: string,
    cursor?: string,
    mock?: MockFollowContext,
  ): Promise<FollowPage> =>
    realAuth
      ? getJson<FollowPage>(`/api/users/${id}/following?${query(cursor)}`)
      : Promise.resolve(
          pageOf(
            [...(mockFollows.get(id) ?? [])].reverse().flatMap((key) => {
              const [kind, target] = key.split(":") as [
                "user" | "team",
                string,
              ];
              return mock?.profile(kind, target) ?? [];
            }),
            cursor,
          ),
        ),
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

const mockNews = new Set<string>();

/** 서비스별 새소식(제작 일지 신규 공개·버전 추가) 알림 받기 */
export const serviceNewsApi = {
  status: (sid: string): Promise<{ subscribed: boolean }> =>
    realAuth
      ? getJson<{ subscribed: boolean }>(
          `/api/services/${sid}/news-subscription`,
        )
      : Promise.resolve({ subscribed: mockNews.has(sid) }),
  subscribe: (sid: string): Promise<{ subscribed: boolean }> => {
    if (realAuth)
      return putJson<{ subscribed: boolean }>(
        `/api/services/${sid}/news-subscription`,
      );
    mockNews.add(sid);
    return Promise.resolve({ subscribed: true });
  },
  unsubscribe: (sid: string): Promise<{ subscribed: boolean }> => {
    if (realAuth)
      return deleteJson<{ subscribed: boolean }>(
        `/api/services/${sid}/news-subscription`,
      );
    mockNews.delete(sid);
    return Promise.resolve({ subscribed: false });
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
