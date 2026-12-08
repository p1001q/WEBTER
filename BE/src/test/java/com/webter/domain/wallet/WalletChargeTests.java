package com.webter.domain.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.ChargeService;
import com.webter.domain.wallet.service.WalletLedger;
import com.webter.domain.wallet.service.WalletLedger.Kind;
import com.webter.global.exception.BusinessException;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 토스 테스트 결제 충전: 서버 검증, 주문당 1회 지급, 실패·중복·재시도·장애·취소에 대한 멱등성과 원장 정합성.
class WalletChargeTests extends WalletTestBase {

	@Autowired
	ChargeService charges;

	@Autowired
	WalletLedger ledger;

	static String pk(ChargeService.Order o) {
		return "pk-" + o.orderId();
	}

	UUID testUser() {
		UUID u = newUser();
		approveTest(u);
		return u;
	}

	static void expect(Runnable r, WalletErrorCode code) {
		assertThatThrownBy(r::run).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
	}

	@Test
	void confirmedOrderPaysOnceIntoTestWalletOnly() {
		UUID u = testUser();
		var o = charges.createOrder(u, 1);
		assertThat(o.amountKrw()).isEqualTo(1000);
		assertThat(o.webjeon()).isEqualTo(100);
		var paid = charges.confirm(u, "pk-" + o.orderId(), o.orderId(), 1000);
		assertThat(paid.status()).isEqualTo("PAID");
		assertThat(balance(u, "TEST")).isEqualTo(100);
		assertThat(balance(u, "OPERATING")).isZero();
		assertThat(jdbc.queryForObject("select count(*) from wallet_transactions where kind = 'CHARGE' and ref_id = ?", Integer.class, o.orderId()))
			.isEqualTo(1);
		assertConsistent(u, "TEST");
	}

	@Test
	void productsMapToPolicyAmounts() {
		UUID u = testUser();
		int[][] expected = {{1, 1000, 100}, {2, 5000, 500}, {3, 10000, 1000}};
		for (int[] e : expected) {
			var o = charges.createOrder(u, e[0]);
			assertThat(o.amountKrw()).isEqualTo(e[1]);
			assertThat(o.webjeon()).isEqualTo(e[2]);
		}
	}

	@Test
	void duplicateAndConcurrentConfirmationsPayExactlyOnce() throws Exception {
		UUID u = testUser();
		var o = charges.createOrder(u, 2);
		String key = "pk-" + o.orderId();
		int threads = 10;
		var pool = Executors.newFixedThreadPool(threads);
		var start = new CountDownLatch(1);
		var futures = new ArrayList<Future<String>>();
		for (int i = 0; i < threads; i++) {
			futures.add(pool.submit(() -> {
				start.await();
				return charges.confirm(u, key, o.orderId(), 5000).status();
			}));
		}
		start.countDown();
		for (var f : futures) {
			assertThat(f.get()).isEqualTo("PAID");
		}
		pool.shutdown();
		assertThat(charges.confirm(u, key, o.orderId(), 5000).status()).isEqualTo("PAID");
		assertThat(balance(u, "TEST")).isEqualTo(500);
		assertThat(jdbc.queryForObject("select count(*) from wallet_transactions where kind = 'CHARGE' and ref_id = ?", Integer.class, o.orderId()))
			.isEqualTo(1);
		assertConsistent(u, "TEST");
	}

	@Test
	void amountMismatchIsRejectedBeforeCallingToss() {
		UUID u = testUser();
		var o = charges.createOrder(u, 1);
		expect(() -> charges.confirm(u, pk(o), o.orderId(), 10), WalletErrorCode.AMOUNT_MISMATCH);
		assertThat(toss.confirmCalls.get()).isZero();
		assertThat(balance(u, "TEST")).isZero();
		assertThat(charges.get(u, o.orderId()).status()).isEqualTo("FAILED");
		expect(() -> charges.confirm(u, pk(o), o.orderId(), 1000), WalletErrorCode.ORDER_CLOSED);
	}

	@Test
	void rejectedPaymentNeverGrants() {
		UUID u = testUser();
		var o = charges.createOrder(u, 1);
		toss.rejectCode = "REJECT_CARD_COMPANY";
		expect(() -> charges.confirm(u, pk(o), o.orderId(), 1000), WalletErrorCode.PAYMENT_FAILED);
		assertThat(charges.get(u, o.orderId()).status()).isEqualTo("FAILED");
		assertThat(balance(u, "TEST")).isZero();
	}

