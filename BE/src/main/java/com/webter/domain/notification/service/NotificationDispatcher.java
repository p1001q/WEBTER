package com.webter.domain.notification.service;

import com.webter.domain.notification.entity.NotificationType;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 신규 알림(선택형 7종·필수 3종)의 공통 발행 지점(AUD-08). 소통터·공지·건의 같은 후속 기능도 이것으로 발행한다.
 *
 * <ul>
 * <li>발송 시점의 최신 상태로 수신자를 거른다. 선택형은 해당 종류를 끈 회원과 제재 계정을 빼고, 필수 종류는 설정과
 * 제재 여부에 관계없이 보낸다. 행위자 본인에게는 보내지 않는다.</li>
 * <li>같은 종류·이벤트 키·수신자는 한 번만 저장된다(DB 고유 키 + ON CONFLICT DO NOTHING). 실패 뒤 같은 호출을 다시 해도
 * 중복되지 않고, 설정을 켜기 전 이벤트를 소급해서 보내지도 않는다(발송 시점에만 설정을 본다).</li>
 * <li>수신자가 많아도 500명씩 나눠 한 문장으로 저장한다. 호출한 쪽의 트랜잭션 안에서 저장하므로 본 작업이 실패하면
 * 알림도 남지 않는다.</li>
 * <li>호출하는 쪽은 수신자가 이 이벤트의 대상에 접근할 수 있는 사람인지(예: 비공개 서비스 완료 알림 제외)를 먼저
 * 걸러서 넘긴다. 알림을 눌렀을 때의 접근은 {@link NotificationTargetAccess}가 다시 검증한다.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class NotificationDispatcher {

	static final int CHUNK = 500;

	private static final int MAX_EVENT_KEY = 100;

	private final JdbcClient jdbc;

	/**
	 * 알림 한 이벤트의 내용. eventKey는 같은 사건을 가리키는 안정적인 문자열(예: "service:12", "post:7:opinion:30")이다.
	 * serviceId·teamId·refId는 알림이 가리키는 대상이며, 후속 기능은 targetKind(POST·NOTICE·SUGGESTION·INQUIRY·OPERATION·
	 * ACCOUNT 중 하나)와 refId·title을 쓴다.
	 */
	public record Event(NotificationType type, String eventKey, UUID actorId, Long serviceId, Long teamId,
			String teamName, String targetKind, Long refId, String title, String reason) {

		public static Event of(NotificationType type, String eventKey) {
			return new Event(type, eventKey, null, null, null, null, null, null, null, null);
		}

		public Event actor(UUID id) {
			return new Event(type, eventKey, id, serviceId, teamId, teamName, targetKind, refId, title, reason);
		}

		public Event service(Long id) {
			return new Event(type, eventKey, actorId, id, teamId, teamName, targetKind, refId, title, reason);
		}

		public Event team(Long id, String name) {
			return new Event(type, eventKey, actorId, serviceId, id, name, targetKind, refId, title, reason);
		}

		public Event target(String kind, Long id, String text) {
			return new Event(type, eventKey, actorId, serviceId, teamId, teamName, kind, id,
					text == null || text.length() <= 100 ? text : text.substring(0, 100), reason);
		}

		public Event reason(String text) {
			return new Event(type, eventKey, actorId, serviceId, teamId, teamName, targetKind, refId, title,
					text == null || text.length() <= 500 ? text : text.substring(0, 500));
		}

	}

	/**
	 * 수신자들에게 알림을 저장하고 새로 저장된 건수를 돌려준다. 이미 같은 이벤트로 저장된 수신자는 세지 않는다.
	 */
	@Transactional
	public int dispatch(Event event, Collection<UUID> recipients) {
		if (event == null || event.type() == null || event.eventKey() == null || event.eventKey().isBlank()
				|| event.eventKey().length() > MAX_EVENT_KEY) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (recipients == null || recipients.isEmpty()) {
			return 0;
		}
		Set<UUID> unique = new LinkedHashSet<>(recipients);
		unique.remove(event.actorId());
		unique.remove(null);
		List<UUID> all = new ArrayList<>(unique);
		int saved = 0;
		for (int from = 0; from < all.size(); from += CHUNK) {
			saved += insert(event, all.subList(from, Math.min(all.size(), from + CHUNK)));
		}
		return saved;
	}

	public int dispatch(Event event, UUID recipient) {
		return recipient == null ? 0 : dispatch(event, List.of(recipient));
	}

	private int insert(Event event, List<UUID> ids) {
		boolean optional = NotificationPolicy.isOptional(event.type());
		boolean skipSuspended = !NotificationPolicy.reachesSuspended(event.type());
		String sql = """
				INSERT INTO notifications (recipient_id, actor_id, notification_type, target_service_id, target_team_id,
				                           target_team_name, target_kind, target_ref_id, title, reason, dedupe_key)
				SELECT u.user_id, CAST(:actor AS uuid), CAST(:type AS varchar), CAST(:service AS bigint),
				       CAST(:team AS bigint), CAST(:teamName AS varchar), CAST(:kind AS varchar), CAST(:ref AS bigint),
				       CAST(:title AS varchar), CAST(:reason AS text), CAST(:type AS varchar) || ':' || CAST(:key AS varchar) || ':' || u.user_id
				FROM users u
				WHERE u.user_id IN (:ids)
				""" + (skipSuspended ? "  AND u.account_status <> 'SUSPENDED'\n" : "")
				+ (optional ? """
				  AND NOT EXISTS (SELECT 1 FROM notification_preferences p
				                  WHERE p.user_id = u.user_id AND p.notification_type = CAST(:type AS varchar) AND NOT p.enabled)
				""" : "") + """
				ON CONFLICT (dedupe_key) WHERE dedupe_key IS NOT NULL DO NOTHING""";
		return jdbc.sql(sql)
			.param("actor", event.actorId())
			.param("type", event.type().name())
			.param("service", event.serviceId())
			.param("team", event.teamId())
			.param("teamName", event.teamName())
			.param("kind", event.targetKind())
			.param("ref", event.refId())
			.param("title", event.title())
			.param("reason", event.reason())
			.param("key", event.eventKey())
			.param("ids", ids)
			.update();
	}

}
