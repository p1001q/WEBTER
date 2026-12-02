package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsTargets.Type;
import com.webter.domain.stats.service.ClientIpHmac;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모음터에서 포함 서비스 상세로 이동한 횟수(Q70 인기 점수의 이동 항목)를 센다.
 * 공식 기본 집계라 지속 방문자 식별값을 쓰지 않는다. 회원 UUID 또는 IP HMAC만 어뷰징 판단용으로 90일 보관한다.
 * 제작자·소속 팀원의 이동은 기록만 하고 점수에서 제외한다. 같은 주체가 한 모음터에서 1분에 10회를 넘기면 제외한다.
 */
@Service
@RequiredArgsConstructor
public class CollectionClickService {

	static final int PER_MINUTE_LIMIT = 10;
	/** 같은 주체가 같은 모음터의 같은 서비스로 1시간에 인정받는 이동 수 */
	static final int PER_SERVICE_HOUR_LIMIT = 20;

	private final JdbcClient jdbc;
	private final AnalyticsTargets targets;
	private final ClientIpHmac ipHmac;

	@Transactional
	public void record(long collectionId, long serviceId, UUID viewer, String remoteAddress) {
		if (!targets.isPublic(Type.COLLECTION, Long.toString(collectionId))) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		boolean visibleItem = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM collection_items i JOIN services s ON s.service_id = i.service_id
				               WHERE i.collection_id = :c AND i.service_id = :s AND s.visibility_status = 'PUBLIC')""")
			.param("c", collectionId)
			.param("s", serviceId)
			.query(Boolean.class)
			.single();
		if (!visibleItem) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		String actor = viewer != null ? "user:" + viewer : "ip:" + ipHmac.hash(remoteAddress);
		String reason = null;
		if (targets.isMaker(Type.COLLECTION, Long.toString(collectionId), viewer)) {
			reason = "MAKER";
		}
		else {
			// 같은 주체의 동시 요청이 한도를 함께 통과하지 않도록 (모음터, 주체) 단위로 직렬화한다
			jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:k, 0))").param("k", collectionId + "|" + actor).query().listOfRows();
			long recent = jdbc.sql("""
					SELECT count(*) FROM collection_service_clicks
					WHERE collection_id = :c AND actor_key = :a AND created_at > :since""")
				.param("c", collectionId)
				.param("a", actor)
				.param("since", java.sql.Timestamp.from(Instant.now().minusSeconds(60)))
				.query(Long.class)
				.single();
			long hour = jdbc.sql("""
					SELECT count(*) FROM collection_service_clicks
					WHERE collection_id = :c AND actor_key = :a AND service_id = :s AND counted AND created_at > :since""")
				.param("c", collectionId)
				.param("a", actor)
				.param("s", serviceId)
				.param("since", java.sql.Timestamp.from(Instant.now().minusSeconds(3600)))
				.query(Long.class)
				.single();
			if (recent >= PER_MINUTE_LIMIT || hour >= PER_SERVICE_HOUR_LIMIT) {
				// 한도를 넘은 요청은 점수에 넣지 않고 기록도 쌓지 않는다(폭주로 행이 늘어나지 않게)
				return;
			}
		}
		jdbc.sql("""
				INSERT INTO collection_service_clicks (collection_id, service_id, actor_key, counted, exclusion_reason)
				VALUES (:c, :s, :a, :counted, :reason)""")
			.param("c", collectionId)
			.param("s", serviceId)
			.param("a", actor)
			.param("counted", reason == null)
			.param("reason", reason)
			.update();
		if (reason == null) {
			jdbc.sql("UPDATE collections SET service_click_count = service_click_count + 1 WHERE collection_id = :c")
				.param("c", collectionId)
				.update();
		}
	}

}
