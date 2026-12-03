package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsTargets.Type;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 서비스 분석 지표의 읽기 계약(AUD-01·02·05). 대시보드·PDF·CSV는 이 값을 그대로 쓴다.
 * 공식 지표(official)는 선택 동의와 무관한 전체 성과이고, 상세 지표(detail)는 선택 동의한 세션만의 값이다. 서로 섞어 계산하지 않는다.
 * 모든 상세 지표는 {status, value}로 돌려주며 value가 null이면 값이 없는 것이다(0은 실제 0건일 때만).
 *   READY 집계 완료 / AGGREGATING 집계 중(오늘 포함 또는 아직 집계되지 않은 날) / NOT_COLLECTED 수집하지 않은 기간 /
 *   PARTIAL 일부 날짜만 수집 / UNAVAILABLE 중복 제거가 불가능해 계산하지 않음.
 */
@Service
@RequiredArgsConstructor
public class AnalyticsMetricsService {

	static final int MAX_DAYS = 1830;

	public record Figure(String status, Long value, String reason) {
		static Figure of(String status, long value) {
			return new Figure(status, value, null);
		}
	}

	public record Rate(String status, Long numerator, Long denominator, Double rate) {
	}

	public record Coverage(String status, int days, int readyDays, int aggregatingDays, int notCollectedDays) {
	}

	/** 공식 누적: 선택 동의와 무관하게 service_events(집계 포함 건)에서 센 값. 원본 파기분은 롤업에서 더한다. */
	public record Official(long views, long launches) {
	}

	/**
	 * 상세 지표. 단위: 세션 수는 고유 세션, 쌍은 (세션, 서비스) 조합이다.
	 * uvMethod: EXACT(원본에서 중복 제거) 또는 FIXED_PERIOD(고정 기간 집계), 계산 불가면 value가 null이다.
	 */
	public record Detail(Figure detailVisitors, String uvMethod, Figure detailVisitSessions, Figure launchSessions,
			Figure observedLaunches, Map<String, Figure> firstValidLaunchPairsByPath, Rate cardDirectConversion,
			Rate viaDetailConversion, Rate launchObservedShare) {
	}

	public record Metrics(LocalDate from, LocalDate to, List<Long> serviceIds, Coverage coverage, Official official,
			Detail detail) {
	}

	private final JdbcClient jdbc;
	private final AnalyticsTargets targets;
	@Value("${app.analytics.enabled:false}")
	private boolean enabled;

