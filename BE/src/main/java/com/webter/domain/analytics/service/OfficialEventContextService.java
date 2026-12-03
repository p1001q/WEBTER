package com.webter.domain.analytics.service;

import com.webter.domain.stats.entity.EventType;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공식 VIEW/LAUNCH 기록(service_events)에 분석 세션·이용 위치를 연결한다(AUD-01).
 * 공식 횟수는 service_events만 센다. 이 연결은 공식 집계에 포함된 건에만, 서버가 선택 동의·세션을 확인한 경우에만 남기므로
 * 공식 집계·인기 점수에 이중 가산되지 않고, 연결이 없는 공식 이벤트는 "미확인(동의 없음)"으로 남는다.
 * 이용 경로는 서버가 판정한다: 상세에서 클릭 또는 같은 세션에서 같은 서비스 상세를 방문한 뒤의 카드 클릭은 VIA_DETAIL,
 * 상세 방문 없이 카드에서 바로 클릭은 CARD_DIRECT, 그 밖의 알려진 위치는 OTHER, 위치를 모르면 UNKNOWN.
 */
@Service
@RequiredArgsConstructor
public class OfficialEventContextService {

	static final Set<String> PLACEMENTS = Set.of("card", "detail", "other");

	/** 요청이 보낸 분석 세션과 클릭 위치. 보낸 것 자체가 문서 내 명시 동의 표시다. */
	public record Context(String sessionId, String visitorKey, String placement) {
	}

	private final JdbcClient jdbc;
	private final AnalyticsConsentGate gate;

	/** 연결 결과 상태(ok 또는 게이트 거부 사유, none이면 연결 정보를 보내지 않음)를 돌려준다. */
	@Transactional
	public String attach(long serviceEventId, long serviceId, EventType type, UUID viewer, Instant at, Context ctx) {
		if (ctx == null || ctx.sessionId() == null) {
			return "none";
		}
		var verdict = gate.check(viewer, ctx.sessionId(), true);
		if (verdict != AnalyticsConsentGate.Verdict.OK) {
			return verdict.code();
		}
		String visitor = AnalyticsConsentGate.uuid(ctx.visitorKey()) ? ctx.visitorKey() : null;
		// 같은 세션·서비스의 동시 요청에서 최초 유효 클릭이 하나만 되도록 직렬화한다
		jdbc.sql("SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:k, 0))) t")
			.param("k", "ctx:" + ctx.sessionId() + ":" + serviceId)
			.query(Long.class)
			.single();
		jdbc.sql("INSERT INTO analytics_coverage_days (day) VALUES (:d) ON CONFLICT (day) DO NOTHING")
			.param("d", java.sql.Date.valueOf(java.time.LocalDate.now(AnalyticsJobs.KST)))
			.update();
		String entry = jdbc.sql("SELECT entry_source FROM analytics_events WHERE session_id = :s ORDER BY occurred_at LIMIT 1")
			.param("s", ctx.sessionId())
			.query(String.class)
			.optional()
			.orElse("unknown");
		String placement = ctx.placement() != null && PLACEMENTS.contains(ctx.placement()) ? ctx.placement() : null;
		Boolean prior = null;
		String path = null;
		boolean first = false;
		if (type == EventType.LAUNCH) {
			prior = jdbc.sql("""
					SELECT EXISTS (SELECT 1 FROM service_event_contexts WHERE session_id = :s AND service_id = :sv
					               AND event_type = 'VIEW' AND service_event_id < :id)""")
				.param("s", ctx.sessionId())
				.param("sv", serviceId)
				.param("id", serviceEventId)
				.query(Boolean.class)
				.single();
			path = path(placement, prior);
			first = !jdbc.sql("""
					SELECT EXISTS (SELECT 1 FROM service_event_contexts WHERE session_id = :s AND service_id = :sv
					               AND event_type = 'LAUNCH')""")
				.param("s", ctx.sessionId())
				.param("sv", serviceId)
				.query(Boolean.class)
				.single();
		}
		jdbc.sql("""
				INSERT INTO service_event_contexts (service_event_id, service_id, event_type, occurred_at, session_id, visitor_key,
				  user_id, entry_source, click_placement, prior_detail_visit, usage_path, first_valid_in_session)
				VALUES (:id, :sv, :type, :at, :s, :vk, :u, :entry, :placement, :prior, :path, :first)""")
			.param("id", serviceEventId)
			.param("sv", serviceId)
			.param("type", type.name())
			.param("at", Timestamp.from(at))
			.param("s", ctx.sessionId())
			.param("vk", visitor)
			.param("u", viewer)
			.param("entry", entry)
			.param("placement", type == EventType.LAUNCH ? placement : null)
			.param("prior", prior)
			.param("path", path)
			.param("first", first)
			.update();
		return "ok";
	}

	static String path(String placement, boolean priorDetailVisit) {
		if (placement == null) {
			return "UNKNOWN";
		}
		return switch (placement) {
			case "detail" -> "VIA_DETAIL";
			case "card" -> priorDetailVisit ? "VIA_DETAIL" : "CARD_DIRECT";
			default -> "OTHER";
		};
	}

}
