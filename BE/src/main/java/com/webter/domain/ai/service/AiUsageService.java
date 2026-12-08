package com.webter.domain.ai.service;

import com.webter.domain.ai.exception.AiErrorCode;
import com.webter.global.exception.BusinessException;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 사용량·비용 원장과 한도의 단일 지점. 요청 하나를 시작할 때 회원 일일 한도와 월 예산(진행 중 요청 포함)을 한 번에
 * 확인하고 예약하며, 끝나면 실제 비용으로 확정하거나(성공) 횟수를 돌려준다(실패).
 *
 * <p>예약은 설정 행 잠금 안에서 처리해 동시에 들어온 요청이 한도·예산을 넘지 못한다. 원장에는 대화·입력·응답 원문을 남기지 않는다.
 * 확정되지 않고 오래 남은 예약(서버 중단 등)은 예약 비용을 그대로 쓴 것으로 보고 횟수도 되돌리지 않는다(보수적).
 */
@Service
@RequiredArgsConstructor
public class AiUsageService {

	/** 이 시간이 지나도 끝나지 않은 예약은 중단된 요청으로 본다. */
	static final int STALE_MINUTES = 10;

	private final JdbcClient jdbc;
	private final AiSettingsService settings;
	private final AiClock clock;
	private final com.webter.domain.ai.config.AiProperties properties;

	/** 확정할 예약. 날짜는 예약한 시점의 한국 시간 날짜다. */
	public record Reservation(long ledgerId, UUID userId, AiFeature feature, java.time.LocalDate day) {
	}

	/** 오래 끝나지 않은 예약을 중단된 것으로 표시한다(비용은 예약 값 그대로 유지). 예약이 막혀 롤백돼도 남도록 따로 실행한다. */
	@Transactional
	public void sweepStale() {
		jdbc.sql("""
				UPDATE ai_usage_ledger SET status = 'ABANDONED', finished_at = now()
				WHERE status = 'RESERVED' AND created_at < now() - make_interval(mins => :m)""")
			.param("m", STALE_MINUTES)
			.update();
	}

	/** 한도·예산을 확인하고 횟수 1회와 예상 비용을 예약한다. 넘으면 아무것도 남기지 않고 예외를 던진다. */
	@Transactional
	public Reservation reserve(UUID userId, AiFeature feature, BigDecimal estimatedCost, String model) {
		// 설정 행 잠금으로 예약 판정을 직렬화한다
		jdbc.sql("SELECT 1 FROM ai_settings WHERE settings_id = 1 FOR UPDATE").query(Integer.class).single();
		var day = clock.today();
		String month = clock.month();
		int limit = settings.limits().of(feature);
		int used = jdbc.sql("SELECT used FROM ai_daily_usage WHERE user_id = :u AND feature = :f AND usage_day = :d")
			.param("u", userId)
			.param("f", feature.key())
			.param("d", day)
			.query(Integer.class)
			.optional()
			.orElse(0);
		if (used >= limit) {
			throw new BusinessException(AiErrorCode.DAILY_LIMIT);
		}
		BigDecimal estimate = feature.chargesBudget() ? estimatedCost : BigDecimal.ZERO;
		if (feature.chargesBudget() && monthSpentAndReserved(month).add(estimate).compareTo(properties.monthlyBudgetKrw()) > 0) {
			throw new BusinessException(AiErrorCode.BUDGET_EXHAUSTED);
		}
		jdbc.sql("""
				INSERT INTO ai_daily_usage (user_id, feature, usage_day, used) VALUES (:u, :f, :d, 1)
				ON CONFLICT (user_id, feature, usage_day) DO UPDATE SET used = ai_daily_usage.used + 1""")
			.param("u", userId)
			.param("f", feature.key())
			.param("d", day)
			.update();
		long id = jdbc.sql("""
				INSERT INTO ai_usage_ledger (feature, user_id, status, usage_day, usage_month, reserved_krw, model)
				VALUES (:f, :u, 'RESERVED', :d, :m, :r, :model) RETURNING ledger_id""")
			.param("f", feature.key())
			.param("u", userId)
			.param("d", day)
			.param("m", month)
			.param("r", estimate)
			.param("model", model)
			.query(Long.class)
			.single();
		return new Reservation(id, userId, feature, day);
	}

