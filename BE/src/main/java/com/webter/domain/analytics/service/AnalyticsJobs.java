package com.webter.domain.analytics.service;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 분석 일별 집계(5분마다, KST 오늘·어제만 재계산), 고정 기간(일·주·월·년) 중복 제거 집계 닫기, 보관 기간 정리(매일).
 * 정리 기준: 원본 13개월, 비식별 집계 5년, 컬렉션 이동 상세 90일. 삭제된 대상의 분석 기록도 함께 지운다.
 * 원본은 그 원본이 속한 고정 기간 집계가 닫힌 뒤에만 지운다(닫지 못한 기간이 있으면 그 이전 원본은 남긴다).
 * 공식 업무 이벤트(service_events)는 기본으로 지우지 않으며, 켠 경우에도 일별·누적 롤업을 먼저 저장한 뒤에만 지운다.
 * 한 번에 지우는 양을 제한해 업무 요청을 오래 막지 않는다.
 */
@Slf4j
@Component
public class AnalyticsJobs {

	static final ZoneId KST = ZoneId.of("Asia/Seoul");
	static final int PURGE_BATCH = 5000;
	static final int ARCHIVE_DAYS_PER_RUN = 31;

	private final JdbcClient jdbc;
	private final TransactionTemplate tx;
	private final boolean officialArchiveEnabled;

