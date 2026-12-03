package com.webter.domain.community.service;

import com.webter.domain.notification.entity.Notification;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationTargetAccess;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 소통터 알림을 눌렀을 때의 최신 접근 검증. 출시 알림은 글이 지금 공개일 때, 새 의견·건의 상태 알림은 글 작성자 본인일 때만
 * 열린다. 글이 삭제·숨김 처리됐거나 수신자가 작성자가 아니면 접근 불가다.
 */
@Component
@RequiredArgsConstructor
public class CommunityNotificationTargetAccess implements NotificationTargetAccess {

	private final JdbcClient jdbc;

	@Override
	public boolean supports(NotificationType type) {
		return type == NotificationType.COMMUNITY_LAUNCH || type == NotificationType.POST_NEW_OPINION
				|| type == NotificationType.SUGGESTION_STATUS;
	}

	@Override
	public boolean canAccess(Notification n, UUID viewerId) {
		Long postId = n.getTargetRefId();
		if (postId == null) {
			return false;
		}
		if (n.getType() == NotificationType.COMMUNITY_LAUNCH) {
			return jdbc.sql("SELECT EXISTS (SELECT 1 FROM community_posts WHERE post_id = :p AND visibility_status = 'PUBLIC')")
				.param("p", postId)
				.query(Boolean.class)
				.single();
		}
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM community_posts WHERE post_id = :p AND author_id = :u)")
			.param("p", postId)
			.param("u", viewerId)
			.query(Boolean.class)
			.single();
	}

}