	/** 성공: 실제 비용으로 확정한다. 횟수는 유지한다. */
	@Transactional
	public void succeed(Reservation r, int inputTokens, int outputTokens, BigDecimal cost) {
		jdbc.sql("""
				UPDATE ai_usage_ledger SET status = 'SUCCESS', cost_krw = :c, input_tokens = :i, output_tokens = :o,
				finished_at = now() WHERE ledger_id = :id AND status = 'RESERVED'""")
			.param("c", r.feature().chargesBudget() ? cost : BigDecimal.ZERO)
			.param("i", inputTokens)
			.param("o", outputTokens)
			.param("id", r.ledgerId())
			.update();
	}

	/** 실패: 횟수를 돌려주고 오류 코드만 남긴다. 토큰이 이미 쓰였다면 그 비용은 예산에 반영한다. */
	@Transactional
	public void fail(Reservation r, String errorCode, int inputTokens, int outputTokens, BigDecimal cost) {
		int changed = jdbc.sql("""
				UPDATE ai_usage_ledger SET status = 'FAILED', cost_krw = :c, input_tokens = :i, output_tokens = :o,
				error_code = :e, finished_at = now() WHERE ledger_id = :id AND status = 'RESERVED'""")
			.param("c", r.feature().chargesBudget() ? cost : BigDecimal.ZERO)
			.param("i", inputTokens)
			.param("o", outputTokens)
			.param("e", errorCode)
			.param("id", r.ledgerId())
			.update();
		if (changed == 1) {
			jdbc.sql("""
					UPDATE ai_daily_usage SET used = GREATEST(used - 1, 0)
					WHERE user_id = :u AND feature = :f AND usage_day = :d""")
				.param("u", r.userId())
				.param("f", r.feature().key())
				.param("d", r.day())
				.update();
		}
	}

	/** 이번 달 확정 비용과 진행 중 예약 비용의 합. */
	public BigDecimal monthSpentAndReserved(String month) {
		return jdbc.sql("""
				SELECT coalesce(sum(CASE WHEN status IN ('SUCCESS', 'FAILED') THEN cost_krw ELSE reserved_krw END), 0)
				FROM ai_usage_ledger WHERE usage_month = :m""")
			.param("m", month)
			.query(BigDecimal.class)
			.single();
	}

	/** 오늘 이 회원이 해당 기능을 쓴 횟수(진행 중 포함). */
	public int usedToday(UUID userId, AiFeature feature) {
		return jdbc.sql("SELECT used FROM ai_daily_usage WHERE user_id = :u AND feature = :f AND usage_day = :d")
			.param("u", userId)
			.param("f", feature.key())
			.param("d", clock.today())
			.query(Integer.class)
			.optional()
			.orElse(0);
	}

	/** 운영 화면용 이번 달 요약(원문 없이 횟수·비용만). */
	public record MonthSummary(String month, BigDecimal budgetKrw, BigDecimal spentKrw, BigDecimal reservedKrw,
			long successCount, long failedCount) {
	}

	public MonthSummary summary() {
		String month = clock.month();
		return jdbc.sql("""
				SELECT coalesce(sum(CASE WHEN status IN ('SUCCESS', 'FAILED') THEN cost_krw ELSE 0 END), 0),
				       coalesce(sum(CASE WHEN status IN ('RESERVED', 'ABANDONED') THEN reserved_krw ELSE 0 END), 0),
				       count(*) FILTER (WHERE status = 'SUCCESS'), count(*) FILTER (WHERE status = 'FAILED')
				FROM ai_usage_ledger WHERE usage_month = :m""")
			.param("m", month)
			.query((rs, i) -> new MonthSummary(month, properties.monthlyBudgetKrw(), rs.getBigDecimal(1),
					rs.getBigDecimal(2), rs.getLong(3), rs.getLong(4)))
			.single();
	}

}
