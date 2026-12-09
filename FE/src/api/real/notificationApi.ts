import { deleteJson, getJson, postJson, putJson } from "../auth/http";
import type {
  InviteStatus,
  Notification,
  NotificationKind,
  User,
} from "../types";
import type { TeamRole } from "../teamTypes";
import { makerToUser, ymd } from "./serviceApi";

/** GET /api/notifications 의 한 건 */
interface BackendNotification {
  id: string;
  type: string;
  actor: { id: string; username: string; nickname: string } | null;
  serviceId: string | null;
  serviceName: string | null;
  reviewId: string | null;
  commentId: string | null;
  quote: string | null;
  targetKind: Notification["targetKind"] | null;
  /** 최종 비공개·등록 제한의 처리 사유 */
  reason: string | null;
  invitation: { id: string; status: InviteStatus } | null;
  team: { id: string; name: string; publicId: string | null } | null;
  role: TeamRole | null;
  collection: { id: string; title: string } | null;
  refId: string | null;
  title: string | null;
  read: boolean;
  createdAt: string;
}

interface CursorPage<T> {
  items: T[];
  nextCursor: string | null;
}

/** 서버 알림 종류를 화면 종류로 바꾼다. 운영 처리 알림은 모두 hidden 문구로 보여 준다 */
const KIND: Record<string, NotificationKind> = {
  REVIEW_CREATED: "review",
  COMMENT_CREATED: "comment",
  COMMENT_REPLY: "reply",
  REVIEW_REPLY: "maker-reply",
  TEAM_INVITATION: "invite",
  TEAM_INVITATION_ACCEPTED: "invite-accepted",
  TEAM_INVITATION_DECLINED: "invite-declined",
  TEAM_ROLE_CHANGED: "team-role",
  TEAM_REMOVED: "team-removed",
  TEAM_DELETED: "team-deleted",
  TEAM_EMPTY_WARNING: "team-empty",
  COLLECTION_HIDDEN: "collection-hidden",
  COLLECTION_UNHIDDEN: "collection-unhidden",
  SERVICE_HIDDEN: "hidden",
  SERVICE_UNHIDDEN: "unhidden",
  SERVICE_BLOCKED: "blocked",
  CONTENT_HIDDEN: "content-hidden",
  REGISTRATION_RESTRICTED: "restricted",
  FOLLOWED_MAKER_SERVICE: "follow-service",
  REDEPLOY_REQUESTED: "redeploy-request",
  REDEPLOY_COMPLETED: "redeploy-done",
  COMMUNITY_LAUNCH: "community-launch",
  POST_NEW_OPINION: "post-opinion",
  SUGGESTION_STATUS: "suggestion-status",
  NOTICE_GENERAL: "notice",
  SERVICE_NEWS: "service-news",
  NEW_FOLLOWER: "new-follower",
  ACCOUNT_SECURITY: "account-security",
  INQUIRY_ANSWER: "inquiry-answer",
  OPERATION_NOTICE: "operation-notice",
};

export interface MappedNotification {
  item: Notification;
  actor?: User;
}

export function mapNotification(b: BackendNotification): MappedNotification[] {
  const kind = KIND[b.type];
  // 아직 화면에 문구가 없는 종류는 건너뛴다
  if (!kind) return [];
  return [
    {
      item: {
        id: b.id,
        kind,
        actor: b.actor?.id,
        sid: b.serviceId ?? "",
        serviceName: b.serviceName ?? undefined,
        date: ymd(b.createdAt),
        createdAt: b.createdAt,
        read: b.read,
        reviewId: b.reviewId ?? undefined,
        commentId: b.commentId ?? undefined,
        // 처리 사유가 있는 알림(최종 비공개·등록 제한)은 사유를 인용문 자리에 보여 준다
        quote: b.quote ?? b.reason ?? undefined,
        targetKind: b.targetKind ?? undefined,
        invite: b.invitation ?? undefined,
        team: b.team ?? undefined,
        role: b.role ?? undefined,
        collection: b.collection ?? undefined,
        refId: b.refId ?? undefined,
        title: b.title ?? undefined,
      },
      actor: b.actor ? makerToUser(b.actor) : undefined,
    },
  ];
}

/** 알림 화면이 한 번에 받는 건수 */
const PAGE = 50;

export interface NotificationPage {
  items: MappedNotification[];
  nextCursor: string | null;
}

export const notificationApi = {
  /** 알림 한 페이지(최신순). cursor 가 없으면 처음, unread 이면 읽지 않은 알림만 */
  list: async (
    options: { cursor?: string | null; unread?: boolean } = {},
  ): Promise<NotificationPage> => {
    const q = new URLSearchParams({ limit: String(PAGE) });
    if (options.unread) q.set("unread", "true");
    if (options.cursor) q.set("cursor", options.cursor);
    const page = await getJson<CursorPage<BackendNotification>>(
      `/api/notifications?${q.toString()}`,
    );
    return {
      items: page.items.flatMap(mapNotification),
      nextCursor: page.nextCursor,
    };
  },
  /** 서버 기준 읽지 않은 알림 전체 개수 */
  unreadCount: async () =>
    (await getJson<{ count: number }>("/api/notifications/unread-count")).count,
  read: (id: string) => putJson<null>(`/api/notifications/${id}/read`),
  readAll: () => putJson<null>("/api/notifications/read-all"),
  remove: (id: string) => deleteJson<null>(`/api/notifications/${id}`),
  /** 지울 수 있는 알림을 모두 지운다(대기 중인 초대 알림은 남는다) */
  clear: () => deleteJson<null>("/api/notifications"),
  accept: (invitationId: string) =>
    postJson<{ id: string; teamId: string; status: InviteStatus }>(
      `/api/invitations/${invitationId}/accept`,
    ),
  decline: (invitationId: string) =>
    postJson<{ id: string; teamId: string; status: InviteStatus }>(
      `/api/invitations/${invitationId}/decline`,
    ),
};
