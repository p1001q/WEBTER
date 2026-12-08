package com.webter.domain.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.WalletLedger;
import com.webter.domain.wallet.service.WalletLedger.Kind;
import com.webter.global.exception.BusinessException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 지갑 원장 코어: 지급·차감·복원·회수의 정합성, 음수 잔액 방지, 멱등성, 동시성.
class WalletLedgerTests extends WalletTestBase {

	@Autowired
	WalletLedger ledger;

	@Test
	void grantAndSpendKeepBalanceEqualToLotsAndLedger() {
		UUID u = newUser();
		long w = ledger.walletId(u, Kind.OPERATING);
		ledger.grant(w, "SIGNUP_REWARD", 30, "t:" + u + ":g1", "T", null, null, null);
		ledger.spend(w, "TICKET_PURCHASE", 10, "t:" + u + ":s1", "T", null, null);
		assertThat(balance(u, "OPERATING")).isEqualTo(20);
		assertConsistent(u, "OPERATING");
	}

	@Test
	void duplicateIdempotencyKeyAppliesOnce() {
		UUID u = newUser();
		long w = ledger.walletId(u, Kind.OPERATING);
		var a = ledger.grant(w, "ADMIN_GRANT", 50, "dup:" + u, "T", null, null, null);
		var b = ledger.grant(w, "ADMIN_GRANT", 50, "dup:" + u, "T", null, null, null);
		assertThat(a.duplicate()).isFalse();
		assertThat(b.duplicate()).isTrue();
		assertThat(balance(u, "OPERATING")).isEqualTo(50);
		var s1 = ledger.spend(w, "X", 20, "sp:" + u, "T", null, null);
		var s2 = ledger.spend(w, "X", 20, "sp:" + u, "T", null, null);
		assertThat(s2.duplicate()).isTrue();
		assertThat(s1.txId()).isEqualTo(s2.txId());
		assertThat(balance(u, "OPERATING")).isEqualTo(30);
		assertConsistent(u, "OPERATING");
	}

	@Test
	void overdraftIsRejectedWithoutChange() {
		UUID u = newUser();
		long w = ledger.walletId(u, Kind.OPERATING);
		ledger.grant(w, "ADMIN_GRANT", 10, "g:" + u, "T", null, null, null);
		assertThatThrownBy(() -> ledger.spend(w, "X", 11, "o:" + u, "T", null, null)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(WalletErrorCode.INSUFFICIENT));
		assertThat(balance(u, "OPERATING")).isEqualTo(10);
		assertThat(jdbc.queryForObject("select count(*) from wallet_transactions where wallet_id = ?", Integer.class, w)).isEqualTo(1);
		assertThatThrownBy(() -> ledger.spend(w, "X", 0, "z:" + u, "T", null, null)).isInstanceOf(BusinessException.class);
	}

	@Test
	void spendsFreeLotsBeforeChargedLots() {
		UUID u = newUser();
		long w = ledger.walletId(u, Kind.TEST);
		jdbc.update("insert into wallet_charge_orders (order_id, user_id, wallet_id, amount_krw, webjeon, status) values (?,?,?,?,?, 'PAID')",
				"O-" + u, u, w, 1000, 100);
		ledger.charge(w, "O-" + u, 100, "c:" + u);
		ledger.grant(w, "ADMIN_GRANT", 30, "g:" + u, "T", null, null, null);
		ledger.spend(w, "X", 40, "s:" + u, "T", null, null);
		// 무료 30을 먼저 쓰고 충전분에서 10
		assertThat(jdbc.queryForObject("select remaining from wallet_lots where wallet_id = ? and source = 'FREE'", Integer.class, w)).isZero();
		assertThat(jdbc.queryForObject("select remaining from wallet_lots where wallet_id = ? and source = 'CHARGE'", Integer.class, w)).isEqualTo(90);
		assertConsistent(u, "TEST");
	}