	@Transactional(readOnly = true)
	public Metrics services(List<Long> serviceIds, LocalDate from, LocalDate to, UUID viewer) {
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		if (serviceIds == null || serviceIds.isEmpty() || serviceIds.size() > 100 || from == null || to == null
				|| to.isBefore(from) || to.isAfter(today) || from.plusDays(MAX_DAYS).isBefore(to)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		List<Long> ids = serviceIds.stream().distinct().sorted().toList();
		// 권한이 없거나 없는 서비스가 하나라도 있으면 존재 여부를 드러내지 않도록 같은 응답을 준다
		for (long id : ids) {
			if (!targets.canViewReport(Type.SERVICE, Long.toString(id), viewer)) {
				throw new BusinessException(CommonErrorCode.NOT_FOUND);
			}
		}
		Instant s = from.atStartOfDay(AnalyticsJobs.KST).toInstant();
		Instant e = to.plusDays(1).atStartOfDay(AnalyticsJobs.KST).toInstant();
		Coverage coverage = coverage(from, to, today);
		return new Metrics(from, to, ids, coverage, official(ids, from, to, s, e), detail(ids, from, to, s, e, coverage));
	}

	Coverage coverage(LocalDate from, LocalDate to, LocalDate today) {
		var row = jdbc.sql("""
				SELECT count(*) FILTER (WHERE c.day IS NOT NULL AND g::date < :today AND c.aggregated_at IS NOT NULL),
				       count(*) FILTER (WHERE c.day IS NOT NULL AND NOT (g::date < :today AND c.aggregated_at IS NOT NULL)),
				       count(*) FILTER (WHERE c.day IS NULL AND NOT (g::date = :today AND :enabled)),
				       count(*) FILTER (WHERE c.day IS NULL AND g::date = :today AND :enabled),
				       count(*)
				FROM generate_series(CAST(:f AS date), CAST(:t AS date), interval '1 day') g
				LEFT JOIN analytics_coverage_days c ON c.day = g::date""")
			.param("today", Date.valueOf(today))
			.param("enabled", enabled)
			.param("f", Date.valueOf(from))
			.param("t", Date.valueOf(to))
			.query((rs, i) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5) })
			.single();
		int ready = (int) row[0];
		int aggregating = (int) (row[1] + row[3]);
		int missing = (int) row[2];
		String status = missing == row[4] ? "NOT_COLLECTED" : missing > 0 ? "PARTIAL" : aggregating > 0 ? "AGGREGATING" : "READY";
		return new Coverage(status, (int) row[4], ready, aggregating, missing);
	}

	private Official official(List<Long> ids, LocalDate from, LocalDate to, Instant s, Instant e) {
		long[] counts = new long[2];
		String[] types = { "VIEW", "LAUNCH" };
		for (int i = 0; i < 2; i++) {
			counts[i] = jdbc.sql("""
					SELECT (SELECT count(*) FROM service_events WHERE service_id IN (:ids) AND event_type = :t AND is_counted
					                AND occurred_at >= :s AND occurred_at < :e)
					     + (SELECT coalesce(sum(d.counted_events), 0) FROM service_event_daily d
					        WHERE d.service_id IN (:ids) AND d.event_type = :t AND d.day BETWEEN :f AND :to
					          AND d.day < coalesce((SELECT min((occurred_at AT TIME ZONE 'Asia/Seoul')::date) FROM service_events x
					                                WHERE x.service_id = d.service_id), DATE '9999-12-31'))""")
				.param("ids", ids)
				.param("t", types[i])
				.param("s", Timestamp.from(s))
				.param("e", Timestamp.from(e))
				.param("f", Date.valueOf(from))
				.param("to", Date.valueOf(to))
				.query(Long.class)
				.single();
		}
		return new Official(counts[0], counts[1]);
	}

	private Detail detail(List<Long> ids, LocalDate from, LocalDate to, Instant s, Instant e, Coverage coverage) {
		String status = coverage.status();
		boolean none = status.equals("NOT_COLLECTED");
		if (none) {
			Figure nc = new Figure(status, null, "NOT_COLLECTED");
			Rate rnc = new Rate(status, null, null, null);
			return new Detail(nc, "NONE", nc, nc, nc, Map.of(), rnc, rnc, rnc);
		}
		Figure visitSessions = Figure.of(status, count("""
				SELECT count(DISTINCT session_id) FROM service_event_contexts
				WHERE event_type = 'VIEW' AND service_id IN (:ids) AND occurred_at >= :s AND occurred_at < :e""", ids, s, e));
		Figure launchSessions = Figure.of(status, count("""
				SELECT count(DISTINCT session_id) FROM service_event_contexts
				WHERE event_type = 'LAUNCH' AND service_id IN (:ids) AND occurred_at >= :s AND occurred_at < :e""", ids, s, e));
		long observed = count("""
				SELECT count(*) FROM service_event_contexts
				WHERE event_type = 'LAUNCH' AND service_id IN (:ids) AND occurred_at >= :s AND occurred_at < :e""", ids, s, e);
		Map<String, Figure> paths = new LinkedHashMap<>();
		for (String p : List.of("CARD_DIRECT", "VIA_DETAIL", "OTHER", "UNKNOWN")) {
			paths.put(p, Figure.of(status, 0));
		}
		jdbc.sql("""
				SELECT usage_path, count(*) FROM service_event_contexts
				WHERE first_valid_in_session AND service_id IN (:ids) AND occurred_at >= :s AND occurred_at < :e GROUP BY usage_path""")
			.param("ids", ids)
			.param("s", Timestamp.from(s))
			.param("e", Timestamp.from(e))
			.query((rs, i) -> {
				paths.put(rs.getString(1), Figure.of(status, rs.getLong(2)));
				return null;
			})
			.list();
		// 카드 직접 전환율: 분모는 카드 노출이 있었던 (세션, 서비스), 분자는 그 중 카드에서 바로 최초 유효 이용한 쌍
		long impressionPairs = count("""
				SELECT count(DISTINCT session_id || ':' || target_id) FROM analytics_events
				WHERE event_type = 'service_impression' AND NOT excluded AND target_type = 'SERVICE'
				  AND target_id IN (:idsText) AND occurred_at >= :s AND occurred_at < :e""", ids, s, e);
		long cardPairs = count("""
				SELECT count(*) FROM service_event_contexts c
				WHERE c.first_valid_in_session AND c.usage_path = 'CARD_DIRECT' AND c.service_id IN (:ids)
				  AND c.occurred_at >= :s AND c.occurred_at < :e
				  AND EXISTS (SELECT 1 FROM analytics_events i WHERE i.session_id = c.session_id AND i.target_type = 'SERVICE'
				              AND i.target_id = c.service_id::text AND i.event_type = 'service_impression' AND NOT i.excluded
				              AND i.occurred_at >= :s AND i.occurred_at < :e)""", ids, s, e);
		// 상세 경유 전환율(세션 전환율): 분모는 상세 방문이 있었던 (세션, 서비스), 분자는 그 중 상세 방문 뒤 최초 유효 이용한 쌍
		long visitPairs = count("""
				SELECT count(DISTINCT session_id || ':' || service_id) FROM service_event_contexts
				WHERE event_type = 'VIEW' AND service_id IN (:ids) AND occurred_at >= :s AND occurred_at < :e""", ids, s, e);
		long viaPairs = count("""
				SELECT count(*) FROM service_event_contexts c
				WHERE c.first_valid_in_session AND c.usage_path = 'VIA_DETAIL' AND c.prior_detail_visit AND c.service_id IN (:ids)
				  AND c.occurred_at >= :s AND c.occurred_at < :e
				  AND EXISTS (SELECT 1 FROM service_event_contexts v WHERE v.session_id = c.session_id AND v.service_id = c.service_id
				              AND v.event_type = 'VIEW' AND v.occurred_at >= :s AND v.occurred_at < :e)""", ids, s, e);
		long officialLaunches = official(ids, from, to, s, e).launches();
		Uv uv = uniqueVisitors(ids, from, to, s, e, status);
		return new Detail(uv.figure(), uv.method(), visitSessions, launchSessions,
				Figure.of(status, observed), paths, rate(status, cardPairs, impressionPairs),
				rate(status, viaPairs, visitPairs), rate(status, observed, officialLaunches));
	}

	private record Uv(Figure figure, String method) {
	}

	/**
	 * 중복 제거 순방문자. 원본 보관 범위 안이면 원본에서 직접 센다(여러 서비스도 중복 제거). 범위를 벗어나면 단일 서비스가
	 * 고정 기간(일·주·월·년) 하나와 정확히 일치할 때만 닫힌 고정 기간 집계를 쓰고, 그 밖에는 계산하지 않는다. 일별 값을 더하지 않는다.
	 */
	private Uv uniqueVisitors(List<Long> ids, LocalDate from, LocalDate to, Instant s, Instant e, String status) {
		LocalDate rawFloor = LocalDate.now(AnalyticsJobs.KST).minusMonths(13);
		if (from.isAfter(rawFloor)) {
			return new Uv(Figure.of(status, count("""
					SELECT count(DISTINCT actor) FROM analytics_facts
					WHERE metric = 'service_detail_visit' AND target_type = 'SERVICE' AND target_id IN (:idsText)
					  AND occurred_at >= :s AND occurred_at < :e""", ids, s, e)), "EXACT");
		}
		if (ids.size() == 1) {
			for (String type : new String[] { "DAY", "WEEK", "MONTH", "YEAR" }) {
				LocalDate start = AnalyticsJobs.periodStart(type, from);
				if (start.equals(from) && AnalyticsJobs.periodEnd(type, start).minusDays(1).equals(to)
						&& jdbc.sql("SELECT EXISTS (SELECT 1 FROM analytics_period_closed WHERE period_type = :t AND period_start = :p)")
							.param("t", type)
							.param("p", Date.valueOf(start))
							.query(Boolean.class)
							.single()) {
					long v = jdbc.sql("""
							SELECT coalesce(sum(visitors), 0) FROM analytics_period_uv
							WHERE period_type = :t AND period_start = :p AND target_type = 'SERVICE' AND target_id = :id
							  AND metric = 'service_detail_visit'""")
						.param("t", type)
						.param("p", Date.valueOf(start))
						.param("id", Long.toString(ids.get(0)))
						.query(Long.class)
						.single();
					return new Uv(Figure.of(status, v), "FIXED_PERIOD");
				}
			}
		}
		return new Uv(new Figure("UNAVAILABLE", null, "RAW_EXPIRED_NOT_FIXED_PERIOD"), "NONE");
	}

	private static Rate rate(String status, long numerator, long denominator) {
		return new Rate(status, numerator, denominator, denominator == 0 ? null : (double) numerator / denominator);
	}

	private long count(String sql, List<Long> ids, Instant s, Instant e) {
		return jdbc.sql(sql)
			.param("ids", ids)
			.param("idsText", ids.stream().map(String::valueOf).toList())
			.param("s", Timestamp.from(s))
			.param("e", Timestamp.from(e))
			.query(Long.class)
			.single();
	}

}