	public AnalyticsJobs(JdbcClient jdbc, TransactionTemplate tx,
			@Value("${app.analytics.official-archive-enabled:false}") boolean officialArchiveEnabled) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.officialArchiveEnabled = officialArchiveEnabled;
	}

	@Scheduled(fixedDelayString = "${app.analytics.aggregate-delay-ms:300000}", initialDelayString = "${app.analytics.aggregate-delay-ms:300000}")
	public void aggregateScheduled() {
		LocalDate today = LocalDate.now(KST);
		for (LocalDate day : new LocalDate[] { today.minusDays(1), today }) {
			try {
				aggregateDay(day);
			}
			catch (RuntimeException e) {
				// 한 날짜가 실패해도 다음 날짜는 계속 계산한다
				log.warn("analytics aggregation failed for {}: {}", day, e.getClass().getSimpleName());
			}
		}
	}

	/**
	 * 한 날짜의 집계를 원본에서 다시 계산한다. 같은 날짜를 여러 번 실행해도 결과가 같다.
	 * 일별 집계(analytics_daily)는 유입 구분별 값이라 더해도 고유 방문자 수가 되지 않는다. 고유 방문자·세션은 analytics_period_uv의
	 * DAY 행에 유입 구분 없이 따로 센다. 원본 보관 기간이 지난 날짜는 원본이 없으므로 다시 계산하지 않는다.
	 */
	public void aggregateDay(LocalDate day) {
		Instant start = day.atStartOfDay(KST).toInstant();
		Instant end = day.plusDays(1).atStartOfDay(KST).toInstant();
		if (day.isBefore(LocalDate.now(KST).minusMonths(13)) && !jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM analytics_events WHERE occurred_at >= :s AND occurred_at < :e)
				    OR EXISTS (SELECT 1 FROM service_event_contexts WHERE occurred_at >= :s AND occurred_at < :e)""")
			.param("s", Timestamp.from(start))
			.param("e", Timestamp.from(end))
			.query(Boolean.class)
			.single()) {
			// 원본이 이미 파기된 날짜는 저장된 집계를 그대로 두고 닫힘만 표시한다
			markClosed("DAY", day);
			return;
		}
		tx.executeWithoutResult(status -> {
			// 여러 인스턴스나 수동 실행이 겹치면 한쪽만 계산한다(다른 쪽은 다음 주기에 맡긴다)
			Boolean locked = jdbc.sql("SELECT pg_try_advisory_xact_lock(hashtextextended('analytics_daily:' || :d, 0))")
				.param("d", day.toString())
				.query(Boolean.class)
				.single();
			if (!Boolean.TRUE.equals(locked)) {
				return;
			}
			jdbc.sql("DELETE FROM analytics_daily WHERE day = :d").param("d", Date.valueOf(day)).update();
			jdbc.sql("""
					INSERT INTO analytics_daily (day, target_type, target_id, metric, entry_source, events, visitors, duration_ms)
					SELECT :d, target_type, target_id, metric, entry_source, count(*),
					       count(DISTINCT actor), coalesce(sum(duration_ms), 0)
					FROM analytics_facts
					WHERE occurred_at >= :s AND occurred_at < :e
					GROUP BY target_type, target_id, metric, entry_source""")
				.param("d", Date.valueOf(day))
				.param("s", Timestamp.from(start))
				.param("e", Timestamp.from(end))
				.update();
			writePeriod("DAY", day, start, end);
			if (!day.isAfter(LocalDate.now(KST).minusDays(1))) {
				markClosed("DAY", day);
			}
			// 집계 시점이 그날이 끝난 뒤이면 집계 완료로 표시한다(오늘은 계속 집계 중)
			jdbc.sql("UPDATE analytics_coverage_days SET aggregated_at = now() WHERE day = :d AND :e <= now()")
				.param("d", Date.valueOf(day))
				.param("e", Timestamp.from(end))
				.update();
			// 공식 이벤트의 일별 가산 집계(추가만 하는 원본이므로 있는 묶음만 갱신한다)
			jdbc.sql("""
					INSERT INTO service_event_daily (service_id, day, event_type, counted_events, excluded_events)
					SELECT service_id, :d, event_type, count(*) FILTER (WHERE is_counted), count(*) FILTER (WHERE NOT is_counted)
					FROM service_events WHERE occurred_at >= :s AND occurred_at < :e GROUP BY service_id, event_type
					ON CONFLICT (service_id, day, event_type) DO UPDATE
					  SET counted_events = excluded.counted_events, excluded_events = excluded.excluded_events""")
				.param("d", Date.valueOf(day))
				.param("s", Timestamp.from(start))
				.param("e", Timestamp.from(end))
				.update();
		});
	}

	private void writePeriod(String type, LocalDate periodStart, Instant start, Instant end) {
		jdbc.sql("DELETE FROM analytics_period_uv WHERE period_type = :t AND period_start = :p")
			.param("t", type)
			.param("p", Date.valueOf(periodStart))
			.update();
		jdbc.sql("""
				INSERT INTO analytics_period_uv (period_type, period_start, target_type, target_id, metric, visitors, sessions, events)
				SELECT :t, :p, target_type, target_id, metric, count(DISTINCT actor), count(DISTINCT session_id), count(*)
				FROM analytics_facts WHERE occurred_at >= :s AND occurred_at < :e
				GROUP BY target_type, target_id, metric""")
			.param("t", type)
			.param("p", Date.valueOf(periodStart))
			.param("s", Timestamp.from(start))
			.param("e", Timestamp.from(end))
			.update();
	}

	private void markClosed(String type, LocalDate periodStart) {
		jdbc.sql("""
				INSERT INTO analytics_period_closed (period_type, period_start) VALUES (:t, :p)
				ON CONFLICT (period_type, period_start) DO NOTHING""")
			.param("t", type)
			.param("p", Date.valueOf(periodStart))
			.update();
	}

	/** 고정 기간의 시작일(주는 월요일 시작). */
	public static LocalDate periodStart(String type, LocalDate day) {
		return switch (type) {
			case "WEEK" -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
			case "MONTH" -> day.withDayOfMonth(1);
			case "YEAR" -> day.withDayOfYear(1);
			default -> day;
		};
	}

	public static LocalDate periodEnd(String type, LocalDate start) {
		return switch (type) {
			case "WEEK" -> start.plusWeeks(1);
			case "MONTH" -> start.plusMonths(1);
			case "YEAR" -> start.plusYears(1);
			default -> start.plusDays(1);
		};
	}

	/**
	 * 끝난 기간 중 닫지 못한 것을 원본에서 다시 센다. 가장 이른 실패 기간의 시작일을 돌려주며, 실패가 없으면 null이다.
	 * 원본 정리는 이 날짜 이전 원본을 지우지 않는다.
	 */
	public LocalDate closeFinishedPeriods(LocalDate today) {
		LocalDate earliestFailure = null;
		var first = jdbc.sql("""
				SELECT min(t) FROM (SELECT min(occurred_at) AS t FROM analytics_events
				                    UNION ALL SELECT min(occurred_at) FROM service_event_contexts) x""")
			.query((rs, i) -> java.util.Optional.ofNullable(rs.getTimestamp(1)).map(Timestamp::toInstant))
			.single();
		if (first.isEmpty()) {
			return null;
		}
		LocalDate firstDay = first.get().atZone(KST).toLocalDate();
		for (String type : new String[] { "DAY", "WEEK", "MONTH", "YEAR" }) {
			for (LocalDate p = periodStart(type, firstDay); !periodEnd(type, p).isAfter(today); p = periodEnd(type, p)) {
				final LocalDate periodStart = p;
				boolean closed = jdbc.sql("SELECT EXISTS (SELECT 1 FROM analytics_period_closed WHERE period_type = :t AND period_start = :p)")
					.param("t", type)
					.param("p", Date.valueOf(p))
					.query(Boolean.class)
					.single();
				if (closed) {
					continue;
				}
				try {
					if (type.equals("DAY")) {
						aggregateDay(p);
						if (!isClosed("DAY", p)) {
							throw new IllegalStateException("day not closed");
						}
					}
					else {
						Instant s = p.atStartOfDay(KST).toInstant();
						Instant e = periodEnd(type, p).atStartOfDay(KST).toInstant();
						tx.executeWithoutResult(status -> {
							writePeriod(type, periodStart, s, e);
							markClosed(type, periodStart);
						});
					}
				}
				catch (RuntimeException ex) {
					log.warn("analytics period close failed {} {}: {}", type, p, ex.getClass().getSimpleName());
					if (earliestFailure == null || p.isBefore(earliestFailure)) {
						earliestFailure = p;
					}
				}
			}
		}
		return earliestFailure;
	}

	private boolean isClosed(String type, LocalDate p) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM analytics_period_closed WHERE period_type = :t AND period_start = :p)")
			.param("t", type)
			.param("p", Date.valueOf(p))
			.query(Boolean.class)
			.single();
	}

	@Scheduled(cron = "${app.analytics.retention-cron:0 30 3 * * *}", zone = "Asia/Seoul")
	public void retentionScheduled() {
		retain(Instant.now());
	}

	/** 보관 기간이 지난 기록과 삭제된 대상의 기록을 지운다. 지운 행 수의 합을 돌려준다. */
	public int retain(Instant now) {
		LocalDate today = now.atZone(KST).toLocalDate();
		int removed = 0;
		// 원본을 지우기 전에 끝난 기간의 중복 제거 집계를 닫는다. 닫지 못한 기간 이전의 원본은 지우지 않는다.
		LocalDate failed = closeFinishedPeriods(today);
		Instant rawCutoff = now.atZone(KST).minusMonths(13).toInstant();
		if (failed != null && failed.atStartOfDay(KST).toInstant().isBefore(rawCutoff)) {
			rawCutoff = failed.atStartOfDay(KST).toInstant();
		}
		removed += purge("DELETE FROM analytics_events WHERE event_id IN (SELECT event_id FROM analytics_events WHERE received_at < :t LIMIT :n)",
				Timestamp.from(rawCutoff));
		removed += purge("DELETE FROM service_event_contexts WHERE service_event_id IN (SELECT service_event_id FROM service_event_contexts WHERE occurred_at < :t LIMIT :n)",
				Timestamp.from(rawCutoff));
		removed += purge("DELETE FROM collection_service_clicks WHERE click_id IN (SELECT click_id FROM collection_service_clicks WHERE created_at < :t LIMIT :n)",
				Timestamp.from(now.minusSeconds(90L * 24 * 3600)));
		jdbc.sql("DELETE FROM analytics_revoked_sessions WHERE revoked_at < :t")
			.param("t", Timestamp.from(now.minusSeconds(7L * 24 * 3600)))
			.update();
		Date fiveYears = Date.valueOf(today.minusYears(5));
		jdbc.sql("DELETE FROM analytics_daily WHERE day < :d").param("d", fiveYears).update();
		jdbc.sql("DELETE FROM analytics_period_uv WHERE period_start < :d").param("d", fiveYears).update();
		jdbc.sql("DELETE FROM analytics_period_closed WHERE period_start < :d").param("d", fiveYears).update();
		jdbc.sql("DELETE FROM analytics_coverage_days WHERE day < :d").param("d", fiveYears).update();
		jdbc.sql("DELETE FROM service_event_daily WHERE day < :d").param("d", fiveYears).update();
		String[][] orphans = { { "SERVICE", "service_id", "services" }, { "COLLECTION", "collection_id", "collections" },
				{ "TEAM", "team_id", "teams" }, { "PROFILE", "user_id", "users" } };
		for (String[] o : orphans) {
			removed += purge("DELETE FROM analytics_events WHERE event_id IN (SELECT event_id FROM analytics_events WHERE target_type = '"
					+ o[0] + "' AND target_id NOT IN (SELECT " + o[1] + "::text FROM " + o[2] + ") LIMIT :n)", null);
			removed += purge("DELETE FROM analytics_daily WHERE (day, target_type, target_id, metric, entry_source) IN (SELECT day, target_type, target_id, metric, entry_source FROM analytics_daily WHERE target_type = '"
					+ o[0] + "' AND target_id NOT IN (SELECT " + o[1] + "::text FROM " + o[2] + ") LIMIT :n)", null);
			removed += purge("DELETE FROM analytics_period_uv WHERE (period_type, period_start, target_type, target_id, metric) IN (SELECT period_type, period_start, target_type, target_id, metric FROM analytics_period_uv WHERE target_type = '"
					+ o[0] + "' AND target_id NOT IN (SELECT " + o[1] + "::text FROM " + o[2] + ") LIMIT :n)", null);
		}
		if (officialArchiveEnabled) {
			removed += archiveOfficialEvents(now.atZone(KST).minusMonths(13).toLocalDate());
		}
		if (removed > 0) {
			log.info("analytics retention removed {} rows", removed);
		}
		return removed;
	}

	/**
	 * 공식 VIEW/LAUNCH 원본 중 before(KST 날짜, 미포함) 이전 날짜를 하루 단위 트랜잭션으로 롤업한 뒤에만 지운다.
	 * 일별 롤업(service_event_daily)과 누적(service_event_archive)을 먼저 저장하므로 공식 누적 성과와 인기 점수는 줄지 않는다.
	 * 기본 설정에서는 호출되지 않는다(app.analytics.official-archive-enabled). 한 번에 최대 31일만 처리한다.
	 */
	public int archiveOfficialEvents(LocalDate before) {
		Instant limit = before.atStartOfDay(KST).toInstant();
		List<LocalDate> days = jdbc.sql("""
				SELECT DISTINCT (occurred_at AT TIME ZONE 'Asia/Seoul')::date FROM service_events
				WHERE occurred_at < :t ORDER BY 1 LIMIT :n""")
			.param("t", Timestamp.from(limit))
			.param("n", ARCHIVE_DAYS_PER_RUN)
			.query((rs, i) -> rs.getDate(1).toLocalDate())
			.list();
		int removed = 0;
		for (LocalDate day : days) {
			Instant s = day.atStartOfDay(KST).toInstant();
			Instant e = day.plusDays(1).atStartOfDay(KST).toInstant();
			Integer n = tx.execute(status -> {
				jdbc.sql("""
						INSERT INTO service_event_daily (service_id, day, event_type, counted_events, excluded_events)
						SELECT service_id, :d, event_type, count(*) FILTER (WHERE is_counted), count(*) FILTER (WHERE NOT is_counted)
						FROM service_events WHERE occurred_at >= :s AND occurred_at < :e GROUP BY service_id, event_type
						ON CONFLICT (service_id, day, event_type) DO UPDATE
						  SET counted_events = excluded.counted_events, excluded_events = excluded.excluded_events""")
					.param("d", Date.valueOf(day))
					.param("s", Timestamp.from(s))
					.param("e", Timestamp.from(e))
					.update();
				jdbc.sql("""
						INSERT INTO service_event_archive (service_id, event_type, counted_total, excluded_total, archived_through)
						SELECT service_id, event_type, count(*) FILTER (WHERE is_counted), count(*) FILTER (WHERE NOT is_counted), :e
						FROM service_events WHERE occurred_at >= :s AND occurred_at < :e GROUP BY service_id, event_type
						ON CONFLICT (service_id, event_type) DO UPDATE
						  SET counted_total = service_event_archive.counted_total + excluded.counted_total,
						      excluded_total = service_event_archive.excluded_total + excluded.excluded_total,
						      archived_through = excluded.archived_through""")
					.param("s", Timestamp.from(s))
					.param("e", Timestamp.from(e))
					.update();
				return jdbc.sql("DELETE FROM service_events WHERE occurred_at >= :s AND occurred_at < :e")
					.param("s", Timestamp.from(s))
					.param("e", Timestamp.from(e))
					.update();
			});
			removed += n == null ? 0 : n;
		}
		return removed;
	}

	private int purge(String sql, Object threshold) {
		int total = 0;
		int n;
		do {
			var statement = jdbc.sql(sql).param("n", PURGE_BATCH);
			n = (threshold == null ? statement : statement.param("t", threshold)).update();
			total += n;
		}
		while (n == PURGE_BATCH);
		return total;
	}

}
