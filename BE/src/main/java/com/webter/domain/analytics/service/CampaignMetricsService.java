package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsMetricsService.Coverage;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Figure;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Rate;
import com.webter.domain.campaign.service.CampaignService;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 캠페인 성과 읽기 계약(P1-4, Q256~260). 전체 서비스 성과(공식 service_events·analytics 기본 지표)에는 더하지 않는 별도 값이며,
 * 선택 동의한 세션의 상세 분석 데이터만으로 계산한다(공식 지표와 모집단이 다르다).
 *
 * 귀속 규칙: 같은 분석 세션에서 같은 대상에 캠페인 유입(shared_content_viewed + campaignId)이 먼저 있었던 행동만 귀속하고,
 * 여러 캠페인을 거쳤으면 가장 먼저 들어온 캠페인(최초 유입) 하나에만 귀속한다. 한 행동은 캠페인 하나에만 센다.
 * - 유입(inflow): 캠페인 주소 접속 이벤트 수. QR 코드 경로는 "QR 코드 주소로 접속한 수"이지 카메라 스캔 수가 아니다.
 * - 순방문자(visitors)·유입 세션(sessions): 중복 제거. 원본 보관(13개월) 안에서만 계산한다.
 * - 이용하기 클릭(launches): 같은 서비스·세션의 최초 유효 이용하기 클릭. 외부 서비스 접속 성공이나 이용 완료가 아니다.
 * - 반응(reactions): 공식 반응(저장·추천·비추천·리뷰)의 신규 추가 건수(취소 제외).
 * - 전환율: 이용하기 클릭 ÷ 유입 세션.
 * 컬렉션 캠페인은 유입·순방문자만 제공하고 이용하기·반응·전환율은 NOT_APPLICABLE이다.
 * 원본이 파기된 기간은 일별 가산 집계(campaign_daily)로 유입·이용하기·반응 건수만 제공하고 중복 제거 지표는 UNAVAILABLE이다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CampaignMetricsService {

	public record PathMetrics(Figure inflowEvents, Figure inflowSessions, Figure visitors, Figure launches,
			Figure reactions, Rate conversion) {
	}

	/** source: RAW(원본에서 계산) 또는 ROLLUP(일별 가산 집계). paths의 키는 link, qr. */
	public record Metrics(long campaignId, String targetType, String targetId, LocalDate from, LocalDate to,
			String source, Coverage coverage, PathMetrics total, Map<String, PathMetrics> paths) {
	}

	private final JdbcClient jdbc;
	private final CampaignService campaigns;
	private final AnalyticsMetricsService base;

	@Transactional(readOnly = true)
	public Metrics read(UUID owner, long campaignId, LocalDate from, LocalDate to) {
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		if (from == null || to == null || to.isBefore(from) || to.isAfter(today)
				|| from.plusDays(AnalyticsMetricsService.MAX_DAYS).isBefore(to)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		// 소유자가 아니거나(팀 소속원 포함) 없는 캠페인은 같은 응답을 준다
		CampaignService.Target target = campaigns.ownedTarget(campaignId, owner);
		boolean service = target.type().equals("SERVICE");
		Instant s = from.atStartOfDay(AnalyticsJobs.KST).toInstant();
		Instant e = to.plusDays(1).atStartOfDay(AnalyticsJobs.KST).toInstant();
		Coverage coverage = base.coverage(from, to, today);
		String status = coverage.status();
		Map<String, PathMetrics> paths = new LinkedHashMap<>();
		PathMetrics total;
		String source;
		if (status.equals("NOT_COLLECTED")) {
			source = "NONE";
			PathMetrics none = nulls(status, "NOT_COLLECTED", service);
			total = none;
			paths.put("link", none);
			paths.put("qr", none);
		}
		else if (from.isAfter(LocalDate.now(AnalyticsJobs.KST).minusMonths(13))) {
			source = "RAW";
			total = raw(campaignId, target.id(), service, s, e, status, paths);
		}
		else {
			source = "ROLLUP";
			total = rollup(campaignId, service, from, to, status, paths);
		}
		return new Metrics(campaignId, target.type(), target.id(), from, to, source, coverage, total, paths);
	}

	private static PathMetrics nulls(String status, String reason, boolean service) {
		Figure none = new Figure(status, null, reason);
		Figure na = new Figure("NOT_APPLICABLE", null, "COLLECTION_CAMPAIGN");
		return new PathMetrics(none, none, none, service ? none : na, service ? none : na,
				new Rate(service ? status : "NOT_APPLICABLE", null, null, null));
	}

	private PathMetrics raw(long id, String targetId, boolean service, Instant s, Instant e, String status,
			Map<String, PathMetrics> paths) {
		Map<String, long[]> inflow = new HashMap<>();
		jdbc.sql("""
				SELECT campaign_path, count(*), count(DISTINCT session_id), count(DISTINCT coalesce(user_id::text, visitor_key, session_id))
				FROM analytics_events
				WHERE campaign_id = :c AND event_type = 'shared_content_viewed' AND NOT excluded AND occurred_at >= :s AND occurred_at < :e
				GROUP BY campaign_path""")
			.param("c", id)
			.param("s", Timestamp.from(s))
			.param("e", Timestamp.from(e))
			.query((rs, i) -> {
				inflow.put(rs.getString(1), new long[] { rs.getLong(2), rs.getLong(3), rs.getLong(4) });
				return null;
			})
			.list();
		long[] all = jdbc.sql("""
				SELECT count(*), count(DISTINCT session_id), count(DISTINCT coalesce(user_id::text, visitor_key, session_id))
				FROM analytics_events
				WHERE campaign_id = :c AND event_type = 'shared_content_viewed' AND NOT excluded AND occurred_at >= :s AND occurred_at < :e""")
			.param("c", id)
			.param("s", Timestamp.from(s))
			.param("e", Timestamp.from(e))
			.query((rs, i) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3) })
			.single();
		Map<String, Long> launches = new HashMap<>();
		Map<String, Long> reactions = new HashMap<>();
		if (service) {
			jdbc.sql("""
					SELECT f.campaign_path, count(*) FROM service_event_contexts l
					JOIN LATERAL (SELECT i.campaign_id, i.campaign_path FROM analytics_events i
					              WHERE i.session_id = l.session_id AND i.target_type = 'SERVICE' AND i.target_id = l.service_id::text
					                AND i.campaign_id IS NOT NULL AND NOT i.excluded AND i.event_type = 'shared_content_viewed'
					                AND i.occurred_at <= l.occurred_at
					              ORDER BY i.occurred_at ASC LIMIT 1) f ON TRUE
					WHERE l.event_type = 'LAUNCH' AND l.first_valid_in_session AND l.service_id = :svc
					  AND l.occurred_at >= :s AND l.occurred_at < :e AND f.campaign_id = :c
					GROUP BY f.campaign_path""")
				.param("svc", Long.parseLong(targetId))
				.param("c", id)
				.param("s", Timestamp.from(s))
				.param("e", Timestamp.from(e))
				.query((rs, i) -> launches.put(rs.getString(1), rs.getLong(2)))
				.list();
			jdbc.sql("""
					SELECT first_campaign_path, count(*) FROM reaction_events
					WHERE first_campaign_id = :c AND action = 'ADD' AND official AND occurred_at >= :s AND occurred_at < :e
					GROUP BY first_campaign_path""")
				.param("c", id)
				.param("s", Timestamp.from(s))
				.param("e", Timestamp.from(e))
				.query((rs, i) -> reactions.put(rs.getString(1), rs.getLong(2)))
				.list();
		}
		for (String p : new String[] { "link", "qr" }) {
			long[] v = inflow.getOrDefault(p, new long[3]);
			paths.put(p, metrics(status, service, v[0], v[1], v[2], launches.getOrDefault(p, 0L), reactions.getOrDefault(p, 0L)));
		}
		return metrics(status, service, all[0], all[1], all[2], launches.values().stream().mapToLong(Long::longValue).sum(),
				reactions.values().stream().mapToLong(Long::longValue).sum());
	}

	private static PathMetrics metrics(String status, boolean service, long events, long sessions, long visitors,
			long launches, long reactions) {
		Figure na = new Figure("NOT_APPLICABLE", null, "COLLECTION_CAMPAIGN");
		Rate rate = service ? new Rate(status, launches, sessions, sessions == 0 ? null : (double) launches / sessions)
				: new Rate("NOT_APPLICABLE", null, null, null);
		return new PathMetrics(Figure.of(status, events), Figure.of(status, sessions), Figure.of(status, visitors),
				service ? Figure.of(status, launches) : na, service ? Figure.of(status, reactions) : na, rate);
	}

	private PathMetrics rollup(long id, boolean service, LocalDate from, LocalDate to, String status, Map<String, PathMetrics> paths) {
		Map<String, long[]> sums = new HashMap<>();
		jdbc.sql("""
				SELECT path, coalesce(sum(inflow_events), 0), coalesce(sum(launches), 0), coalesce(sum(reactions), 0)
				FROM campaign_daily WHERE campaign_id = :c AND day BETWEEN :f AND :t GROUP BY path""")
			.param("c", id)
			.param("f", Date.valueOf(from))
			.param("t", Date.valueOf(to))
			.query((rs, i) -> {
				sums.put(rs.getString(1), new long[] { rs.getLong(2), rs.getLong(3), rs.getLong(4) });
				return null;
			})
			.list();
		long[] all = new long[3];
		for (String p : new String[] { "link", "qr" }) {
			long[] v = sums.getOrDefault(p, new long[3]);
			paths.put(p, rolled(status, service, v));
			for (int i = 0; i < 3; i++) {
				all[i] += v[i];
			}
		}
		return rolled(status, service, all);
	}

	private static PathMetrics rolled(String status, boolean service, long[] v) {
		Figure unavailable = new Figure("UNAVAILABLE", null, "RAW_EXPIRED");
		Figure na = new Figure("NOT_APPLICABLE", null, "COLLECTION_CAMPAIGN");
		return new PathMetrics(Figure.of(status, v[0]), unavailable, unavailable, service ? Figure.of(status, v[1]) : na,
				service ? Figure.of(status, v[2]) : na, new Rate(service ? "UNAVAILABLE" : "NOT_APPLICABLE", null, null, null));
	}

	// ---- 일별 가산 집계(원본 파기 뒤에도 과거 성과를 남긴다) ----

	@Scheduled(fixedDelayString = "${app.campaign.aggregate-delay-ms:300000}", initialDelayString = "${app.campaign.aggregate-delay-ms:300000}")
	public void aggregateScheduled() {
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		for (LocalDate day : new LocalDate[] { today.minusDays(1), today }) {
			try {
				aggregateDay(day);
			}
			catch (RuntimeException ex) {
				log.warn("campaign aggregation failed for {}: {}", day, ex.getClass().getSimpleName());
			}
		}
	}

	/** 한 날짜를 원본에서 다시 계산한다(여러 번 실행해도 같은 결과). 원본이 이미 없는 날짜는 건드리지 않는다. */
	@Transactional
	public void aggregateDay(LocalDate day) {
		if (day.isBefore(LocalDate.now(AnalyticsJobs.KST).minusMonths(13))) {
			return;
		}
		Timestamp s = Timestamp.from(day.atStartOfDay(AnalyticsJobs.KST).toInstant());
		Timestamp e = Timestamp.from(day.plusDays(1).atStartOfDay(AnalyticsJobs.KST).toInstant());
		jdbc.sql("DELETE FROM campaign_daily WHERE day = :d").param("d", Date.valueOf(day)).update();
		jdbc.sql("""
				INSERT INTO campaign_daily (day, campaign_id, path, inflow_events, launches, reactions)
				SELECT :d, x.cid, x.path, sum(x.ie), sum(x.l), sum(x.r) FROM (
				  SELECT campaign_id AS cid, campaign_path AS path, count(*) AS ie, 0::bigint AS l, 0::bigint AS r
				  FROM analytics_events
				  WHERE campaign_id IS NOT NULL AND event_type = 'shared_content_viewed' AND NOT excluded
				    AND occurred_at >= :s AND occurred_at < :e GROUP BY campaign_id, campaign_path
				  UNION ALL
				  SELECT f.campaign_id, f.campaign_path, 0::bigint, count(*), 0::bigint FROM service_event_contexts l
				  JOIN LATERAL (SELECT i.campaign_id, i.campaign_path FROM analytics_events i
				                WHERE i.session_id = l.session_id AND i.target_type = 'SERVICE' AND i.target_id = l.service_id::text
				                  AND i.campaign_id IS NOT NULL AND NOT i.excluded AND i.event_type = 'shared_content_viewed'
				                  AND i.occurred_at <= l.occurred_at ORDER BY i.occurred_at ASC LIMIT 1) f ON TRUE
				  WHERE l.event_type = 'LAUNCH' AND l.first_valid_in_session AND l.occurred_at >= :s AND l.occurred_at < :e
				    AND EXISTS (SELECT 1 FROM campaigns c WHERE c.campaign_id = f.campaign_id AND c.service_id = l.service_id)
				  GROUP BY f.campaign_id, f.campaign_path
				  UNION ALL
				  SELECT first_campaign_id, first_campaign_path, 0::bigint, 0::bigint, count(*) FROM reaction_events
				  WHERE first_campaign_id IS NOT NULL AND action = 'ADD' AND official AND occurred_at >= :s AND occurred_at < :e
				  GROUP BY first_campaign_id, first_campaign_path
				) x WHERE EXISTS (SELECT 1 FROM campaigns c WHERE c.campaign_id = x.cid)
				GROUP BY x.cid, x.path""")
			.param("d", Date.valueOf(day))
			.param("s", s)
			.param("e", e)
			.update();
	}

}
