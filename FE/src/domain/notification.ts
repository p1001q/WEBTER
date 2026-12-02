import type { Notification } from "@/api/types";
import { ROLE_LABEL } from "@/domain/team";
import type { RouteName, RouteParams } from "@/lib/routes";

const TARGET_LABEL = {
  SERVICE: "서비스",
  REVIEW: "리뷰",
  REVIEW_REPLY: "제작자 답글",
  COMMENT: "댓글",
  PROFILE: "프로필",
} as const;

/** 알림 문구. 이름은 (닉네임, 서비스 이름) 순서로 받는다 */
export function notificationText(
  n: Notification,
  actor: string,
  service: string,
): string {
  const team = n.team?.name ?? "삭제된 팀";
  const collection = n.collection?.title ?? "삭제된 모음터";
  switch (n.kind) {
    case "review":
      return `${actor} 님이 내 서비스 ${service}에 리뷰를 남겼어요.`;
    case "comment":
      return `${actor} 님이 내 서비스 ${service}에 댓글을 남겼어요.`;
    case "reply":
      return `${actor} 님이 ${service}의 내 댓글에 답글을 남겼어요.`;
    case "maker-reply":
      return `${actor} 님이 ${service}의 내 리뷰에 제작자 답글을 남겼어요.`;
    case "hidden":
      return `${service}이(가) 신고가 쌓여 임시 비공개되었어요. 운영자가 검토하고 있어요.`;
    case "unhidden":
      return `${service}의 임시 비공개가 해제되었어요.`;
    case "blocked":
      return `${service}이(가) 운영 검토 결과 비공개 처리되었어요.`;
    case "content-hidden":
      return `내 ${TARGET_LABEL[n.targetKind ?? "SERVICE"]}이(가) 신고가 쌓여 임시 비공개되었어요. 운영자가 검토하고 있어요.`;
    case "restricted":
      return "서비스 등록이 제한되었어요. 사유를 확인해 주세요.";
    case "invite":
      return `${actor} 님이 ${team} 팀에 초대했어요.`;
    case "invite-accepted":
      return `${actor} 님이 ${team} 팀 초대를 수락했어요.`;
    case "invite-declined":
      return `${actor} 님이 ${team} 팀 초대를 거절했어요.`;
    case "team-role":
      return `${team} 팀에서 내 역할이 ${n.role ? ROLE_LABEL[n.role] : "변경"}(으)로 바뀌었어요.`;
    case "team-removed":
      return `${team} 팀에서 제외되었어요.`;
    case "team-deleted":
      return `${team} 팀이 삭제되었어요.`;
    case "team-empty":
      return `${team} 팀에 서비스와 모음터가 없어 곧 자동으로 삭제돼요. 유지하려면 팀 관리에서 유지를 요청해 주세요.`;
    case "collection-hidden":
      return `모음터 ${collection}이(가) 운영 검토로 임시 비공개되었어요.`;
    case "collection-unhidden":
      return `모음터 ${collection}의 임시 비공개가 해제되었어요.`;
  }
}

/** 알림을 누르면 이동할 화면 */
export function notificationTarget(n: Notification): {
  to: RouteName;
  params: RouteParams;
} {
  switch (n.kind) {
    case "review":
    case "maker-reply":
      return { to: "detail", params: { id: n.sid, tab: "reviews" } };
    case "comment":
    case "reply":
      return { to: "detail", params: { id: n.sid, tab: "comments" } };
    case "content-hidden":
      if (n.targetKind === "PROFILE") return { to: "mypage", params: {} };
      return {
        to: "detail",
        params: {
          id: n.sid,
          tab: n.targetKind === "COMMENT" ? "comments" : "reviews",
        },
      };
    case "restricted":
      return { to: "mypage", params: {} };
    case "hidden":
    case "unhidden":
    case "blocked":
      return { to: "manage", params: {} };
    case "invite":
      return { to: "notifications", params: {} };
    case "invite-accepted":
    case "invite-declined":
    case "team-role":
      return n.team
        ? { to: "team", params: { id: n.team.id } }
        : { to: "teams", params: {} };
    case "team-removed":
    case "team-deleted":
      return { to: "teams", params: {} };
    case "team-empty":
      return n.team
        ? { to: "teamManage", params: { id: n.team.id } }
        : { to: "teams", params: {} };
    case "collection-hidden":
    case "collection-unhidden":
      return n.collection
        ? { to: "collection", params: { id: n.collection.id } }
        : { to: "collections", params: {} };
  }
}
