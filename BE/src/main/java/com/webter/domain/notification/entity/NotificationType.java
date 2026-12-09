package com.webter.domain.notification.entity;

/**
 * 알림 종류. 정책서 6.5의 9종과 팀 초대 흐름이다.
 * REVIEW_CREATED~REVIEW_REPLY는 리뷰·댓글 쪽에서, TEAM_*는 팀 쪽에서, 나머지는 신고·운영 처리에서 만든다.
 */
public enum NotificationType {
	/** 내 서비스에 리뷰 */
	REVIEW_CREATED,
	/** 내 서비스에 댓글 */
	COMMENT_CREATED,
	/** 내 댓글에 답글 */
	COMMENT_REPLY,
	/** 내 리뷰에 제작자 답변 */
	REVIEW_REPLY,
	/** 팀원 초대를 받음 */
	TEAM_INVITATION,
	/** 내가 보낸 초대를 수락함 */
	TEAM_INVITATION_ACCEPTED,
	/** 내가 보낸 초대를 거절함 */
	TEAM_INVITATION_DECLINED,
	/** 팀에서 내 역할이 바뀜 */
	TEAM_ROLE_CHANGED,
	/** 팀에서 제거됨 */
	TEAM_REMOVED,
	/** 소속 팀이 삭제됨 */
	TEAM_DELETED,
	/** 빈 팀 삭제 예정(소유자에게) */
	TEAM_EMPTY_WARNING,
	/** 내 컬렉션 운영진 임시 비공개 */
	COLLECTION_HIDDEN,
	/** 내 컬렉션 임시 비공개 해제 */
	COLLECTION_UNHIDDEN,
	/** 서비스 임시 비공개 */
	SERVICE_HIDDEN,
	/** 서비스 임시 비공개 해제 */
	SERVICE_UNHIDDEN,
	/** 서비스 최종 비공개 조치 */
	SERVICE_BLOCKED,
	/** 내 리뷰·댓글·답글·프로필 임시 비공개 */
	CONTENT_HIDDEN,
	/** 서비스 등록 제한과 사유 안내 */
	REGISTRATION_RESTRICTED,

	// ---- 아래는 P1에서 append-only로 추가한 종류다. 선택형/필수 구분은 NotificationPolicy를 본다. ----

	/** [선택] 팔로우한 제작자(개인·팀)가 새 서비스를 처음 공개함 */
	FOLLOWED_MAKER_SERVICE,
	/** [선택] 소통터 출시 알림(발행은 소통터 기능이 NotificationDispatcher로 한다) */
	COMMUNITY_LAUNCH,
	/** [선택] 내 서비스(팀이면 소유자·관리자)의 운영 중지 기간에 첫 재배포 요청이 들어옴 */
	REDEPLOY_REQUESTED,
	/** [선택] 내가 요청한 서비스의 운영이 재개됨 */
	REDEPLOY_COMPLETED,
	/** [선택] 내 소통터 게시글에 새 의견이 달림(발행은 소통터 기능) */
	POST_NEW_OPINION,
	/** [선택] 내가 낸 To.웹터의 처리 상태가 바뀜(발행은 건의 기능) */
	SUGGESTION_STATUS,
	/** [선택] 일반 공지(발행은 공지 기능) */
	NOTICE_GENERAL,
	/** [선택] 구독한 서비스의 제작 일지 신규 공개·버전 추가(발행은 서비스 새소식 기능). 대상 구분은 target_kind REFLECTION·VERSION */
	SERVICE_NEWS,
	/** [선택] 누가 나를 팔로우함(행위자는 팔로우한 회원). 같은 회원이 해제 후 다시 팔로우해도 다시 알리지 않는다 */
	NEW_FOLLOWER,
	/** [필수] 계정 보안 안내 */
	ACCOUNT_SECURITY,
	/** [필수] 비공개 문의에 대한 답변 */
	INQUIRY_ANSWER,
	/** [필수] 필수 운영 안내 */
	OPERATION_NOTICE
}