	@Test
	void tossResponseThatDoesNotMatchTheOrderGrantsNothing() {
		UUID u = testUser();
		var o = charges.createOrder(u, 1);
		toss.reportedAmount = 1L;
		expect(() -> charges.confirm(u, pk(o), o.orderId(), 1000), WalletErrorCode.PAYMENT_FAILED);
		assertThat(balance(u, "TEST")).isZero();
		assertThat(toss.cancelCalls.get()).isEqualTo(1);
	}

	@Test
	void networkFailureKeepsOrderOpenAndRetryPaysOnce() {
		UUID u = testUser();
		var o = charges.createOrder(u, 1);
		toss.unavailableNext.set(1);
		expect(() -> charges.confirm(u, pk(o), o.orderId(), 1000), WalletErrorCode.PAYMENT_PENDING);
		assertThat(charges.get(u, o.orderId()).status()).isEqualTo("CONFIRMING");
		assertThat(balance(u, "TEST")).isZero();
		assertThat(charges.confirm(u, pk(o), o.orderId(), 1000).status()).isEqualTo("PAID");
		assertThat(balance(u, "TEST")).isEqualTo(100);
		assertConsistent(u, "TEST");
	}

	@Test
	void alreadyProcessedAtTossIsReconciledByLookup() {
		UUID u = testUser();
		var o = charges.createOrder(u, 1);
		// 다른 결제 키로 이미 처리된 주문이라는 응답이면 조회 결과의 결제 키가 주문과 달라 지급하지 않는다
		toss.payments.put(o.orderId(), new com.webter.domain.wallet.service.TossPaymentsClient.Payment("other-key", o.orderId(), "DONE", 1000));
		expect(() -> charges.confirm(u, "pk-mine-" + o.orderId(), o.orderId(), 1000), WalletErrorCode.PAYMENT_FAILED);
		assertThat(balance(u, "TEST")).isZero();
	}

	@Test
	void paymentKeyCannotBeSwappedAfterPaid() {
		UUID u = testUser();
		var o = charges.createOrder(u, 1);
		charges.confirm(u, "pk-1-" + o.orderId(), o.orderId(), 1000);
		expect(() -> charges.confirm(u, "pk-2-" + o.orderId(), o.orderId(), 1000), WalletErrorCode.ORDER_KEY_MISMATCH);
		assertThat(balance(u, "TEST")).isEqualTo(100);
	}

	@Test
	void otherMembersOrderIsNotFoundAndNonTestAccountCannotOrder() {
		UUID u = testUser();
		UUID other = testUser();
		var o = charges.createOrder(u, 1);
		expect(() -> charges.confirm(other, pk(o), o.orderId(), 1000), WalletErrorCode.NOT_FOUND);
		expect(() -> charges.cancel(other, o.orderId()), WalletErrorCode.NOT_FOUND);
		// 테스트 계정이 아닌 회원도 충전을 시작하면 테스트 지갑 계정으로 등록되고 주문이 만들어진다
		UUID fresh = newUser();
		assertThat(jdbc.queryForObject("select count(*) from wallet_test_accounts where user_id = ?", Integer.class, fresh)).isZero();
		charges.createOrder(fresh, 1);
		assertThat(jdbc.queryForObject("select count(*) from wallet_test_accounts where user_id = ?", Integer.class, fresh)).isEqualTo(1);
		assertThat(charges.get(u, o.orderId()).status()).isEqualTo("PENDING");
	}

	@Test
	void invalidProductDoesNotEnrollTestAccount() {
		UUID fresh = newUser();
		expect(() -> charges.createOrder(fresh, Integer.MAX_VALUE), WalletErrorCode.NOT_FOUND);
		assertThat(jdbc.queryForObject("select count(*) from wallet_test_accounts where user_id = ?", Integer.class, fresh)).isZero();
	}