	@Test
	void restoreReturnsToSameLotsAndIsIdempotent() {
		UUID u = newUser();
		long w = ledger.walletId(u, Kind.OPERATING);
		ledger.grant(w, "ADMIN_GRANT", 30, "g:" + u, "T", null, null, null);
		ledger.spend(w, "X", 12, "s:" + u, "T", null, null);
		var r1 = ledger.restore(w, "s:" + u, "r:" + u, "RESTORE", null);
		var r2 = ledger.restore(w, "s:" + u, "r:" + u, "RESTORE", null);
		var r3 = ledger.restore(w, "s:" + u, "r-other:" + u, "RESTORE", null);
		assertThat(r1.duplicate()).isFalse();
		assertThat(r2.duplicate()).isTrue();
		assertThat(r3.duplicate()).isTrue();
		assertThat(balance(u, "OPERATING")).isEqualTo(30);
		assertConsistent(u, "OPERATING");
	}

	@Test
	void revokeRejectsWholeWhenBalanceIsShort() {
		UUID u = newUser();
		long w = ledger.walletId(u, Kind.OPERATING);
		ledger.grant(w, "ADMIN_GRANT", 10, "g:" + u, "T", null, null, null);
		assertThatThrownBy(() -> ledger.revoke(w, 11, "rv:" + u, "사유", null)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(WalletErrorCode.SELF_REVOKE_REJECTED));
		assertThat(balance(u, "OPERATING")).isEqualTo(10);
		ledger.revoke(w, 10, "rv2:" + u, "사유", null);
		assertThat(balance(u, "OPERATING")).isZero();
		assertConsistent(u, "OPERATING");
	}

	@Test
	void concurrentSpendsNeverGoNegativeAndMatchLedger() throws Exception {
		UUID u = newUser();
		long w = ledger.walletId(u, Kind.OPERATING);
		ledger.grant(w, "ADMIN_GRANT", 100, "g:" + u, "T", null, null, null);
		int threads = 24;
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Boolean>> results = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			int n = i;
			Callable<Boolean> job = () -> {
				start.await();
				try {
					ledger.spend(w, "X", 10, "cs:" + u + ":" + n, "T", null, null);
					return true;
				}
				catch (BusinessException e) {
					return false;
				}
			};
			results.add(pool.submit(job));
		}
		start.countDown();
		int ok = 0;
		for (var f : results) {
			ok += f.get() ? 1 : 0;
		}
		pool.shutdown();
		assertThat(ok).isEqualTo(10);
		assertThat(balance(u, "OPERATING")).isZero();
		assertConsistent(u, "OPERATING");
	}

	@Test
	void concurrentSameKeyGrantAppliesOnce() throws Exception {
		UUID u = newUser();
		long w = ledger.walletId(u, Kind.OPERATING);
		int threads = 16;
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Boolean>> results = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			results.add(pool.submit(() -> {
				start.await();
				return ledger.grant(w, "ADMIN_GRANT", 25, "same:" + u, "T", null, null, null).duplicate();
			}));
		}
		start.countDown();
		int applied = 0;
		for (var f : results) {
			applied += f.get() ? 0 : 1;
		}
		pool.shutdown();
		assertThat(applied).isEqualTo(1);
		assertThat(balance(u, "OPERATING")).isEqualTo(25);
		assertConsistent(u, "OPERATING");
	}

	@Test
	void concurrentWalletCreationLeavesSingleWallet() throws Exception {
		UUID u = newUser();
		ExecutorService pool = Executors.newFixedThreadPool(8);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Long>> ids = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			ids.add(pool.submit(() -> {
				start.await();
				return ledger.walletId(u, Kind.OPERATING);
			}));
		}
		start.countDown();
		long first = ids.get(0).get();
		for (var f : ids) {
			assertThat(f.get()).isEqualTo(first);
		}
		pool.shutdown();
		assertThat(jdbc.queryForObject("select count(*) from wallets where user_id = ?", Integer.class, u)).isEqualTo(1);
	}

}
