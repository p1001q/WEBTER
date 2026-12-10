package com.webter.domain.servicenews.service;

import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.domain.servicenews.dto.ServiceNewsStatus;
import com.webter.domain.servicenews.exception.ServiceNewsErrorCode;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 서비스별 새소식 알림. 회원이 공개 서비스를 구독하면 그 서비스의 제작 일지가 처음 공개될 때와 버전이 추가될 때 알린다.
 * 제작자 팔로우의 새 서비스 알림, 소통터 출시 알림과는 다른 종류(SERVICE_NEWS)이며 알림 설정에서 따로 끌 수 있다.
 * 같은 일지·버전은 한 번만 발송된다(이벤트 키 + 수신자 고유 키). 일지·버전을 다시 저장하거나 공개를 껐다 켜도 중복되지 않는다.
 */
@Service
@RequiredArgsConstructor
public class ServiceNewsService {

	private static final int CHUNK = 500;

	private final JdbcClient jdbc;

	private final NotificationDispatcher dispatcher;

	@Transactional(readOnly = true)
	public ServiceNewsStatus status(long serviceId, UUID viewer) {
		requirePublic(serviceId);
		return new ServiceNewsStatus(viewer != null && subscribed(serviceId, viewer));
	}

	/** 새소식 알림을 받는다. 이미 받고 있으면 그대로다. 내 서비스·소속 팀 서비스와 제재 계정은 설정할 수 없다. */
	@Transactional
	public ServiceNewsStatus subscribe(UUID me, long serviceId) {
		requireActive(me);
		requirePublic(serviceId);
		if (isMaker(serviceId, me)) {
			throw new BusinessException(ServiceNewsErrorCode.OWN_SERVICE);
		}
		jdbc.sql("""
				INSERT INTO service_news_subscriptions (user_id, service_id) VALUES (:u, :s)
				ON CONFLICT (user_id, service_id) DO NOTHING""").param("u", me).param("s", serviceId).update();
		return new ServiceNewsStatus(true);
	}

	/** 알림 받기를 해제한다. 받고 있지 않아도 오류 없이 같은 상태가 된다. 비공개가 된 서비스도 해제할 수 있다. */
	@Transactional
	public ServiceNewsStatus unsubscribe(UUID me, long serviceId) {
		if (me == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		jdbc.sql("DELETE FROM service_news_subscriptions WHERE user_id = :u AND service_id = :s")
			.param("u", me)
			.param("s", serviceId)
			.update();
		return new ServiceNewsStatus(false);
	}

	/**
	 * 제작 일지가 공개되었을 때 구독자에게 알린다(호출한 쪽의 트랜잭션 안에서 저장). 서비스가 지금 공개가 아니면 보내지 않는다.
	 * 일지 하나당 한 번만 저장되므로 공개 → 비공개 → 공개로 바꾸거나 본문을 고쳐도 다시 보내지 않는다.
	 */
	public int reflectionPublished(long serviceId, UUID reflectionId, String title, UUID authorId) {
		return notifySubscribers(serviceId, authorId,
				"reflection:" + reflectionId, "REFLECTION", null, title);
	}

	/** 새 버전 기록이 추가되었을 때 구독자에게 알린다. 기존 버전을 고치거나 목록을 다시 저장하는 것은 알리지 않는다. */
	public int versionAdded(long serviceId, long versionId, String version, String title, UUID authorId) {
		String text = (version + " " + title).strip();
		return notifySubscribers(serviceId, authorId, "version:" + versionId, "VERSION", versionId, text);
	}

	private int notifySubscribers(long serviceId, UUID actor, String key, String kind, Long refId, String title) {
		if (!isPublic(serviceId)) {
			return 0;
		}
		Event event = Event.of(NotificationType.SERVICE_NEWS, key)
			.service(serviceId)
			.target(kind, refId, title);
		if (actor != null) {
			event = event.actor(actor);
		}
		long after = 0;
		int saved = 0;
		while (true) {
			List<Long> cursors = new ArrayList<>();
			List<UUID> ids = new ArrayList<>();
			jdbc.sql("""
					SELECT subscription_id, user_id FROM service_news_subscriptions
					WHERE service_id = :s AND subscription_id > :after ORDER BY subscription_id LIMIT :n""")
				.param("s", serviceId)
				.param("after", after)
				.param("n", CHUNK)
				.query((rs, i) -> {
					cursors.add(rs.getLong(1));
					ids.add(rs.getObject(2, UUID.class));
					return null;
				})
				.list();
			if (ids.isEmpty()) {
				return saved;
			}
			// 구독 뒤에 제작자가 된 회원(팀 합류 등)에게는 보내지 않는다
			List<UUID> recipients = ids.stream().filter(u -> !isMaker(serviceId, u)).toList();
			saved += dispatcher.dispatch(event, recipients);
			after = cursors.getLast();
			if (ids.size() < CHUNK) {
				return saved;
			}
		}
	}

	private boolean subscribed(long serviceId, UUID user) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM service_news_subscriptions WHERE user_id = :u AND service_id = :s)")
			.param("u", user)
			.param("s", serviceId)
			.query(Boolean.class)
			.single();
	}

	private boolean isPublic(long serviceId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM services WHERE service_id = :s AND visibility_status = 'PUBLIC')")
			.param("s", serviceId)
			.query(Boolean.class)
			.single();
	}

	private void requirePublic(long serviceId) {
		if (!isPublic(serviceId)) {
			throw new BusinessException(ServiceNewsErrorCode.SERVICE_NOT_FOUND);
		}
	}

	/** 개인 서비스는 소유자, 팀 서비스는 소유 팀의 구성원 전체가 제작자다. */
	private boolean isMaker(long serviceId, UUID user) {
		return jdbc.sql("""
				SELECT EXISTS (
				  SELECT 1 FROM services s
				  WHERE s.service_id = :s
				    AND ((s.team_id IS NULL AND s.owner_id = :u)
				      OR (s.team_id IS NOT NULL AND EXISTS (
				            SELECT 1 FROM team_members m WHERE m.team_id = s.team_id AND m.user_id = :u))))""")
			.param("s", serviceId)
			.param("u", user)
			.query(Boolean.class)
			.single();
	}

	private void requireActive(UUID me) {
		if (me == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		String status = jdbc.sql("SELECT account_status FROM users WHERE user_id = :u")
			.param("u", me)
			.query(String.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
		if ("SUSPENDED".equals(status)) {
			throw new BusinessException(ServiceNewsErrorCode.RESTRICTED);
		}
	}

}
