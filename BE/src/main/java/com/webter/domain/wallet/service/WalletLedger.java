package com.webter.domain.wallet.service;

import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.global.exception.BusinessException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 웹전 지갑·원장의 단일 변경 지점. 모든 변경은 지갑 행을 잠근 뒤 한 트랜잭션에서 원장·지급 단위(lot)·잔액을 함께 바꾼다.
 * 같은 지갑의 변경은 지갑 행 잠금으로 직렬화되므로 idem_key 중복 확인이 경쟁 없이 동작하고, 같은 거래는 한 번만 반영된다.
 * 잔액은 항상 지급 단위 remaining의 합과 같고 원장 amount의 합과도 같다. 음수 잔액은 DB 제약으로도 막는다.
 * 소비·회수는 무료 지급 단위(FREE)부터, 같은 종류에서는 오래된 단위부터 차감한다.
 */
@Component
@RequiredArgsConstructor
public class WalletLedger {

	public enum Kind {
		OPERATING, TEST
	}

	/** 거래 결과. duplicate=true이면 같은 idem_key의 거래가 이미 있어 아무것도 바꾸지 않았다. */
	public record Result(long txId, long balanceAfter, boolean duplicate) {
	}

	private final JdbcClient jdbc;

	/** 지갑이 없으면 만들고 ID를 돌려준다(동시 생성도 하나만 남는다). */
	public long walletId(UUID userId, Kind kind) {
		jdbc.sql("INSERT INTO wallets (user_id, kind) VALUES (:u, :k) ON CONFLICT (user_id, kind) DO NOTHING")
			.param("u", userId)
			.param("k", kind.name())
			.update();
		return jdbc.sql("SELECT wallet_id FROM wallets WHERE user_id = :u AND kind = :k")
			.param("u", userId)
			.param("k", kind.name())
			.query(Long.class)
			.single();
	}

	public Optional<Long> findWalletId(UUID userId, Kind kind) {
		return jdbc.sql("SELECT wallet_id FROM wallets WHERE user_id = :u AND kind = :k")
			.param("u", userId)
			.param("k", kind.name())
			.query(Long.class)
			.optional();
	}

	public long balance(UUID userId, Kind kind) {
		return jdbc.sql("SELECT balance FROM wallets WHERE user_id = :u AND kind = :k")
			.param("u", userId)
			.param("k", kind.name())
			.query(Long.class)
			.optional()
			.orElse(0L);
	}

	private long lock(long walletId) {
		return jdbc.sql("SELECT balance FROM wallets WHERE wallet_id = :w FOR UPDATE").param("w", walletId).query(Long.class).single();
	}

	private Optional<Result> existing(String idemKey) {
		return jdbc.sql("SELECT tx_id, balance_after FROM wallet_transactions WHERE idem_key = :k")
			.param("k", idemKey)
			.query((rs, i) -> new Result(rs.getLong(1), rs.getLong(2), true))
			.optional();
	}

	private long insertTx(long walletId, String kind, String reason, int amount, long balanceAfter, String idemKey, String refType,
			String refId, String memo, UUID actor) {
		return jdbc.sql("""
				INSERT INTO wallet_transactions (wallet_id, kind, reason_code, amount, balance_after, idem_key, ref_type, ref_id, memo, actor_id)
				VALUES (:w, :kind, :reason, :amt, :bal, :idem, :rt, :rid, :memo, :actor) RETURNING tx_id""")
			.param("w", walletId)
			.param("kind", kind)
			.param("reason", reason)
			.param("amt", amount)
			.param("bal", balanceAfter)
			.param("idem", idemKey)
			.param("rt", refType)
			.param("rid", refId)
			.param("memo", memo)
			.param("actor", actor)
			.query(Long.class)
			.single();
	}

	/** 무료 지급(FREE 단위 생성). 가입·등록 보상과 운영진 지급에 쓴다. */
	@Transactional
	public Result grant(long walletId, String reason, int amount, String idemKey, String refType, String refId, String memo, UUID actor) {
		requirePositive(amount);
		long balance = lock(walletId);
		var dup = existing(idemKey);
		if (dup.isPresent()) {
			return dup.get();
		}
		long after = balance + amount;
		long tx = insertTx(walletId, "GRANT", reason, amount, after, idemKey, refType, refId, memo, actor);
		jdbc.sql("INSERT INTO wallet_lots (wallet_id, source, granted, remaining) VALUES (:w, 'FREE', :a, :a)")
			.param("w", walletId)
			.param("a", amount)
			.update();
		setBalance(walletId, after);
		return new Result(tx, after, false);
	}

