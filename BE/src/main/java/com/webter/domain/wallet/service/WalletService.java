package com.webter.domain.wallet.service;

import com.webter.domain.admin.service.AdminAudit;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.WalletLedger.Kind;
import com.webter.global.exception.BusinessException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 지갑 조회(마이페이지)와 운영진 지급·회수. */
@Service
@RequiredArgsConstructor
public class WalletService {

	public record Summary(long operatingBalance, Long testBalance, boolean testAccount, boolean testMode) {
	}

	public record Tx(long id, String wallet, String kind, String reason, int amount, long balanceAfter, String memo, Instant createdAt) {
	}

	public record TxPage(List<Tx> items, Long nextBefore) {
	}

	private final JdbcClient jdbc;

	private final WalletLedger ledger;

	private final TestAccounts testAccounts;

	private final AdminAudit audit;

	public Summary summary(UUID userId) {
		boolean test = testAccounts.approved(userId);
		return new Summary(ledger.balance(userId, Kind.OPERATING), test ? ledger.balance(userId, Kind.TEST) : null, test,
				test && testAccounts.testMode(userId));
	}

	/** 거래 내역(최신순). 본인 지갑만 보이며 before는 이전 페이지의 마지막 거래 번호다. 테스트 계정이 아니면 운영 지갑만 있다. */
	public TxPage transactions(UUID userId, Kind kind, Long before, int limit) {
		int size = Math.min(Math.max(limit, 1), 50);
		List<Tx> rows = jdbc.sql("""
				SELECT t.tx_id, w.kind, t.kind, t.reason_code, t.amount, t.balance_after, t.memo, t.created_at
				FROM wallet_transactions t JOIN wallets w ON w.wallet_id = t.wallet_id
				WHERE w.user_id = :u AND w.kind = :k AND (CAST(:b AS BIGINT) IS NULL OR t.tx_id < :b)
				ORDER BY t.tx_id DESC LIMIT :n""")
			.param("u", userId)
			.param("k", kind.name())
			.param("b", before)
			.param("n", size + 1)
			.query((rs, i) -> new Tx(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getLong(6),
					rs.getString(7), rs.getTimestamp(8).toInstant()))
			.list();
		boolean more = rows.size() > size;
		List<Tx> items = more ? rows.subList(0, size) : rows;
		return new TxPage(items, more ? items.get(items.size() - 1).id() : null);
	}

	/** 운영진 지급. 사유를 필수로 받아 조치 이력을 남기며, 같은 requestKey의 재시도는 한 번만 지급한다. */
	@Transactional
	public WalletLedger.Result adminGrant(UUID admin, UUID target, Kind kind, int amount, String reason, String requestKey) {
		return adminMove(admin, target, kind, amount, reason, requestKey, true);
	}

	/** 운영진 회수. 잔액이 부족하면 일부만 회수하지 않고 전체를 거절한다. */
	@Transactional
	public WalletLedger.Result adminRevoke(UUID admin, UUID target, Kind kind, int amount, String reason, String requestKey) {
		return adminMove(admin, target, kind, amount, reason, requestKey, false);
	}

	private WalletLedger.Result adminMove(UUID admin, UUID target, Kind kind, int amount, String reason, String requestKey, boolean grant) {
		WalletSettingsService.requireReason(reason);
		if (amount < 1 || amount > 100_000 || requestKey == null || requestKey.isBlank() || requestKey.length() > 64) {
			throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
		boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE user_id = :u)").param("u", target).query(Boolean.class).single();
		if (!exists) {
			throw new BusinessException(WalletErrorCode.NOT_FOUND);
		}
		if (kind == Kind.TEST && !testAccounts.approved(target)) {
			throw new BusinessException(WalletErrorCode.TEST_ACCOUNT_REQUIRED);
		}
		long wallet = ledger.walletId(target, kind);
		long before = ledger.balance(target, kind);
		String idem = "admin:" + (grant ? "grant:" : "revoke:") + target + ":" + requestKey;
		var result = grant ? ledger.grant(wallet, "ADMIN_GRANT", amount, idem, "ADMIN", admin.toString(), reason.strip(), admin)
				: ledger.revoke(wallet, amount, idem, reason.strip(), admin);
		if (!result.duplicate()) {
			audit.record(admin, "WALLET", target.toString(), grant ? "WALLET_GRANT" : "WALLET_REVOKE", reason.strip(),
					AdminAudit.state("wallet", kind.name(), "balance", before),
					AdminAudit.state("wallet", kind.name(), "balance", result.balanceAfter(), "amount", amount));
		}
		return result;
	}

	public record AdminLookup(String userId, String username, String nickname, long operatingBalance, Long testBalance, boolean testAccount,
			List<Tx> recent) {
	}

	public AdminLookup lookup(String key) {
		var row = jdbc.sql("""
				SELECT user_id, username, nickname FROM users WHERE username = :k OR CAST(user_id AS TEXT) = :k LIMIT 1""")
			.param("k", key.strip())
			.query((rs, i) -> new String[] {rs.getString(1), rs.getString(2), rs.getString(3)})
			.optional()
			.orElseThrow(() -> new BusinessException(WalletErrorCode.NOT_FOUND));
		UUID id = UUID.fromString(row[0]);
		var s = summary(id);
		List<Tx> recent = jdbc.sql("""
				SELECT t.tx_id, w.kind, t.kind, t.reason_code, t.amount, t.balance_after, t.memo, t.created_at
				FROM wallet_transactions t JOIN wallets w ON w.wallet_id = t.wallet_id
				WHERE w.user_id = :u ORDER BY t.tx_id DESC LIMIT 30""")
			.param("u", id)
			.query((rs, i) -> new Tx(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getLong(6),
					rs.getString(7), rs.getTimestamp(8).toInstant()))
			.list();
		return new AdminLookup(row[0], row[1], row[2], s.operatingBalance(), s.testBalance(), s.testAccount(), recent);
	}

}
