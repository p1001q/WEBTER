package com.webter.domain.wallet;

import static org.assertj.core.api.Assertions.assertThat;

import com.webter.domain.wallet.service.WalletRewards;
import com.webter.domain.wallet.service.WalletSettingsService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 가입·첫 등록 보상: 한 번만 지급, 재가입 중복 방지(해시만 보존), 소급 없음, 설정 반영.
class WalletRewardTests extends WalletTestBase {

	@Autowired
	WalletRewards rewards;

	@Autowired
	WalletSettingsService settings;

	static String subject() {
		return "sub-" + UUID.randomUUID();
	}

	@Test
	void signupRewardIsGrantedOnceAsFreeWebjeon() {
		UUID u = newUser();
		String sub = subject();
		assertThat(rewards.grant(u, "SIGNUP", sub)).isTrue();
		assertThat(rewards.grant(u, "SIGNUP", sub)).isFalse();
		assertThat(balance(u, "OPERATING")).isEqualTo(30);
		assertThat(jdbc.queryForObject("select source from wallet_lots where wallet_id = ?", String.class, walletId(u, "OPERATING"))).isEqualTo("FREE");
		assertConsistent(u, "OPERATING");
	}

	@Test
	void firstServiceRewardIsSeparateAndOnce() {
		UUID u = newUser();
		jdbc.update("insert into oauth_identities (user_id, provider_subject) values (?, ?)", u, subject());
		rewards.afterServiceRegistered(u);
		rewards.afterServiceRegistered(u);
		assertThat(balance(u, "OPERATING")).isEqualTo(30);
		rewards.afterSignup(u, subject());
		assertThat(balance(u, "OPERATING")).isEqualTo(60);
		assertConsistent(u, "OPERATING");
	}

	@Test
	void rejoiningWithSameLoginDoesNotPayAgain() {
		String sub = subject();
		UUID first = newUser();
		assertThat(rewards.grant(first, "SIGNUP", sub)).isTrue();
		jdbc.update("delete from users where user_id = ?", first);
		UUID again = newUser();
		assertThat(rewards.grant(again, "SIGNUP", sub)).isFalse();
		assertThat(balance(again, "OPERATING")).isZero();
		// 탈퇴하면 지갑은 함께 지워지지만 재가입 방지용 해시는 남는다. 해시 표에는 회원·원문·이메일이 없다
		assertThat(jdbc.queryForObject("select count(*) from wallet_reward_claims where identity_hash = ?", Integer.class, rewards.hashOf(sub)))
			.isEqualTo(1);
		var columns = jdbc.queryForList("select column_name from information_schema.columns where table_name = 'wallet_reward_claims'", String.class);
		assertThat(columns).containsExactlyInAnyOrder("identity_hash", "reward_type", "claimed_on");
		assertThat(rewards.hashOf(sub)).doesNotContain(sub).hasSize(64);
	}

	@Test
	void concurrentSignupGrantsPayOnce() throws Exception {
		UUID u = newUser();
		String sub = subject();
		var pool = java.util.concurrent.Executors.newFixedThreadPool(8);
		var jobs = new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
		for (int i = 0; i < 8; i++) {
			jobs.add(pool.submit(() -> rewards.grant(u, "SIGNUP", sub)));
		}
		int paid = 0;
		for (var j : jobs) {
			paid += j.get() ? 1 : 0;
		}
		pool.shutdown();
		assertThat(paid).isEqualTo(1);
		assertThat(balance(u, "OPERATING")).isEqualTo(30);
		assertConsistent(u, "OPERATING");
	}

	@Test
	void rewardAmountComesFromSettingsAndAppliesOnlyToLaterGrants() {
		UUID admin = newAdmin();
		UUID early = newUser();
		rewards.grant(early, "SIGNUP", subject());
		var s = settings.get();
		settings.update(admin, new WalletSettingsService.Settings(40, s.firstServiceReward(), s.reportTicketPrice(), s.dayPassPrice(),
				s.monthPassPrice(), s.hypePrice(), true, true, true, true), "보상량 조정");
		try {
			UUID late = newUser();
			rewards.grant(late, "SIGNUP", subject());
			assertThat(balance(late, "OPERATING")).isEqualTo(40);
			assertThat(balance(early, "OPERATING")).isEqualTo(30);
		}
		finally {
			settings.update(admin, s, "원복");
		}
	}

	@Test
	void withoutSaltNothingIsGranted() {
		var noSalt = new WalletRewards(null, null, null, "");
		assertThat(noSalt.grant(UUID.randomUUID(), "SIGNUP", "x")).isFalse();
	}

}
