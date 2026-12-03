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
			if (!targets.canViewDetailedReport(Type.SERVICE, Long.toString(id), viewer)) {
				throw new BusinessException(CommonErrorCode.NOT_FOUND);
			}
		}
		return compute(ids, from, to);
	}

	/**
	 * 권한 확인 없이 지표를 계산한다. 호출하는 쪽이 대상 서비스 열람 권한(개인 소유 여부 등)을 먼저 확인해야 한다.
	 * 대시보드·PDF·CSV가 같은 값을 쓰도록 하는 단일 계산 경로다.
	 */
	@Transactional(readOnly = true)
	public Metrics compute(List<Long> ids, LocalDate from, LocalDate to) {
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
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

	/** 기간 전체의 실제 모집단에서 중복 제거한 순방문자(월별 추이용). 일별 값을 합산하지 않는다. */
	Figure uniqueVisitorsFigure(List<Long> ids, LocalDate from, LocalDate to, String status) {
		return uniqueVisitors(ids, from, to, from.atStartOfDay(AnalyticsJobs.KST).toInstant(),
				to.plusDays(1).atStartOfDay(AnalyticsJobs.KST).toInstant(), status).figure();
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

	// ---------------------------------------------------------------------------------------------------------------
	// 제작자 대시보드용 확장 지표. 권한은 호출하는 쪽이 확인한다. 합산 가능한 값(공식 조회·클릭, 반응 수)과
	// 중복 제거가 필요한 값(순방문자·신규·재방문)은 서로 다른 경로로 계산하며 일별 값을 더해 만들지 않는다.
	// ---------------------------------------------------------------------------------------------------------------

	public record ReactionCount(long added, long cancelled) {
	}

	/** 반응 신규/취소 이력(공식 반응 수에 포함되는 건만). 현재 유효 반응 수가 아니라 기간 안의 신규·취소 횟수다. */
	public record Reactions(ReactionCount recommend, ReactionCount notRecommend, ReactionCount save, ReactionCount review) {
	}

	/** 카드 노출(동의 기반)과 상세 이동률. 분모는 노출이 있던 (세션, 서비스) 쌍, 분자는 그 중 노출 뒤 같은 세션에서 상세를 방문한 쌍. */
	public record Impressions(Figure impressionEvents, Rate detailTransition) {
	}

	public record Visitors(Figure total, Figure newVisitors, Figure returningVisitors) {
	}

	public record SourceRow(String source, String category, long events, long visitors) {
		SourceRow(String source, long events, long visitors) {
			this(source, SourceCatalog.category(source), events, visitors);
		}
	}

	/** 유입 분류(일반 검색·AI 검색·SNS 등)별 합계. 방문자 수는 분류 안에서 중복을 제거한 값이라 분류 간 합이 전체 순방문자와 같지 않다. */
	public record GroupRow(String category, long events, long visitors) {
	}

	/** 유입 경로별 상세 방문. 방문자 수는 경로 안에서 중복 제거한 값이라 경로 간 합이 전체 순방문자와 같지 않다. */
	public record Sources(String status, List<SourceRow> rows, List<GroupRow> groups) {
		public Sources(String status, List<SourceRow> rows) {
			this(status, rows, List.of());
		}
	}

	public record BucketRow(int key, long views, long launches) {
	}

	/** 요일(1=월~7=일, KST)·시간대(0~23, KST)별 공식 성과. hourlyPartial이면 원본 파기로 시간대 합이 전체보다 작을 수 있다. */
	public record Distribution(List<BucketRow> weekday, List<BucketRow> hourly, boolean hourlyPartial) {
	}

	public record Totals(long views, long launches, long recommend, long notRecommend, long save, long review) {
	}

	private static Timestamp startOf(LocalDate d) {
		return Timestamp.from(d.atStartOfDay(AnalyticsJobs.KST).toInstant());
	}

	private static Timestamp endOf(LocalDate d) {
		return Timestamp.from(d.plusDays(1).atStartOfDay(AnalyticsJobs.KST).toInstant());
	}

	private static List<String> text(List<Long> ids) {
		return ids.stream().map(String::valueOf).toList();
	}

	/** 일별(KST) 서비스별 공식 조회(0)·이용하기 클릭(1). 원본 파기분은 일별 롤업으로 보강한다. */
	@Transactional(readOnly = true)
	public Map<Long, Map<LocalDate, long[]>> officialDaily(List<Long> ids, LocalDate from, LocalDate to) {
		Map<Long, Map<LocalDate, long[]>> out = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT service_id, d, event_type, sum(n) FROM (
				  SELECT service_id, (occurred_at AT TIME ZONE 'Asia/Seoul')::date AS d, event_type, count(*) AS n
				  FROM service_events WHERE service_id IN (:ids) AND is_counted AND occurred_at >= :s AND occurred_at < :e
				  GROUP BY 1, 2, 3
				  UNION ALL
				  SELECT d.service_id, d.day, d.event_type, d.counted_events FROM service_event_daily d
				  WHERE d.service_id IN (:ids) AND d.day BETWEEN :f AND :to
				    AND d.day < coalesce((SELECT min((occurred_at AT TIME ZONE 'Asia/Seoul')::date) FROM service_events x
				                          WHERE x.service_id = d.service_id), DATE '9999-12-31')
				) u GROUP BY 1, 2, 3""")
			.param("ids", ids)
			.param("s", startOf(from))
			.param("e", endOf(to))
			.param("f", Date.valueOf(from))
			.param("to", Date.valueOf(to))
			.query((rs, i) -> {
				long[] v = out.computeIfAbsent(rs.getLong(1), k -> new LinkedHashMap<>())
					.computeIfAbsent(rs.getDate(2).toLocalDate(), k -> new long[2]);
				v["VIEW".equals(rs.getString(3)) ? 0 : 1] += rs.getLong(4);
				return null;
			})
			.list();
		return out;
	}

	private static int reactionIndex(String kind) {
		return switch (kind) {
			case "RECOMMEND" -> 0;
			case "NOT_RECOMMEND" -> 1;
			case "SAVE" -> 2;
			default -> 3;
		};
	}

	/** 일별(KST) 서비스별 신규 반응 수. 인덱스: 0 추천, 1 비추천, 2 저장, 3 리뷰. */
	@Transactional(readOnly = true)
	public Map<Long, Map<LocalDate, long[]>> reactionDaily(List<Long> ids, LocalDate from, LocalDate to) {
		Map<Long, Map<LocalDate, long[]>> out = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT service_id, (occurred_at AT TIME ZONE 'Asia/Seoul')::date, kind, count(*) FROM reaction_events
				WHERE service_id IN (:ids) AND official AND action = 'ADD' AND occurred_at >= :s AND occurred_at < :e
				GROUP BY 1, 2, 3""")
			.param("ids", ids)
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> {
				out.computeIfAbsent(rs.getLong(1), k -> new LinkedHashMap<>())
					.computeIfAbsent(rs.getDate(2).toLocalDate(), k -> new long[4])[reactionIndex(rs.getString(3))] += rs.getLong(4);
				return null;
			})
			.list();
		return out;
	}

	@Transactional(readOnly = true)
	public Reactions reactions(List<Long> ids, LocalDate from, LocalDate to) {
		long[][] c = new long[4][2];
		jdbc.sql("""
				SELECT kind, action, count(*) FROM reaction_events
				WHERE service_id IN (:ids) AND official AND occurred_at >= :s AND occurred_at < :e GROUP BY kind, action""")
			.param("ids", ids)
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> {
				c[reactionIndex(rs.getString(1))]["ADD".equals(rs.getString(2)) ? 0 : 1] += rs.getLong(3);
				return null;
			})
			.list();
		return new Reactions(new ReactionCount(c[0][0], c[0][1]), new ReactionCount(c[1][0], c[1][1]),
				new ReactionCount(c[2][0], c[2][1]), new ReactionCount(c[3][0], c[3][1]));
	}

	/** 버전 전후 비교 등에 쓰는 기간 합계(공식 조회·이용하기 클릭, 신규 반응). */
	@Transactional(readOnly = true)
	public Totals totals(List<Long> ids, LocalDate from, LocalDate to) {
		long views = 0;
		long launches = 0;
		for (var byDay : officialDaily(ids, from, to).values()) {
			for (long[] v : byDay.values()) {
				views += v[0];
				launches += v[1];
			}
		}
		Reactions r = reactions(ids, from, to);
		return new Totals(views, launches, r.recommend().added(), r.notRecommend().added(), r.save().added(),
				r.review().added());
	}

	@Transactional(readOnly = true)
	public Impressions impressions(List<Long> ids, LocalDate from, LocalDate to, Coverage coverage) {
		String status = coverage.status();
		if (status.equals("NOT_COLLECTED")) {
			return new Impressions(new Figure(status, null, "NOT_COLLECTED"), new Rate(status, null, null, null));
		}
		Instant s = from.atStartOfDay(AnalyticsJobs.KST).toInstant();
		Instant e = to.plusDays(1).atStartOfDay(AnalyticsJobs.KST).toInstant();
		long events = count("""
				SELECT count(*) FROM analytics_events
				WHERE event_type = 'service_impression' AND NOT excluded AND target_type = 'SERVICE'
				  AND target_id IN (:idsText) AND occurred_at >= :s AND occurred_at < :e""", ids, s, e);
		long pairs = count("""
				SELECT count(DISTINCT session_id || ':' || target_id) FROM analytics_events
				WHERE event_type = 'service_impression' AND NOT excluded AND target_type = 'SERVICE'
				  AND target_id IN (:idsText) AND occurred_at >= :s AND occurred_at < :e""", ids, s, e);
		long moved = count("""
				SELECT count(*) FROM (
				  SELECT session_id, target_id, min(occurred_at) AS first_at FROM analytics_events
				  WHERE event_type = 'service_impression' AND NOT excluded AND target_type = 'SERVICE'
				    AND target_id IN (:idsText) AND occurred_at >= :s AND occurred_at < :e GROUP BY session_id, target_id) i
				WHERE EXISTS (SELECT 1 FROM service_event_contexts v WHERE v.event_type = 'VIEW' AND v.session_id = i.session_id
				              AND v.service_id::text = i.target_id AND v.occurred_at >= i.first_at AND v.occurred_at < :e)""", ids, s, e);
		return new Impressions(Figure.of(status, events), rate(status, moved, pairs));
	}

	/**
	 * 순방문자(중복 제거)를 신규·재방문으로 나눈다. 신규는 기간 시작 전 같은 대상 상세 방문 기록이 없는 행위자, 재방문은 있는 행위자다.
	 * 행위자는 회원 ID, 방문자 키, 세션 ID 순으로 정한다. 원본 보관 범위를 넘는 기간은 이전 기록을 알 수 없어 계산하지 않는다.
	 */
	@Transactional(readOnly = true)
	public Visitors visitors(List<Long> ids, LocalDate from, LocalDate to, Metrics metrics) {
		Figure total = metrics.detail().detailVisitors();
		String status = metrics.coverage().status();
		if (status.equals("NOT_COLLECTED") || total.value() == null || !"EXACT".equals(metrics.detail().uvMethod())) {
			Figure none = new Figure(total.status(), null, total.reason() != null ? total.reason() : "NOT_COLLECTED");
			return new Visitors(total, none, none);
		}
		long[] r = jdbc.sql("""
				WITH cur AS (SELECT DISTINCT actor FROM analytics_facts
				             WHERE metric = 'service_detail_visit' AND target_type = 'SERVICE' AND target_id IN (:idsText)
				               AND occurred_at >= :s AND occurred_at < :e)
				SELECT count(*), count(*) FILTER (WHERE EXISTS (
				  SELECT 1 FROM analytics_facts p WHERE p.metric = 'service_detail_visit' AND p.target_type = 'SERVICE'
				    AND p.target_id IN (:idsText) AND p.actor = cur.actor AND p.occurred_at < :s)) FROM cur""")
			.param("idsText", text(ids))
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> new long[] { rs.getLong(1), rs.getLong(2) })
			.single();
		return new Visitors(total, Figure.of(status, r[0] - r[1]), Figure.of(status, r[1]));
	}

	@Transactional(readOnly = true)
	public Sources sources(List<Long> ids, LocalDate from, LocalDate to, Coverage coverage) {
		String status = coverage.status();
		if (status.equals("NOT_COLLECTED")) {
			return new Sources(status, List.of(), List.of());
		}
		var rows = jdbc.sql("""
				SELECT entry_source, count(*), count(DISTINCT actor) FROM analytics_facts
				WHERE metric = 'service_detail_visit' AND target_type = 'SERVICE' AND target_id IN (:idsText)
				  AND occurred_at >= :s AND occurred_at < :e GROUP BY entry_source ORDER BY 2 DESC, 1""")
			.param("idsText", text(ids))
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> new SourceRow(rs.getString(1), rs.getLong(2), rs.getLong(3)))
			.list();
		var groups = jdbc.sql("SELECT " + SourceCatalog.categorySql("entry_source") + " AS cat, count(*), count(DISTINCT actor)"
				+ " FROM analytics_facts WHERE metric = 'service_detail_visit' AND target_type = 'SERVICE' AND target_id IN (:idsText)"
				+ " AND occurred_at >= :s AND occurred_at < :e GROUP BY 1 ORDER BY 2 DESC, 1")
			.param("idsText", text(ids))
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> new GroupRow(rs.getString(1), rs.getLong(2), rs.getLong(3)))
			.list();
		return new Sources(status, rows, groups);
	}

	/** 일별 상태: 수집 기록이 없는 지난 날은 NOT_COLLECTED, 오늘이거나 아직 집계되지 않은 날은 AGGREGATING, 집계가 끝난 날은 READY. */
	@Transactional(readOnly = true)
	public Map<LocalDate, String> dayStatuses(LocalDate from, LocalDate to) {
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		Map<LocalDate, String> out = new LinkedHashMap<>();
		for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
			out.put(d, "NOT_COLLECTED");
		}
		jdbc.sql("SELECT day, aggregated_at IS NOT NULL FROM analytics_coverage_days WHERE day BETWEEN :f AND :t")
			.param("f", Date.valueOf(from))
			.param("t", Date.valueOf(to))
			.query((rs, i) -> {
				LocalDate d = rs.getDate(1).toLocalDate();
				out.put(d, d.isBefore(today) && rs.getBoolean(2) ? "READY" : "AGGREGATING");
				return null;
			})
			.list();
		if (enabled && "NOT_COLLECTED".equals(out.get(today))) {
			out.put(today, "AGGREGATING");
		}
		return out;
	}

	/** 일별 상세 방문 수(0)와 그날의 중복 제거 방문자 수(1). 날짜 사이 합산하지 않는다. */
	@Transactional(readOnly = true)
	public Map<LocalDate, long[]> detailDaily(List<Long> ids, LocalDate from, LocalDate to) {
		Map<LocalDate, long[]> out = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT (occurred_at AT TIME ZONE 'Asia/Seoul')::date, count(*), count(DISTINCT actor) FROM analytics_facts
				WHERE metric = 'service_detail_visit' AND target_type = 'SERVICE' AND target_id IN (:idsText)
				  AND occurred_at >= :s AND occurred_at < :e GROUP BY 1""")
			.param("idsText", text(ids))
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> {
				out.put(rs.getDate(1).toLocalDate(), new long[] { rs.getLong(2), rs.getLong(3) });
				return null;
			})
			.list();
		return out;
	}

	@Transactional(readOnly = true)
	public Distribution distribution(List<Long> ids, LocalDate from, LocalDate to, Map<Long, Map<LocalDate, long[]>> daily) {
		long[][] week = new long[8][2];
		long total = 0;
		for (var byDay : daily.values()) {
			for (var en : byDay.entrySet()) {
				int dow = en.getKey().getDayOfWeek().getValue();
				week[dow][0] += en.getValue()[0];
				week[dow][1] += en.getValue()[1];
				total += en.getValue()[0] + en.getValue()[1];
			}
		}
		long[][] hour = new long[24][2];
		long[] raw = { 0 };
		jdbc.sql("""
				SELECT extract(hour FROM occurred_at AT TIME ZONE 'Asia/Seoul')::int, event_type, count(*) FROM service_events
				WHERE service_id IN (:ids) AND is_counted AND occurred_at >= :s AND occurred_at < :e GROUP BY 1, 2""")
			.param("ids", ids)
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> {
				hour[rs.getInt(1)]["VIEW".equals(rs.getString(2)) ? 0 : 1] += rs.getLong(3);
				raw[0] += rs.getLong(3);
				return null;
			})
			.list();
		List<BucketRow> w = new java.util.ArrayList<>();
		for (int d = 1; d <= 7; d++) {
			w.add(new BucketRow(d, week[d][0], week[d][1]));
		}
		List<BucketRow> h = new java.util.ArrayList<>();
		for (int i = 0; i < 24; i++) {
			h.add(new BucketRow(i, hour[i][0], hour[i][1]));
		}
		return new Distribution(w, h, raw[0] != total);
	}

	/** 서비스별 상세 방문(동의 기반) 수. 수집 기록이 없는 서비스는 키가 없다. */
	@Transactional(readOnly = true)
	public Map<Long, Long> detailVisitsByService(List<Long> ids, LocalDate from, LocalDate to) {
		Map<Long, Long> out = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT target_id, count(*) FROM analytics_facts
				WHERE metric = 'service_detail_visit' AND target_type = 'SERVICE' AND target_id IN (:idsText)
				  AND occurred_at >= :s AND occurred_at < :e GROUP BY target_id""")
			.param("idsText", text(ids))
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> {
				out.put(Long.parseLong(rs.getString(1)), rs.getLong(2));
				return null;
			})
			.list();
		return out;
	}

	// ---------------------------------------------------------------------------------------------------------------
	// 개인 프로필 방문 분석. 대상은 개인 회원 본인의 프로필뿐이며 권한은 호출하는 쪽이 확인한다(팀 프로필은 제공하지 않는다).
	// 조회(profile_viewed)는 선택 동의 기반 상세 분석 이벤트이고, 본인·팀원 방문은 수집 단계에서 제외된다.
	// ---------------------------------------------------------------------------------------------------------------

	/** 프로필 조회 수·순방문자(중복 제거, 서비스와 같은 원본 보관 범위 규칙)와 유입 경로. value가 null이면 값이 없는 것이다. */
	public record ProfileSnapshot(Coverage coverage, Figure views, Figure visitors, Sources sources) {
	}

	public record ProfileDay(LocalDate day, String status, Long views, Long visitors) {
	}

	@Transactional(readOnly = true)
	public ProfileSnapshot profile(String profileId, LocalDate from, LocalDate to) {
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		Coverage coverage = coverage(from, to, today);
		String status = coverage.status();
		if (status.equals("NOT_COLLECTED")) {
			Figure none = new Figure(status, null, "NOT_COLLECTED");
			return new ProfileSnapshot(coverage, none, none, new Sources(status, List.of()));
		}
		long[] v = jdbc.sql("""
				SELECT count(*), count(DISTINCT actor) FROM analytics_facts
				WHERE metric = 'profile_viewed' AND target_type = 'PROFILE' AND target_id = :id
				  AND occurred_at >= :s AND occurred_at < :e""")
			.param("id", profileId)
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> new long[] { rs.getLong(1), rs.getLong(2) })
			.single();
		Figure visitors = from.isAfter(today.minusMonths(13)) ? Figure.of(status, v[1])
				: new Figure("UNAVAILABLE", null, "RAW_EXPIRED");
		List<SourceRow> rows = jdbc.sql("""
				SELECT entry_source, count(*), count(DISTINCT actor) FROM analytics_facts
				WHERE metric = 'profile_viewed' AND target_type = 'PROFILE' AND target_id = :id
				  AND occurred_at >= :s AND occurred_at < :e GROUP BY entry_source ORDER BY 2 DESC, 1""")
			.param("id", profileId)
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> new SourceRow(rs.getString(1), rs.getLong(2), rs.getLong(3)))
			.list();
		List<GroupRow> groups = jdbc.sql("SELECT " + SourceCatalog.categorySql("entry_source") + " AS cat, count(*), count(DISTINCT actor)"
				+ " FROM analytics_facts WHERE metric = 'profile_viewed' AND target_type = 'PROFILE' AND target_id = :id"
				+ " AND occurred_at >= :s AND occurred_at < :e GROUP BY 1 ORDER BY 2 DESC, 1")
			.param("id", profileId)
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> new GroupRow(rs.getString(1), rs.getLong(2), rs.getLong(3)))
			.list();
		return new ProfileSnapshot(coverage, Figure.of(status, v[0]), visitors, new Sources(status, rows, groups));
	}

	/** 일별 프로필 조회 수와 그날의 중복 제거 방문자 수. 수집 기록이 없는 날은 값이 null(미수집)이며 날짜 사이 합산하지 않는다. */
	@Transactional(readOnly = true)
	public List<ProfileDay> profileDaily(String profileId, LocalDate from, LocalDate to) {
		Map<LocalDate, String> status = dayStatuses(from, to);
		Map<LocalDate, long[]> byDay = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT (occurred_at AT TIME ZONE 'Asia/Seoul')::date, count(*), count(DISTINCT actor) FROM analytics_facts
				WHERE metric = 'profile_viewed' AND target_type = 'PROFILE' AND target_id = :id
				  AND occurred_at >= :s AND occurred_at < :e GROUP BY 1""")
			.param("id", profileId)
			.param("s", startOf(from))
			.param("e", endOf(to))
			.query((rs, i) -> {
				byDay.put(rs.getDate(1).toLocalDate(), new long[] { rs.getLong(2), rs.getLong(3) });
				return null;
			})
			.list();
		List<ProfileDay> out = new java.util.ArrayList<>();
		for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
			String st = status.get(d);
			boolean collected = !"NOT_COLLECTED".equals(st);
			long[] x = byDay.get(d);
			out.add(new ProfileDay(d, st, collected ? (x == null ? 0L : x[0]) : null, collected ? (x == null ? 0L : x[1]) : null));
		}
		return out;
	}

	/** 해당 기간에 집계가 끝난 날 중 가장 늦은 집계 시각. 집계된 날이 없으면 null. */
	@Transactional(readOnly = true)
	public Instant lastAggregatedAt(LocalDate from, LocalDate to) {
		Timestamp t = jdbc.sql("SELECT max(aggregated_at) FROM analytics_coverage_days WHERE day BETWEEN :f AND :t")
			.param("f", Date.valueOf(from))
			.param("t", Date.valueOf(to))
			.query(Timestamp.class)
			.optional()
			.orElse(null);
		return t == null ? null : t.toInstant();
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