	@Test
	void unusedOrderCanBeCanceledOnceInFull() {
		UUID u = testUser();
		var o = charges.createOrder(u, 1);
		charges.confirm(u, pk(o), o.orderId(), 1000);
		assertThat(charges.get(u, o.orderId()).cancelable()).isTrue();
		assertThat(charges.cancel(u, o.orderId()).status()).isEqualTo("CANCELED");
		assertThat(charges.cancel(u, o.orderId()).status()).isEqualTo("CANCELED");
		assertThat(balance(u, "TEST")).isZero();
		assertConsistent(u, "TEST");
		assertThat(jdbc.queryForObject("select count(*) from wallet_transactions where kind = 'CANCEL' and ref_id = ?", Integer.class, o.orderId()))
			.isEqualTo(1);
	}

	@Test
	void usedOrderCannotBeCanceledAndNothingChanges() {
		UUID u = testUser();
		var o = charges.createOrder(u, 1);
		charges.confirm(u, pk(o), o.orderId(), 1000);
		long w = walletId(u, "TEST");
		ledger.spend(w, "TICKET_PURCHASE", 1, "use:" + u, "T", null, null);
		assertThat(charges.get(u, o.orderId()).cancelable()).isFalse();
		expect(() -> charges.cancel(u, o.orderId()), WalletErrorCode.NOT_CANCELABLE);
		assertThat(toss.cancelCalls.get()).isZero();
		assertThat(balance(u, "TEST")).isEqualTo(99);
		assertThat(charges.get(u, o.orderId()).status()).isEqualTo("PAID");
		assertConsistent(u, "TEST");
	}

	@Test
	void freeWebjeonIsSpentBeforeChargedWebjeonSoOrderStaysCancelable() {
		UUID u = testUser();
		long w = ledger.walletId(u, Kind.TEST);
		ledger.grant(w, "ADMIN_GRANT", 30, "free:" + u, "T", null, null, null);
		var o = charges.createOrder(u, 1);
		charges.confirm(u, pk(o), o.orderId(), 1000);
		ledger.spend(w, "TICKET_PURCHASE", 20, "use:" + u, "T", null, null);
		assertThat(charges.get(u, o.orderId()).cancelable()).isTrue();
		charges.cancel(u, o.orderId());
		assertThat(balance(u, "TEST")).isEqualTo(10);
		assertConsistent(u, "TEST");
	}

	@Test
	void tossCancelRejectionRestoresPaidState() {
		UUID u = testUser();
		var o = charges.createOrder(u, 1);
		charges.confirm(u, pk(o), o.orderId(), 1000);
		toss.cancelRejectCode = "NOT_CANCELABLE_AMOUNT";
		expect(() -> charges.cancel(u, o.orderId()), WalletErrorCode.PAYMENT_FAILED);
		assertThat(charges.get(u, o.orderId()).status()).isEqualTo("PAID");
		assertThat(balance(u, "TEST")).isEqualTo(100);
		assertConsistent(u, "TEST");
		toss.cancelRejectCode = null;
		assertThat(charges.cancel(u, o.orderId()).status()).isEqualTo("CANCELED");
		assertThat(balance(u, "TEST")).isZero();
		assertConsistent(u, "TEST");
	}

	@Test
	void concurrentCancelsSucceedOnceAndEndConsistent() throws Exception {
		UUID u = testUser();
		var o = charges.createOrder(u, 2);
		charges.confirm(u, pk(o), o.orderId(), 5000);
		var pool = Executors.newFixedThreadPool(6);
		var start = new CountDownLatch(1);
		var futures = new ArrayList<Future<String>>();
		for (int i = 0; i < 6; i++) {
			futures.add(pool.submit(() -> {
				start.await();
				return charges.cancel(u, o.orderId()).status();
			}));
		}
		start.countDown();
		for (var f : futures) {
			assertThat(f.get()).isEqualTo("CANCELED");
		}
		pool.shutdown();
		assertThat(balance(u, "TEST")).isZero();
		assertConsistent(u, "TEST");
	}

	@Test
	void chargeNeverTouchesOperatingWallet() {
		UUID u = testUser();
		var o = charges.createOrder(u, 3);
		charges.confirm(u, pk(o), o.orderId(), 10000);
		assertThat(balance(u, "TEST")).isEqualTo(1000);
		assertThat(jdbc.queryForObject("select count(*) from wallets where user_id = ? and kind = 'OPERATING'", Integer.class, u)).isZero();
	}

}
