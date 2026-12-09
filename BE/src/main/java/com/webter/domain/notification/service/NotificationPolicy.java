package com.webter.domain.notification.service;

import com.webter.domain.notification.entity.NotificationType;
import java.util.EnumSet;
import java.util.Set;

/**
 * 알림 종류의 선택형/필수 구분(정책 Q101·Q102·Q355).
 * 선택형 9종은 회원이 종류별로 끌 수 있고 기본값은 켜짐이다. 그 밖의 종류(계정 보안·신고/제재·비공개 문의 답변·필수 운영 안내와
 * 기존 리뷰·댓글·팀 알림)는 수신 설정의 영향을 받지 않는다.
 */
public final class NotificationPolicy {

	/** 수신 설정으로 끌 수 있는 선택형 8종. 화면 표시 순서이기도 하다. */
	public static final Set<NotificationType> OPTIONAL = EnumSet.of(NotificationType.FOLLOWED_MAKER_SERVICE,
			NotificationType.COMMUNITY_LAUNCH, NotificationType.REDEPLOY_REQUESTED, NotificationType.REDEPLOY_COMPLETED,
			NotificationType.POST_NEW_OPINION, NotificationType.SUGGESTION_STATUS, NotificationType.NOTICE_GENERAL,
			NotificationType.SERVICE_NEWS, NotificationType.NEW_FOLLOWER);

	/** 설정 화면에 안내만 하는 필수 신규 3종(끌 수 없다). */
	public static final Set<NotificationType> REQUIRED = EnumSet.of(NotificationType.ACCOUNT_SECURITY,
			NotificationType.INQUIRY_ANSWER, NotificationType.OPERATION_NOTICE);

	private NotificationPolicy() {
	}

	public static boolean isOptional(NotificationType type) {
		return OPTIONAL.contains(type);
	}

	/** 제재 상태 회원에게도 보내야 하는 필수 알림인지(제재 안내·문의 답변·보안·운영 안내). */
	public static boolean reachesSuspended(NotificationType type) {
		return !isOptional(type);
	}

}