	/** 충전 지급(주문별 CHARGE 단위 생성). 결제 승인이 검증된 주문만 호출한다. */
	@Transactional
	public Result charge(long walletId, String orderId, int amount, String idemKey) {
		requirePositive(amount);
		long balance = lock(walletId);
		var dup = existing(idemKey);
		if (dup.isPresent()) {
			return dup.get();
		}
		long after = balance + amount;
		long tx = insertTx(walletId, "CHARGE", "TEST_CHARGE", amount, after, idemKey, "ORDER", orderId, null, null);
		jdbc.sql("INSERT INTO wallet_lots (wallet_id, source, order_id, granted, remaining) VALUES (:w, 'CHARGE', :o, :a, :a)")
			.param("w", walletId)
			.param("o", orderId)
			.param("a", amount)
			.update();
		setBalance(walletId, after);
		return new Result(tx, after, false);
	}

	/** 차감. 잔액이 부족하면 아무것도 바꾸지 않고 INSUFFICIENT로 거절한다. */
	@Transactional
	public Result spend(long walletId, String reason, int amount, String idemKey, String refType, String refId, String memo) {
		return take(walletId, "SPEND", reason, amount, idemKey, refType, refId, memo, null, WalletErrorCode.INSUFFICIENT);
	}

	/** 운영진 회수. 잔액이 부족하면 일부만 회수하지 않고 전체를 거절한다. */
	@Transactional
	public Result revoke(long walletId, int amount, String idemKey, String memo, UUID actor) {
		return take(walletId, "REVOKE", "ADMIN_REVOKE", amount, idemKey, "ADMIN", null, memo, actor, WalletErrorCode.SELF_REVOKE_REJECTED);
	}

	private Result take(long walletId, String kind, String reason, int amount, String idemKey, String refType, String refId, String memo,
			UUID actor, WalletErrorCode insufficient) {
		requirePositive(amount);
		long balance = lock(walletId);
		var dup = existing(idemKey);
		if (dup.isPresent()) {
			return dup.get();
		}
		if (balance < amount) {
			throw new BusinessException(insufficient);
		}
		long after = balance - amount;
		long tx = insertTx(walletId, kind, reason, -amount, after, idemKey, refType, refId, memo, actor);
		record Lot(long id, int remaining) {
		}
		List<Lot> lots = jdbc.sql("""
				SELECT lot_id, remaining FROM wallet_lots WHERE wallet_id = :w AND remaining > 0
				ORDER BY (source = 'FREE') DESC, lot_id ASC FOR UPDATE""")
			.param("w", walletId)
			.query((rs, i) -> new Lot(rs.getLong(1), rs.getInt(2)))
			.list();
		int left = amount;
		for (Lot lot : lots) {
			if (left == 0) {
				break;
			}
			int use = Math.min(left, lot.remaining());
			jdbc.sql("UPDATE wallet_lots SET remaining = remaining - :u WHERE lot_id = :l").param("u", use).param("l", lot.id()).update();
			jdbc.sql("INSERT INTO wallet_lot_uses (tx_id, lot_id, amount) VALUES (:t, :l, :u)")
				.param("t", tx)
				.param("l", lot.id())
				.param("u", use)
				.update();
			left -= use;
		}
		if (left != 0) {
			// 잔액과 지급 단위가 어긋난 경우. 아무것도 저장하지 않는다
			throw new IllegalStateException("wallet lots do not cover balance: wallet=" + walletId);
		}
		setBalance(walletId, after);
		return new Result(tx, after, false);
	}

	/**
	 * 이전 차감(spendIdemKey)을 같은 지급 단위로 되돌린다. 생성 실패·시스템 오류·운영진 확인 복원에 쓴다.
	 * 이미 되돌렸으면 아무것도 바꾸지 않는다(복원 거래의 idem_key도 한 번만 쓰인다).
	 */
	@Transactional
	public Result restore(long walletId, String spendIdemKey, String restoreIdemKey, String reason, UUID actor) {
		long balance = lock(walletId);
		var dup = existing(restoreIdemKey);
		if (dup.isPresent()) {
			return dup.get();
		}
		Long spendTx = jdbc.sql("SELECT tx_id FROM wallet_transactions WHERE idem_key = :k AND wallet_id = :w AND kind = 'SPEND'")
			.param("k", spendIdemKey)
			.param("w", walletId)
			.query(Long.class)
			.optional()
			.orElseThrow(() -> new BusinessException(WalletErrorCode.NOT_FOUND));
		record Use(long lot, int open) {
		}
		List<Use> uses = jdbc.sql("SELECT lot_id, amount - restored FROM wallet_lot_uses WHERE tx_id = :t AND amount > restored FOR UPDATE")
			.param("t", spendTx)
			.query((rs, i) -> new Use(rs.getLong(1), rs.getInt(2)))
			.list();
		int total = 0;
		for (Use u : uses) {
			jdbc.sql("UPDATE wallet_lots SET remaining = remaining + :a WHERE lot_id = :l").param("a", u.open()).param("l", u.lot()).update();
			jdbc.sql("UPDATE wallet_lot_uses SET restored = amount WHERE tx_id = :t AND lot_id = :l").param("t", spendTx).param("l", u.lot()).update();
			total += u.open();
		}
		if (total == 0) {
			return new Result(spendTx, balance, true);
		}
		long after = balance + total;
		long tx = insertTx(walletId, "RESTORE", reason, total, after, restoreIdemKey, "TX", String.valueOf(spendTx), null, actor);
		setBalance(walletId, after);
		return new Result(tx, after, false);
	}

