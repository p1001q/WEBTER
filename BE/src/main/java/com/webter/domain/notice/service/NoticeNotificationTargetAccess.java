package com.webter.domain.notice.service;

import com.webter.domain.notification.entity.Notification;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationTargetAccess;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 공지 알림을 눌렀을 때의 최신 접근 검증. 공지가 지금도 있을 때만 열린다(삭제된 공지는 접근 불가).
 * 필수 운영 안내(OPERATION_NOTICE)는 공지가 아닌 개별 안내(제재·운영 처리)도 담으므로, 공지를 가리키지 않는 알림은
 * 본인에게 온 안내로 보고 접근을 허용한다.
 */
@Component
@RequiredArgsConstructor
public class NoticeNotificationTargetAccess implements NotificationTargetAccess {

	private final JdbcClient jdbc;

	@Override
	public boolean supports(NotificationType type) {
		return type == NotificationType.NOTICE_GENERAL || type == NotificationType.OPERATION_NOTICE;
	}

	@Override
	public boolean canAccess(Notification n, UUID viewerId) {
		boolean noticeTarget = "NOTICE".equals(n.getTargetKind());
		if (!noticeTarget) {
			return n.getType() == NotificationType.OPERATION_NOTICE;
		}
		Long id = n.getTargetRefId();
		return id != null && jdbc.sql("SELECT EXISTS (SELECT 1 FROM notices WHERE notice_id = :n)")
			.param("n", id)
			.query(Boolean.class)
			.single();
	}

}
