package com.webter.domain.wallet.service;

import com.webter.domain.admin.service.AdminAudit;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.global.exception.BusinessException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 테스트 충전·이용권 검증을 승인받은 계정. 승인은 운영진만 하고 조치 이력을 남긴다. */
@Service
@RequiredArgsConstructor
public class TestAccounts {

	private final JdbcClient jdbc;

	private final AdminAudit audit;

	public boolean approved(UUID userId) {
		return Boolean.TRUE.equals(jdbc.sql("SELECT EXISTS (SELECT 1 FROM wallet_test_accounts WHERE user_id = :u)")
			.param("u", userId)
			.query(Boolean.class)
			.single());
	}

	/** 테스트 모드(분석 권한 제한 검증)를 켜 둔 승인 계정인지. 승인이 철회되면 항상 false다. */
	public boolean testMode(UUID userId) {
		return Boolean.TRUE.equals(jdbc.sql("SELECT COALESCE((SELECT test_mode FROM wallet_test_accounts WHERE user_id = :u), FALSE)")
			.param("u", userId)
			.query(Boolean.class)
			.single());
	}

	public UUID customerKey(UUID userId) {
		return jdbc.sql("SELECT customer_key FROM wallet_test_accounts WHERE user_id = :u")
			.param("u", userId)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> new BusinessException(WalletErrorCode.TEST_ACCOUNT_REQUIRED));
	}

	public void require(UUID userId) {
		if (!approved(userId)) {
			throw new BusinessException(WalletErrorCode.TEST_ACCOUNT_REQUIRED);
		}
	}

	@Transactional
	public void setTestMode(UUID userId, boolean enabled) {
		if (jdbc.sql("UPDATE wallet_test_accounts SET test_mode = :m WHERE user_id = :u").param("m", enabled).param("u", userId).update() == 0) {
			throw new BusinessException(WalletErrorCode.TEST_ACCOUNT_REQUIRED);
		}
	}

	@Transactional
	public void setApproved(UUID admin, UUID userId, boolean approved, String reason) {
		WalletSettingsService.requireReason(reason);
		boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE user_id = :u)").param("u", userId).query(Boolean.class).single();
		if (!exists) {
			throw new BusinessException(WalletErrorCode.NOT_FOUND);
		}
		boolean was = approved(userId);
		if (approved && !was) {
			jdbc.sql("INSERT INTO wallet_test_accounts (user_id, approved_by) VALUES (:u, :a) ON CONFLICT DO NOTHING")
				.param("u", userId)
				.param("a", admin)
				.update();
		}
		else if (!approved && was) {
			jdbc.sql("DELETE FROM wallet_test_accounts WHERE user_id = :u").param("u", userId).update();
		}
		audit.record(admin, "WALLET", userId.toString(), approved ? "TEST_ACCOUNT_APPROVE" : "TEST_ACCOUNT_REVOKE", reason.strip(),
				AdminAudit.state("approved", was), AdminAudit.state("approved", approved));
	}

}