	/**
	 * 충전 주문의 지급분을 전혀 쓰지 않았을 때만 전체를 취소한다(부분 취소 없음). 사용했다면 NOT_CANCELABLE.
	 * 지급 단위를 0으로 만들고 CANCEL 거래로 잔액에서 뺀다.
	 */
	@Transactional
	public Result cancelOrderLot(long walletId, String orderId, String idemKey) {
		long balance = lock(walletId);
		var dup = existing(idemKey);
		if (dup.isPresent()) {
			return dup.get();
		}
		record Lot(long id, int granted, int remaining) {
		}
		Lot lot = jdbc.sql("SELECT lot_id, granted, remaining FROM wallet_lots WHERE order_id = :o AND wallet_id = :w FOR UPDATE")
			.param("o", orderId)
			.param("w", walletId)
			.query((rs, i) -> new Lot(rs.getLong(1), rs.getInt(2), rs.getInt(3)))
			.optional()
			.orElseThrow(() -> new BusinessException(WalletErrorCode.NOT_FOUND));
		if (lot.remaining() != lot.granted()) {
			throw new BusinessException(WalletErrorCode.NOT_CANCELABLE);
		}
		long after = balance - lot.granted();
		long tx = insertTx(walletId, "CANCEL", "ORDER_CANCEL", -lot.granted(), after, idemKey, "ORDER", orderId, null, null);
		jdbc.sql("UPDATE wallet_lots SET remaining = 0 WHERE lot_id = :l").param("l", lot.id()).update();
		setBalance(walletId, after);
		return new Result(tx, after, false);
	}

	/** 외부 취소가 확정 실패했을 때 취소 처리한 지급 단위를 되돌린다. */
	@Transactional
	public Result revertOrderCancel(long walletId, String orderId, String idemKey) {
		long balance = lock(walletId);
		var dup = existing(idemKey);
		if (dup.isPresent()) {
			return dup.get();
		}
		int granted = jdbc.sql("SELECT granted FROM wallet_lots WHERE order_id = :o AND wallet_id = :w AND remaining = 0 FOR UPDATE")
			.param("o", orderId)
			.param("w", walletId)
			.query(Integer.class)
			.optional()
			.orElseThrow(() -> new BusinessException(WalletErrorCode.NOT_FOUND));
		long after = balance + granted;
		long tx = insertTx(walletId, "RESTORE", "ORDER_CANCEL_REVERT", granted, after, idemKey, "ORDER", orderId, null, null);
		jdbc.sql("UPDATE wallet_lots SET remaining = granted WHERE order_id = :o").param("o", orderId).update();
		setBalance(walletId, after);
		return new Result(tx, after, false);
	}

	private void setBalance(long walletId, long balance) {
		jdbc.sql("UPDATE wallets SET balance = :b WHERE wallet_id = :w").param("b", balance).param("w", walletId).update();
	}

	private static void requirePositive(int amount) {
		if (amount <= 0) {
			throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
	}

	/** 점검용: 지갑 잔액이 지급 단위 합·원장 합과 같은지. */
	public boolean consistent(long walletId) {
		return Boolean.TRUE.equals(jdbc.sql("""
				SELECT w.balance = COALESCE((SELECT SUM(remaining) FROM wallet_lots WHERE wallet_id = w.wallet_id), 0)
				   AND w.balance = COALESCE((SELECT SUM(amount) FROM wallet_transactions WHERE wallet_id = w.wallet_id), 0)
				FROM wallets w WHERE w.wallet_id = :w""")
			.param("w", walletId)
			.query(Boolean.class)
			.single());
	}

}
