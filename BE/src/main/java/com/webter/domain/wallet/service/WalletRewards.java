package com.webter.domain.wallet.service;

import com.webter.domain.wallet.service.WalletLedger.Kind;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 가입·첫 적격 서비스 등록 보상. 지급은 호출한 트랜잭션이 커밋된 뒤 별도 트랜잭션에서 하므로 보상 오류가 가입·등록을 막지 않는다.
 * 같은 로그인 계정의 탈퇴·재가입으로 같은 보상을 다시 받지 못하도록 로그인 제공자 식별자의 HMAC 해시와 보상 종류만 남긴다
 * (회원·이메일·원문 식별자와 연결하지 않는다). 해시용 비밀값(app.wallet.identity-salt)이 없으면 보상을 지급하지 않는다.
 * 지급은 회원마다 보상 종류별 한 번이고(idem_key) 해시 확인과 지급이 한 트랜잭션이라 함께 반영되거나 함께 취소된다.
 */
@Slf4j
@Service
public class WalletRewards {

	private final JdbcClient jdbc;

	private final WalletLedger ledger;

	private final WalletSettingsService settings;

	private final String salt;

	public WalletRewards(JdbcClient jdbc, WalletLedger ledger, WalletSettingsService settings,
			@Value("${app.wallet.identity-salt:}") String salt) {
		this.jdbc = jdbc;
		this.ledger = ledger;
		this.settings = settings;
		this.salt = salt;
	}

	/** 가입 완료 트랜잭션이 커밋된 뒤 가입 보상을 지급한다. */
	public void afterSignup(UUID userId, String providerSubject) {
		afterCommit(() -> grant(userId, "SIGNUP", providerSubject));
	}

	/** 서비스 등록 트랜잭션이 커밋된 뒤 첫 적격 등록 보상을 지급한다(공개·운영 중으로 새로 등록된 서비스, 등록자 기준). */
	public void afterServiceRegistered(UUID registrantId) {
		afterCommit(() -> grant(registrantId, "FIRST_SERVICE", null));
	}

	private void afterCommit(Runnable action) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					run(action);
				}
			});
		}
		else {
			run(action);
		}
	}

	private static void run(Runnable action) {
		try {
			action.run();
		}
		catch (RuntimeException e) {
			log.warn("웹전 보상 지급에 실패했습니다: {}", e.getClass().getSimpleName());
		}
	}

	/** @return 지급했으면 true. 이미 받았거나 보상량 0이거나 설정이 없으면 false */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public boolean grant(UUID userId, String type, String providerSubject) {
		if (salt == null || salt.isBlank()) {
			log.warn("app.wallet.identity-salt 가 없어 웹전 보상을 지급하지 않습니다.");
			return false;
		}
		int amount = "SIGNUP".equals(type) ? settings.get().signupReward() : settings.get().firstServiceReward();
		if (amount <= 0) {
			return false;
		}
		String subject = providerSubject != null ? providerSubject
				: jdbc.sql("SELECT provider_subject FROM oauth_identities WHERE user_id = :u AND provider = 'GOOGLE'")
					.param("u", userId)
					.query(String.class)
					.optional()
					.orElse("USER:" + userId);
		int claimed = jdbc.sql("""
				INSERT INTO wallet_reward_claims (identity_hash, reward_type) VALUES (:h, :t) ON CONFLICT DO NOTHING""")
			.param("h", hashOf(subject))
			.param("t", type)
			.update();
		if (claimed == 0) {
			return false;
		}
		long wallet = ledger.walletId(userId, Kind.OPERATING);
		var result = ledger.grant(wallet, type + "_REWARD", amount, "reward:" + type + ":" + userId, "REWARD", type, null, null);
		if (result.duplicate()) {
			// 같은 회원이 이미 받았다면 방금 만든 해시 행은 의미가 같으므로 그대로 둔다
			return false;
		}
		return true;
	}

	public String hashOf(String subject) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(salt.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(("GOOGLE:" + subject).getBytes(StandardCharsets.UTF_8)));
		}
		catch (java.security.GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

}
