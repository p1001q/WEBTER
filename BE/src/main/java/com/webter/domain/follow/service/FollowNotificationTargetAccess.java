package com.webter.domain.follow.service;

import com.webter.domain.notification.entity.Notification;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationTargetAccess;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 새 팔로워 알림은 팔로우한 회원의 프로필이 지금 공개일 때만 열 수 있다. */
@Component
@RequiredArgsConstructor
public class FollowNotificationTargetAccess implements NotificationTargetAccess {

	private final JdbcClient jdbc;

	@Override
	public boolean supports(NotificationType type) {
		return type == NotificationType.NEW_FOLLOWER;
	}

	@Override
	public boolean canAccess(Notification n, UUID viewerId) {
		return n.getActor() != null && jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE user_id = :u AND visibility_status = 'PUBLIC')")
			.param("u", n.getActor().getId())
			.query(Boolean.class)
			.single();
	}

}
