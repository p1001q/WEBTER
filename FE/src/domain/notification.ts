import type { Notification } from "@/api/types";
import { ROLE_LABEL } from "@/domain/team";
import type { RouteName, RouteParams } from "@/lib/routes";

const TARGET_LABEL = {
  SERVICE: "서비스",
  REVIEW: "리뷰",
  REVIEW_REPLY: "제작자 답변",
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
  const collection = n.collection?.title ?? "삭제된 컬렉션";
  switch (n.kind) {
    case "review":
      return `${actor} 님이 내 서비스 ${service}에 리뷰를 남겼어요.`;
    case "comment":
      return `${actor} 님이 내 서비스 ${service}에 댓글을 남겼어요.`;
    case "reply":
      return `${actor} 님이 ${service}의 내 댓글에 답글을 남겼어요.`;
    case "maker-reply":
      return `${actor} 님이 ${service}의 내 리뷰에 제작자 답변을 남겼어요.`;
    case "hidden":
      return `${service}이(가) 신고가 쌓여 임시 비공개되었어요. 운영진이 검토하고 있어요.`;
    case "unhidden":
      return `${service}의 임시 비공개가 해제되었어요.`;
    case "blocked":
      return `${service}이(가) 운영 검토 결과 비공개 처리되었어요.`;
    case "content-hidden":
      return `내 ${n.targetKind && n.targetKind in TARGET_LABEL ? TARGET_LABEL[n.targetKind as keyof typeof TARGET_LABEL] : TARGET_LABEL.SERVICE}이(가) 신고가 쌓여 임시 비공개되었어요. 운영진이 검토하고 있어요.`;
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
      return `${team} 팀에 서비스와 컬렉션이 없어 곧 자동으로 삭제돼요. 유지하려면 팀 관리에서 유지를 요청해 주세요.`;
    case "collection-hidden":
      return `컬렉션 ${collection}이(가) 운영 검토로 임시 비공개되었어요.`;
    case "collection-unhidden":
      return `컬렉션 ${collection}의 임시 비공개가 해제되었어요.`;
    case "follow-service":
      return n.team
        ? `팔로우한 ${team} 팀이 새 서비스 ${service}을(를) 공개했어요.`
        : `팔로우한 ${actor} 님이 새 서비스 ${service}을(를) 공개했어요.`;
    case "new-follower":
      return `${actor} 님이 나를 팔로우했어요.`;
    case "service-news":
      return n.targetKind === "VERSION"
        ? `구독한 서비스 ${service}에 새 버전이 추가됐어요${n.title ? `: ${n.title}` : "."}`
        : `구독한 서비스 ${service}에 새 제작 일지가 공개됐어요${n.title ? `: ${n.title}` : "."}`;
    case "redeploy-request":
      return n.team
        ? `${team} 팀의 운영 중지 서비스 ${service}에 다시 쓰고 싶다는 요청이 들어왔어요.`
        : `운영 중지된 내 서비스 ${service}에 다시 쓰고 싶다는 요청이 들어왔어요.`;
    case "redeploy-done":
      return `요청한 서비스 ${service}의 운영이 다시 시작됐어요.`;
    case "community-launch":
      return n.title
        ? `소통터에 새 서비스가 출시됐어요: ${n.title}`
        : "소통터에 새 서비스가 출시됐어요.";
    case "post-opinion":
      return n.title
        ? `내 게시글 ${n.title}에 새 의견이 달렸어요.`
        : "내 게시글에 새 의견이 달렸어요.";
    case "suggestion-status":
      return n.title
        ? `건의 ${n.title}의 처리 상태가 바뀌었어요.`
        : "건의의 처리 상태가 바뀌었어요.";
    case "notice":
      return n.title ? `공지: ${n.title}` : "새 공지가 있어요.";
    case "account-security":
      return "계정 보안 안내가 있어요.";
    case "inquiry-answer":
      return "문의에 답변이 등록됐어요.";
    case "operation-notice":
      return n.title ? `운영 안내: ${n.title}` : "운영 안내가 있어요.";
  }
}

/** 눌렀을 때 서버가 접근 가능 여부를 최신 상태로 다시 확인하는 알림 종류(대상이 비공개·삭제·권한 변경될 수 있다) */
export const ACCESS_CHECKED_KINDS: ReadonlySet<Notification["kind"]> = new Set([
  "follow-service",
  "service-news",
  "new-follower",
  "redeploy-request",
  "redeploy-done",
  "community-launch",
  "post-opinion",
  "suggestion-status",
  "notice",
  "operation-notice",
]);

/** 알림을 누르면 이동할 화면 */
export function notificationTarget(n: Notification): {
  to: RouteName;
  params: RouteParams;
} {
  switch (n.kind) {
    case "review":
    case "maker-reply":
      return {
        to: "detail",
        params: {
          id: n.sid,
          tab: "reviews",
          focus: n.reviewId ? `review-${n.reviewId}` : undefined,
        },
      };
    case "comment":
    case "reply":
      return {
        to: "detail",
        params: {
          id: n.sid,
          tab: "comments",
          focus: n.commentId ? `comment-${n.commentId}` : undefined,
        },
      };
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
    case "follow-service":
    case "redeploy-done":
      return { to: "detail", params: { id: n.sid } };
    case "new-follower":
      return n.actor
        ? { to: "profile", params: { id: n.actor } }
        : { to: "notifications", params: {} };
    case "service-news":
      return {
        to: "detail",
        params: {
          id: n.sid,
          tab: n.targetKind === "VERSION" ? undefined : "reflections",
        },
      };
    case "redeploy-request":
      return { to: "manage", params: {} };
    // 소통터 글·건의로 이동한다. 대상 ID가 없으면 소통터 목록으로 간다
    case "community-launch":
    case "post-opinion":
    case "suggestion-status":
      return n.refId
        ? { to: "communityPost", params: { id: n.refId } }
        : { to: "community", params: {} };
    case "inquiry-answer":
      return n.refId
        ? { to: "supportDetail", params: { id: n.refId } }
        : { to: "support", params: {} };
    // 공지를 가리키는 알림은 공지 상세로 간다(삭제된 공지는 눌렀을 때 서버가 접근 불가로 답한다)
    case "notice":
      return n.refId
        ? { to: "noticeDetail", params: { id: n.refId } }
        : { to: "notices", params: {} };
    // 필수 운영 안내는 공지일 때만 공지 상세로 가고, 제재·운영 처리 안내는 알림함에 머문다
    case "operation-notice":
      return n.targetKind === "NOTICE" && n.refId
        ? { to: "noticeDetail", params: { id: n.refId } }
        : { to: "notifications", params: {} };
    case "account-security":
      return { to: "notifications", params: {} };
  }
}
