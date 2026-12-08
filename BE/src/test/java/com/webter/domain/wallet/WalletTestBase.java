package com.webter.domain.wallet;

import com.webter.IntegrationTest;
import com.webter.domain.wallet.service.TossPaymentsClient;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * 웹전 시험의 공통 준비. 시험은 커밋되는 데이터를 쓰므로(동시성 시험) 회원마다 임의 이름을 만들고, 토스는 외부 호출 없이 FakeToss로 대체한다.
 */
@Import(WalletTestBase.FakeTossConfig.class)
@TestPropertySource(properties = {"app.wallet.identity-salt=test-wallet-salt", "app.analytics.report-min-interval-ms=0"})
public abstract class WalletTestBase extends IntegrationTest {

	/** 외부 호출 없는 토스. 같은 멱등 키의 승인·취소는 한 번만 처리한 것으로 본다. */
	public static class FakeToss implements TossPaymentsClient {

		public final AtomicInteger confirmCalls = new AtomicInteger();
		public final AtomicInteger cancelCalls = new AtomicInteger();
		public final AtomicInteger unavailableNext = new AtomicInteger();
		public volatile String rejectCode;
		public volatile String cancelRejectCode;
		public volatile Long reportedAmount;
		public final Map<String, Payment> payments = new ConcurrentHashMap<>();

		public void reset() {
			confirmCalls.set(0);
			cancelCalls.set(0);
			unavailableNext.set(0);
			rejectCode = null;
			cancelRejectCode = null;
			reportedAmount = null;
		}

		@Override
		public boolean enabled() {
			return true;
		}

		@Override
		public Payment confirm(String paymentKey, String orderId, long amount, String idempotencyKey) {
			confirmCalls.incrementAndGet();
			if (unavailableNext.getAndUpdate(v -> Math.max(0, v - 1)) > 0) {
				// 승인은 토스에서 처리됐는데 응답을 받지 못한 경우를 흉내 낸다
				payments.putIfAbsent(orderId, new Payment(paymentKey, orderId, "DONE", amount));
				throw new Unavailable("timeout", null);
			}
			if (rejectCode != null) {
				throw new Rejected(rejectCode, "거절");
			}
			Payment existing = payments.get(orderId);
			if (existing != null && !existing.paymentKey().equals(paymentKey)) {
				throw new Rejected("ALREADY_PROCESSED_PAYMENT", "이미 처리됨");
			}
			return payments.computeIfAbsent(orderId,
					k -> new Payment(paymentKey, orderId, "DONE", reportedAmount != null ? reportedAmount : amount));
		}

		@Override
		public Payment findByOrderId(String orderId) {
			Payment p = payments.get(orderId);
			if (p == null) {
				throw new Rejected("NOT_FOUND_PAYMENT", "없음");
			}
			return p;
		}

		@Override
		public Payment cancel(String paymentKey, String reason, String idempotencyKey) {
			cancelCalls.incrementAndGet();
			if (cancelRejectCode != null) {
				throw new Rejected(cancelRejectCode, "취소 거절");
			}
			Payment p = payments.values().stream().filter(x -> x.paymentKey().equals(paymentKey)).findFirst().orElseThrow(
					() -> new Rejected("NOT_FOUND_PAYMENT", "없음"));
			return new Payment(p.paymentKey(), p.orderId(), "CANCELED", p.totalAmount());
		}

	}

	@TestConfiguration(proxyBeanMethods = false)
	static class FakeTossConfig {

		@Bean
		@Primary
		FakeToss fakeToss() {
			return new FakeToss();
		}

	}

	@Autowired
	protected JdbcTemplate jdbc;

	@Autowired
	protected FakeToss toss;

	@BeforeEach
	void resetToss() {
		toss.reset();
	}

	protected UUID newUser() {
		String name = "w" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
		return jdbc.queryForObject("insert into users (username, nickname) values (?, ?) returning user_id", UUID.class, name, "웹전시험");
	}

	protected UUID newAdmin() {
		UUID id = newUser();
		jdbc.update("update users set role = 'ADMIN' where user_id = ?", id);
		return id;
	}

	protected void approveTest(UUID user) {
		jdbc.update("insert into wallet_test_accounts (user_id) values (?) on conflict do nothing", user);
	}

	protected long balance(UUID user, String kind) {
		Long b = jdbc.query("select balance from wallets where user_id = ? and kind = ?", rs -> rs.next() ? rs.getLong(1) : null, user, kind);
		return b == null ? 0 : b;
	}

	protected long walletId(UUID user, String kind) {
		return jdbc.queryForObject("select wallet_id from wallets where user_id = ? and kind = ?", Long.class, user, kind);
	}

	@Autowired
	protected com.webter.domain.webservice.repository.WebServiceRepository serviceRepository;

	@Autowired
	protected com.webter.domain.user.repository.UserRepository userRepository;

	@Autowired
	protected com.webter.domain.policy.repository.PolicyDocumentRepository policyRepository;

	/** 공개·운영 중인 서비스. teamId가 있으면 팀 소유다(owner는 등록자). */
	protected long newService(UUID owner, Long teamId, String category) {
		var u = userRepository.findById(owner).orElseThrow();
		String url = "https://hype-" + UUID.randomUUID() + ".example.com";
		var saved = serviceRepository.saveAndFlush(com.webter.domain.webservice.entity.WebService.builder()
			.owner(u)
			.teamId(teamId)
			.name("하입 시험")
			.tagline("한 줄 소개")
			.serviceUrl(url)
			.canonicalUrl(url)
			.projectType(com.webter.domain.webservice.entity.ProjectType.SIDE)
			.priceType(com.webter.domain.webservice.entity.PriceType.FREE)
			.registrationPolicy(policyRepository
				.findByDocumentTypeAndVersion(com.webter.domain.policy.entity.DocumentType.SERVICE_REGISTRATION, "draft-1")
				.orElseThrow())
			.deviceCodes(java.util.List.of(com.webter.domain.webservice.entity.DeviceCode.PC))
			.build());
		if (category != null) {
			jdbc.update("insert into service_categories (service_id, category_id, sort_order) select ?, category_id, 1 from categories where code = ?",
					saved.getId(), category);
		}
		return saved.getId();
	}

	protected long newTeam(UUID owner) {
		String handle = "t" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
		long id = jdbc.queryForObject("insert into teams (public_id, name) values (?, ?) returning team_id", Long.class, handle, "팀 " + handle);
		jdbc.update("insert into team_members (team_id, user_id, role) values (?, ?, 'OWNER')", id, owner);
		return id;
	}

	/** 잔액 = 지급 단위 remaining 합 = 원장 amount 합. */
	protected void assertConsistent(UUID user, String kind) {
		long w = walletId(user, kind);
		long bal = balance(user, kind);
		long lots = jdbc.queryForObject("select coalesce(sum(remaining),0) from wallet_lots where wallet_id = ?", Long.class, w);
		long ledger = jdbc.queryForObject("select coalesce(sum(amount),0) from wallet_transactions where wallet_id = ?", Long.class, w);
		org.assertj.core.api.Assertions.assertThat(bal).as("balance vs lots").isEqualTo(lots);
		org.assertj.core.api.Assertions.assertThat(bal).as("balance vs ledger").isEqualTo(ledger);
		org.assertj.core.api.Assertions.assertThat(bal).isGreaterThanOrEqualTo(0);
	}

}
