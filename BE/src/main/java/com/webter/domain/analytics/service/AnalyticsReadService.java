package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsTargets.Type;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 제작자 전용 일별 집계 조회(권한은 현재 역할 기준). 개별 방문자 로그는 제공하지 않는다. */
@Service
@RequiredArgsConstructor
public class AnalyticsReadService {

	static final int MAX_DAYS = 366;

	public record Row(LocalDate day, String metric, String entrySource, long events, long visitors, long durationMs) {
	}

	private final JdbcClient jdbc;
	private final AnalyticsTargets targets;

	@Transactional(readOnly = true)
	public List<Row> daily(String targetType, String targetId, LocalDate from, LocalDate to, UUID viewer) {
		Type type = targets.parse(targetType).orElseThrow(() -> new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE));
		if (from == null || to == null || to.isBefore(from) || from.plusDays(MAX_DAYS).isBefore(to)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		// 권한이 없거나 대상이 없으면 존재 여부를 드러내지 않도록 같은 응답을 준다
		targetId = targets.canonicalId(type, targetId).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		if (!targets.canViewDetailedReport(type, targetId, viewer)) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		return jdbc.sql("""
				SELECT day, metric, entry_source, events, visitors, duration_ms FROM analytics_daily
				WHERE target_type = :t AND target_id = :id AND day BETWEEN :f AND :to ORDER BY day, metric, entry_source""")
			.param("t", type.name())
			.param("id", targetId)
			.param("f", java.sql.Date.valueOf(from))
			.param("to", java.sql.Date.valueOf(to))
			.query((rs, i) -> new Row(rs.getDate(1).toLocalDate(), rs.getString(2), rs.getString(3), rs.getLong(4),
					rs.getLong(5), rs.getLong(6)))
			.list();
	}

}
