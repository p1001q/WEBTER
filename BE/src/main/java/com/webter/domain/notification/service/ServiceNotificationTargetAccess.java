package com.webter.domain.notification.service;

import com.webter.domain.notification.entity.Notification;
import com.webter.domain.notification.entity.NotificationType;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 팔로우 신규 서비스·재배포 완료 알림은 서비스가 지금 공개 상태일 때만, 재배포 요청 알림은 지금 그 서비스의 제작자(개인
 * 소유자 또는 소유 팀 구성원)일 때만 열 수 있다.
 */
@Component
@RequiredArgsConstructor
public class ServiceNotificationTargetAccess implements NotificationTargetAccess {

	private final JdbcClient jdbc;

	@Override
	public boolean supports(NotificationType type) {
		return type == NotificationType.FOLLOWED_MAKER_SERVICE || type == NotificationType.REDEPLOY_COMPLETED
				|| type == NotificationType.REDEPLOY_REQUESTED || type == NotificationType.SERVICE_NEWS;
	}

	@Override
	public boolean canAccess(Notification n, UUID viewerId) {
		Long serviceId = n.getTargetServiceId();
		if (serviceId == null) {
			return false;
		}
		if (n.getType() == NotificationType.REDEPLOY_REQUESTED) {
			return jdbc.sql("""
					SELECT EXISTS (
					  SELECT 1 FROM services s
					  WHERE s.service_id = :s
					    AND ((s.team_id IS NULL AND s.owner_id = :u)
					      OR (s.team_id IS NOT NULL AND EXISTS (
					            SELECT 1 FROM team_members m WHERE m.team_id = s.team_id AND m.user_id = :u))))""")
				.param("s", serviceId)
				.param("u", viewerId)
				.query(Boolean.class)
				.single();
		}
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM services WHERE service_id = :s AND visibility_status = 'PUBLIC')")
			.param("s", serviceId)
			.query(Boolean.class)
			.single();
	}

}
