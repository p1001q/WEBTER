package com.webter.domain.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.webter.IntegrationTest;
import com.webter.domain.ai.exception.AiErrorCode;
import com.webter.domain.ai.provider.AiProvider;
import com.webter.domain.ai.provider.AiProviderException;
import com.webter.domain.ai.provider.AiRequest;
import com.webter.domain.ai.provider.AiResponse;
import com.webter.global.exception.BusinessException;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 일일 한도·월 예산(진행 중 예약 포함)·실패 미차감·동시 실행 제한·원문 비저장을 실제 DB로 증명한다. 외부 AI 호출은 대체한다.
@SpringBootTest(properties = { "app.ai.monthly-budget-krw=5", "app.ai.max-concurrent=2",
		"app.ai.max-calls-per-minute=1000" })
class AiGatewayTests extends IntegrationTest {

	@Autowired AiGateway gateway;
	@Autowired AiUsageService usage;
	@Autowired AiSettingsService settings;
	@Autowired JdbcTemplate jdbc;

	@MockitoBean AiProvider provider;
	@MockitoBean AiClock clock;

	UUID user = UUID.randomUUID();
	ZonedDateTime now = ZonedDateTime.of(2026, 12, 10, 12, 0, 0, 0, AiClock.ZONE);

	static final AiRequest REQUEST = new AiRequest("지시", "공개 자료", "사용자 입력 비밀문장", Map.of("type", "object"), 100);

	@BeforeEach
	void setUp() throws Exception {
		jdbc.update("DELETE FROM ai_usage_ledger");
		jdbc.update("DELETE FROM ai_daily_usage");
		jdbc.update("DELETE FROM ai_allowed_users");
		jdbc.update("UPDATE ai_settings SET ai_enabled = true, allowlist_only = false");
		jdbc.update("UPDATE ai_settings SET autofill_daily_limit = 2, launch_check_daily_limit = 5, nubi_daily_limit = 20");
		when(provider.available()).thenReturn(true);
		when(provider.model()).thenReturn("test-model");
		when(provider.generateJson(any())).thenReturn(new AiResponse("{\"a\":1}", 1000, 200));
		setNow(now);
	}

	void setNow(ZonedDateTime t) {
		when(clock.now()).thenReturn(t);
		when(clock.today()).thenReturn(t.toLocalDate());
		when(clock.month()).thenReturn(java.time.YearMonth.from(t).toString());
	}

