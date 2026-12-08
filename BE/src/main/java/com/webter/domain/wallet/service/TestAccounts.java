package com.webter.domain.wallet.service;

import com.webter.domain.admin.service.AdminAudit;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.global.exception.BusinessException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 테스트 충전·이용권 검증을 쓰는 계정. 회원이 테스트 충전을 시작하면 스스로 등록되고, 운영진은 승인·철회하며 조치 이력을 남긴다. */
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

	/**
	 * 테스트 충전을 시작하는 회원을 별도 테스트 지갑을 쓰는 계정으로 등록한다. 회원이 직접 충전을 시작하면 등록되고(승인자 없음),
	 * 이미 등록돼 있으면 그대로 둔다. 테스트 지갑은 운영 지갑과 분리돼 있어 하입(실제 노출)에는 쓸 수 없다.
	 */
	@Transactional
	public void enroll(UUID userId) {
		jdbc.sql("INSERT INTO wallet_test_accounts (user_id) VALUES (:u) ON CONFLICT DO NOTHING").param("u", userId).update();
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
