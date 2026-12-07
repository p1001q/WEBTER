package com.webter.domain.follow.service;

import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.domain.webservice.entity.WebService;
import com.webter.global.entity.VisibilityStatus;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 팔로우한 제작자의 신규 서비스 알림(정책 Q082~084). 서비스가 처음 공개될 때 한 번만 보낸다. 개인 명의 서비스는 소유자의
 * 팔로워에게, 팀 명의 서비스는 그 팀의 팔로워에게 간다. 정보 수정·버전·일지·재공개에서는 호출하지 않고, 이미 등록된 서비스에
 * 대해 새 팔로우가 생겨도 소급해서 보내지 않는다. 팔로워가 많아도 500명씩 나눠 저장하며 같은 서비스·수신자는 한 번만
 * 저장되므로 다시 호출해도 중복되지 않는다.
 */
@Component
@RequiredArgsConstructor
public class FollowNotifier {

	private static final int CHUNK = 500;

	private final JdbcClient jdbc;

	private final NotificationDispatcher dispatcher;

	/** 새로 등록되어 공개된 서비스의 팔로워에게 알린다. 호출한 쪽의 트랜잭션 안에서 저장한다. */
	public int serviceFirstPublished(WebService service) {
		if (service.getVisibilityStatus() != VisibilityStatus.PUBLIC) {
			return 0;
		}
		boolean team = service.getTeamId() != null;
		if (!team && service.getOwner() == null) {
			return 0;
		}
		Event event = Event.of(NotificationType.FOLLOWED_MAKER_SERVICE, "service:" + service.getId())
			.service(service.getId());
		if (team) {
			String name = jdbc.sql("SELECT name FROM teams WHERE team_id = :t")
				.param("t", service.getTeamId())
				.query(String.class)
				.optional()
				.orElse(null);
			event = event.team(service.getTeamId(), name);
		}
		else {
			event = event.actor(service.getOwner().getId());
		}
		String sql = team ? """
				SELECT f.follow_id, f.follower_id FROM user_follows f
				WHERE f.target_team_id = :target AND f.follow_id > :after
				  AND NOT EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = :target AND m.user_id = f.follower_id)
				ORDER BY f.follow_id LIMIT :n""" : """
				SELECT f.follow_id, f.follower_id FROM user_follows f
				WHERE f.target_user_id = :target AND f.follow_id > :after
				ORDER BY f.follow_id LIMIT :n""";
		Object target = team ? (Object) service.getTeamId() : service.getOwner().getId();
		long after = 0;
		int saved = 0;
		while (true) {
			List<long[]> keys = new java.util.ArrayList<>();
			List<UUID> ids = new java.util.ArrayList<>();
			jdbc.sql(sql).param("target", target).param("after", after).param("n", CHUNK).query((rs, i) -> {
				keys.add(new long[] { rs.getLong(1) });
				ids.add(rs.getObject(2, UUID.class));
				return null;
			}).list();
			if (ids.isEmpty()) {
				return saved;
			}
			saved += dispatcher.dispatch(event, ids);
			after = keys.getLast()[0];
			if (ids.size() < CHUNK) {
				return saved;
			}
		}
	}

}
