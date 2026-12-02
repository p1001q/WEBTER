package com.webter.domain.analytics.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 분석 일별 집계(5분마다, KST 오늘·어제만 재계산)와 보관 기간 정리(매일).
 * 정리 기준: 원본 13개월, 비식별 집계 5년, 모음터 이동 상세 90일. 삭제된 대상의 분석 기록도 함께 지운다.
 * 한 번에 지우는 양을 제한해 업무 요청을 오래 막지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnalyticsJobs {

	static final ZoneId KST = ZoneId.of("Asia/Seoul");
	static final int PURGE_BATCH = 5000;

	private final JdbcClient jdbc;
	private final TransactionTemplate tx;

	@Scheduled(fixedDelayString = "${app.analytics.aggregate-delay-ms:300000}", initialDelayString = "${app.analytics.aggregate-delay-ms:300000}")
	public void aggregateScheduled() {
		LocalDate today = LocalDate.now(KST);
		aggregateDay(today.minusDays(1));
		aggregateDay(today);
	}

	/** 한 날짜의 집계를 원본에서 다시 계산한다. 같은 날짜를 여러 번 실행해도 결과가 같다. */
	public void aggregateDay(LocalDate day) {
		Instant start = day.atStartOfDay(KST).toInstant();
		Instant end = day.plusDays(1).atStartOfDay(KST).toInstant();
		tx.executeWithoutResult(status -> {
			jdbc.sql("DELETE FROM analytics_daily WHERE day = :d").param("d", java.sql.Date.valueOf(day)).update();
			jdbc.sql("""
					INSERT INTO analytics_daily (day, target_type, target_id, metric, entry_source, events, visitors, duration_ms)
					SELECT :d, target_type, target_id, event_type, entry_source, count(*),
					       count(DISTINCT coalesce(user_id::text, visitor_key, session_id)), coalesce(sum(duration_ms), 0)
					FROM analytics_events
					WHERE NOT excluded AND occurred_at >= :s AND occurred_at < :e
					GROUP BY target_type, target_id, event_type, entry_source""")
				.param("d", java.sql.Date.valueOf(day))
				.param("s", java.sql.Timestamp.from(start))
				.param("e", java.sql.Timestamp.from(end))
				.update();
		});
	}

	@Scheduled(cron = "${app.analytics.retention-cron:0 30 3 * * *}", zone = "Asia/Seoul")
	public void retentionScheduled() {
		retain(Instant.now());
	}

	/** 보관 기간이 지난 기록과 삭제된 대상의 기록을 지운다. 지운 행 수의 합을 돌려준다. */
	public int retain(Instant now) {
		LocalDate today = now.atZone(KST).toLocalDate();
		int removed = 0;
		removed += purge("DELETE FROM analytics_events WHERE event_id IN (SELECT event_id FROM analytics_events WHERE received_at < :t LIMIT :n)",
				java.sql.Timestamp.from(now.atZone(KST).minusMonths(13).toInstant()));
		removed += purge("DELETE FROM collection_service_clicks WHERE click_id IN (SELECT click_id FROM collection_service_clicks WHERE created_at < :t LIMIT :n)",
				java.sql.Timestamp.from(now.minusSeconds(90L * 24 * 3600)));
		jdbc.sql("DELETE FROM analytics_daily WHERE day < :d").param("d", java.sql.Date.valueOf(today.minusYears(5))).update();
		for (String table : new String[] { "analytics_events", "analytics_daily" }) {
			removed += jdbc.sql("DELETE FROM " + table + " WHERE target_type = 'SERVICE' AND target_id NOT IN (SELECT service_id::text FROM services)").update();
			removed += jdbc.sql("DELETE FROM " + table + " WHERE target_type = 'COLLECTION' AND target_id NOT IN (SELECT collection_id::text FROM collections)").update();
			removed += jdbc.sql("DELETE FROM " + table + " WHERE target_type = 'TEAM' AND target_id NOT IN (SELECT team_id::text FROM teams)").update();
			removed += jdbc.sql("DELETE FROM " + table + " WHERE target_type = 'PROFILE' AND target_id NOT IN (SELECT user_id::text FROM users)").update();
		}
		if (removed > 0) {
			log.info("analytics retention removed {} rows", removed);
		}
		return removed;
	}

	private int purge(String sql, Object threshold) {
		int total = 0;
		int n;
		do {
			n = jdbc.sql(sql).param("t", threshold).param("n", PURGE_BATCH).update();
			total += n;
		}
		while (n == PURGE_BATCH);
		return total;
	}

}