	BusinessException blocked() {
		return org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
				() -> gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST));
	}

	@Test
	void dailyLimitBlocksAndResetsAtKoreanMidnight() {
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
		assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.DAILY_LIMIT);
		assertThat(usage.usedToday(user, AiFeature.AUTOFILL)).isEqualTo(2);
		// 같은 날 23:59 KST까지는 그대로, 다음 날 0시에 초기화
		setNow(now.withHour(23).withMinute(59));
		assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.DAILY_LIMIT);
		setNow(now.plusDays(1).withHour(0).withMinute(0));
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
		assertThat(usage.usedToday(user, AiFeature.AUTOFILL)).isEqualTo(1);
	}

	@Test
	void limitsAreSeparatePerFeatureAndPerMember() {
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
		// 다른 기능과 다른 회원은 영향이 없다
		gateway.generateJson(user, AiFeature.NUBI, REQUEST);
		gateway.generateJson(UUID.randomUUID(), AiFeature.AUTOFILL, REQUEST);
		assertThat(usage.usedToday(user, AiFeature.NUBI)).isEqualTo(1);
	}

	@Test
	void adminChangedLimitAppliesImmediately() {
		jdbc.update("UPDATE ai_settings SET autofill_daily_limit = 0");
		assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.DAILY_LIMIT);
		jdbc.update("UPDATE ai_settings SET autofill_daily_limit = 3");
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
	}

	@Test
	void providerFailureDoesNotConsumeTheDailyCountAndKeepsOnlyErrorCode() throws Exception {
		when(provider.generateJson(any())).thenThrow(new AiProviderException("HTTP_500"));
		for (int i = 0; i < 5; i++) assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.PROVIDER_FAILED);
		assertThat(usage.usedToday(user, AiFeature.AUTOFILL)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_usage_ledger WHERE status = 'FAILED' AND error_code = 'HTTP_500' AND cost_krw = 0", Integer.class)).isEqualTo(5);
		// 실패 뒤에도 성공은 정상적으로 두 번 쓸 수 있다
		org.mockito.Mockito.doReturn(new AiResponse("{}", 10, 10)).when(provider).generateJson(any());
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
	}

	@Test
	void malformedProviderOutputIsAFailureThatIsNotCounted() throws Exception {
		when(provider.generateJson(any())).thenReturn(new AiResponse("not json", 100, 10));
		assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.PROVIDER_FAILED);
		assertThat(usage.usedToday(user, AiFeature.AUTOFILL)).isZero();
		// 이미 쓰인 토큰 비용은 예산에 반영한다
		assertThat(jdbc.queryForObject("SELECT cost_krw FROM ai_usage_ledger WHERE status = 'FAILED'", BigDecimal.class))
			.isGreaterThan(BigDecimal.ZERO);
	}

	@Test
	void monthlyBudgetCountsInFlightReservationsAndBlocksNewRequests() {
		// 진행 중(끝나지 않은) 요청이 예산을 예약하면 다른 요청은 합계가 예산을 넘는 순간 막힌다
		var first = usage.reserve(user, AiFeature.AUTOFILL, new BigDecimal("3.0"), "m");
		var other = UUID.randomUUID();
		assertThatThrownBy(() -> usage.reserve(other, AiFeature.AUTOFILL, new BigDecimal("2.5"), "m"))
			.isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(AiErrorCode.BUDGET_EXHAUSTED));
		// 막힌 요청은 횟수도 쓰지 않는다
		assertThat(usage.usedToday(other, AiFeature.AUTOFILL)).isZero();
		usage.reserve(other, AiFeature.AUTOFILL, new BigDecimal("1.9"), "m");
		// 실제 비용으로 확정하면 예약이 실제 값으로 바뀐다
		usage.succeed(first, 10, 10, new BigDecimal("0.1"));
		assertThat(usage.monthSpentAndReserved("2026-12")).isEqualByComparingTo("2.0");
	}

	@Test
	void budgetResetsOnTheFirstOfNextMonthKst() {
		usage.succeed(usage.reserve(user, AiFeature.AUTOFILL, new BigDecimal("4.9"), "m"), 1, 1, new BigDecimal("4.9"));
		assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.BUDGET_EXHAUSTED);
		setNow(ZonedDateTime.of(2026, 12, 31, 23, 59, 0, 0, AiClock.ZONE));
		assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.BUDGET_EXHAUSTED);
		setNow(ZonedDateTime.of(2027, 1, 1, 0, 0, 0, 0, AiClock.ZONE));
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
	}

	@Test
	void launchCheckDoesNotUseTheAiBudgetButKeepsItsOwnDailyLimit() {
		usage.succeed(usage.reserve(user, AiFeature.AUTOFILL, new BigDecimal("4.9"), "m"), 1, 1, new BigDecimal("4.9"));
		for (int i = 0; i < 5; i++) {
			gateway.execute(user, AiFeature.LAUNCH_CHECK, BigDecimal.ZERO, () -> AiGateway.Outcome.free("ok"));
		}
		assertThatThrownBy(() -> gateway.execute(user, AiFeature.LAUNCH_CHECK, BigDecimal.ZERO, () -> AiGateway.Outcome.free("ok")))
			.isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(AiErrorCode.DAILY_LIMIT));
	}

	@Test
	void staleReservationsAreSettledAtTheReservedCostAndDoNotRefundTheCount() {
		usage.reserve(user, AiFeature.AUTOFILL, new BigDecimal("4.8"), "m");
		jdbc.update("UPDATE ai_usage_ledger SET created_at = now() - interval '11 minutes'");
		// 오래된 예약은 중단된 요청으로 보고 예약 비용을 쓴 것으로 센다
		assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.BUDGET_EXHAUSTED);
		assertThat(jdbc.queryForObject("SELECT status FROM ai_usage_ledger", String.class)).isEqualTo("ABANDONED");
		assertThat(usage.usedToday(user, AiFeature.AUTOFILL)).isEqualTo(1);
	}

	@Test
	void systemConcurrencyLimitRejectsExtraCallsWithoutUsingTheirCount() throws Exception {
		var release = new CountDownLatch(1);
		var started = new CountDownLatch(2);
		when(provider.generateJson(any())).thenAnswer(inv -> {
			started.countDown();
			release.await(10, TimeUnit.SECONDS);
			return new AiResponse("{}", 1, 1);
		});
		try (var pool = Executors.newFixedThreadPool(2)) {
			var a = pool.submit(() -> gateway.generateJson(UUID.randomUUID(), AiFeature.AUTOFILL, REQUEST));
			var b = pool.submit(() -> gateway.generateJson(UUID.randomUUID(), AiFeature.AUTOFILL, REQUEST));
			assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
			assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.SYSTEM_BUSY);
			assertThat(usage.usedToday(user, AiFeature.AUTOFILL)).isZero();
			release.countDown();
			a.get();
			b.get();
		}
		// 끝난 뒤에는 다시 받는다
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
	}

	@Test
	void concurrentRequestsCannotExceedTheDailyLimit() throws Exception {
		jdbc.update("UPDATE ai_settings SET autofill_daily_limit = 3");
		when(provider.generateJson(any())).thenAnswer(inv -> {
			Thread.sleep(50);
			return new AiResponse("{}", 1, 1);
		});
		var ok = new java.util.concurrent.atomic.AtomicInteger();
		try (var pool = Executors.newFixedThreadPool(8)) {
			var tasks = new java.util.ArrayList<java.util.concurrent.Future<?>>();
			for (int i = 0; i < 8; i++) tasks.add(pool.submit(() -> {
				try { gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST); ok.incrementAndGet(); }
				catch (BusinessException expected) { }
			}));
			for (var t : tasks) t.get();
		}
		assertThat(ok.get()).isLessThanOrEqualTo(3);
		assertThat(usage.usedToday(user, AiFeature.AUTOFILL)).isEqualTo(ok.get());
	}

	@Test
	void masterSwitchOffBlocksGeminiFeaturesButNotLaunchCheck() {
		jdbc.update("UPDATE ai_settings SET ai_enabled = false");
		assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.DISABLED);
		assertThatThrownBy(() -> gateway.generateJson(user, AiFeature.NUBI, REQUEST))
			.isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(AiErrorCode.DISABLED));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_usage_ledger", Integer.class)).isZero();
		gateway.execute(user, AiFeature.LAUNCH_CHECK, BigDecimal.ZERO, () -> AiGateway.Outcome.free("ok"));
	}

	@Test
	void allowListModeLetsOnlyListedMembersIn() {
		jdbc.update("UPDATE ai_settings SET ai_enabled = true, allowlist_only = true");
		assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.DISABLED);
		// 허용 목록에는 실제 회원이 필요하므로 회원 행을 직접 만든다
		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'ai_allowed_one', '허용회원')", user);
		jdbc.update("INSERT INTO ai_allowed_users (user_id) VALUES (?)", user);
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
		jdbc.update("DELETE FROM ai_allowed_users");
		jdbc.update("DELETE FROM users WHERE user_id = ?", user);
	}

	@Test
	void unavailableProviderBlocksBeforeReserving() {
		when(provider.available()).thenReturn(false);
		assertThat(blocked().getErrorCode()).isEqualTo(AiErrorCode.UNAVAILABLE);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_usage_ledger", Integer.class)).isZero();
	}

	@Test
	void neitherLedgerNorUsageKeepRawInput() {
		gateway.generateJson(user, AiFeature.AUTOFILL, REQUEST);
		String dump = jdbc.queryForObject("SELECT string_agg(row_to_json(l)::text, ' ') FROM ai_usage_ledger l", String.class)
				+ jdbc.queryForObject("SELECT coalesce(string_agg(row_to_json(d)::text, ' '), '') FROM ai_daily_usage d", String.class);
		assertThat(dump).doesNotContain("비밀문장").doesNotContain("공개 자료");
	}

}
