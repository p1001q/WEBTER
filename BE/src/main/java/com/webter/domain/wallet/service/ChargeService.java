package com.webter.domain.wallet.service;

import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.TossPaymentsClient.Payment;
import com.webter.domain.wallet.service.WalletLedger.Kind;
import com.webter.global.exception.BusinessException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 승인된 테스트 계정의 토스페이먼츠 테스트 결제 충전. 흐름: 주문 생성 → (브라우저에서 토스 결제창) → 서버 승인 → 지급.
 * 지급은 서버가 토스 승인 응답의 주문번호·금액·상태·결제 키를 주문과 대조한 뒤에만 하며, 주문당 한 번이다(주문 행 잠금 + 원장 idem_key).
 * 외부 호출은 DB 잠금 밖에서 하고 앞뒤를 짧은 트랜잭션으로 나눈다. 네트워크 장애는 주문을 CONFIRMING(또는 CANCELING)으로 두어
 * 같은 요청을 다시 보내면 이어서 처리한다. 이미 처리된 결제는 토스 조회로 맞춘다.
 * 충전 지급분은 주문별 지급 단위로 추적하며, 지급분을 전혀 쓰지 않은 주문만 전체 취소한다(부분 취소 없음).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChargeService {

	public record Order(String orderId, int amountKrw, int webjeon, String status, Instant createdAt, Instant paidAt, boolean cancelable,
			String orderName) {
	}

	private static final SecureRandom RANDOM = new SecureRandom();

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final WalletLedger ledger;

	private final WalletSettingsService settings;

	private final TestAccounts testAccounts;

	private final TossPaymentsClient toss;

	public boolean enabled() {
		return toss.enabled();
	}

	public Order createOrder(UUID userId, int productId) {
		if (!toss.enabled()) {
			throw new BusinessException(WalletErrorCode.CHARGE_DISABLED);
		}
		var product = settings.product(productId);
		if (!product.onSale()) {
			throw new BusinessException(WalletErrorCode.NOT_ON_SALE);
		}
		String orderId = newOrderId();
		tx.executeWithoutResult(s -> {
			testAccounts.enroll(userId);
			long wallet = ledger.walletId(userId, Kind.TEST);
			jdbc.sql("""
					INSERT INTO wallet_charge_orders (order_id, user_id, wallet_id, product_id, amount_krw, webjeon)
					VALUES (:o, :u, :w, :p, :a, :j)""")
				.param("o", orderId)
				.param("u", userId)
				.param("w", wallet)
				.param("p", productId)
				.param("a", product.amountKrw())
				.param("j", product.webjeon())
				.update();
		});
		return get(userId, orderId);
	}

	public Order get(UUID userId, String orderId) {
		return jdbc.sql("""
				SELECT o.order_id, o.amount_krw, o.webjeon, o.status, o.created_at, o.paid_at,
				  (o.status = 'PAID' AND COALESCE((SELECT l.remaining = l.granted FROM wallet_lots l WHERE l.order_id = o.order_id), FALSE)) AS cancelable
				FROM wallet_charge_orders o WHERE o.order_id = :o AND o.user_id = :u""")
			.param("o", orderId)
			.param("u", userId)
			.query((rs, i) -> new Order(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getString(4), rs.getTimestamp(5).toInstant(),
					rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(), rs.getBoolean(7),
					"웹전 " + rs.getInt(3) + "개 테스트 충전"))
			.optional()
			.orElseThrow(() -> new BusinessException(WalletErrorCode.NOT_FOUND));
	}

	public List<Order> list(UUID userId) {
		return jdbc.sql("SELECT order_id FROM wallet_charge_orders WHERE user_id = :u ORDER BY created_at DESC LIMIT 30")
			.param("u", userId)
			.query(String.class)
			.list()
			.stream()
			.map(id -> get(userId, id))
			.toList();
	}

	private record Row(UUID userId, long walletId, int amountKrw, int webjeon, String status, String paymentKey) {
	}

	private Row lockOrder(UUID userId, String orderId) {
		return jdbc.sql("""
				SELECT user_id, wallet_id, amount_krw, webjeon, status, payment_key FROM wallet_charge_orders
				WHERE order_id = :o AND user_id = :u FOR UPDATE""")
			.param("o", orderId)
			.param("u", userId)
			.query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getLong(2), rs.getInt(3), rs.getInt(4), rs.getString(5), rs.getString(6)))
			.optional()
			.orElseThrow(() -> new BusinessException(WalletErrorCode.NOT_FOUND));
	}

	private void mark(String orderId, String status, String paymentKey, String failure) {
		jdbc.sql("""
				UPDATE wallet_charge_orders SET status = :s, payment_key = COALESCE(:k, payment_key), failure_code = :f, updated_at = now(),
				  paid_at = CASE WHEN :s = 'PAID' THEN now() ELSE paid_at END,
				  canceled_at = CASE WHEN :s = 'CANCELED' THEN now() ELSE canceled_at END
				WHERE order_id = :o""")
			.param("s", status)
			.param("k", paymentKey)
			.param("f", failure)
			.param("o", orderId)
			.update();
	}

	/** 결제 승인. 같은 주문을 여러 번 요청해도(중복 콜백·재시도) 지급은 한 번이다. */
	public Order confirm(UUID userId, String paymentKey, String orderId, long amount) {
		if (!toss.enabled()) {
			throw new BusinessException(WalletErrorCode.CHARGE_DISABLED);
		}
		// 1단계: 주문 검증과 승인 시작 표시
		Boolean alreadyPaid;
		try {
			alreadyPaid = tx.execute(s -> {
			Row o = lockOrder(userId, orderId);
			switch (o.status()) {
				case "PAID" -> {
					if (o.paymentKey() != null && !o.paymentKey().equals(paymentKey)) {
						throw new BusinessException(WalletErrorCode.ORDER_KEY_MISMATCH);
					}
					return true;
				}
				case "PENDING", "CONFIRMING" -> {
				}
				default -> throw new BusinessException(WalletErrorCode.ORDER_CLOSED);
			}
			if (o.paymentKey() != null && !o.paymentKey().equals(paymentKey)) {
				throw new BusinessException(WalletErrorCode.ORDER_KEY_MISMATCH);
			}
			if (o.amountKrw() != amount) {
				mark(orderId, "FAILED", null, "AMOUNT_MISMATCH");
				return null;
			}
			mark(orderId, "CONFIRMING", paymentKey, null);
			return false;
		});
		}
		catch (org.springframework.dao.DuplicateKeyException e) {
			// 다른 주문에 이미 쓰인 결제 키(결제 키는 결제마다 하나)
			throw new BusinessException(WalletErrorCode.ORDER_KEY_MISMATCH);
		}
		if (alreadyPaid == null) {
			throw new BusinessException(WalletErrorCode.AMOUNT_MISMATCH);
		}
		if (alreadyPaid) {
			return get(userId, orderId);
		}
		// 2단계: 토스 승인(DB 잠금 밖). 주문번호를 멱등 키로 써 같은 요청의 재시도가 한 번만 처리되게 한다
		Payment payment;
		try {
			payment = toss.confirm(paymentKey, orderId, amount, "confirm-" + orderId);
		}
		catch (TossPaymentsClient.Rejected e) {
			if ("ALREADY_PROCESSED_PAYMENT".equals(e.code())) {
				payment = lookup(orderId);
			}
			else {
				fail(orderId, e.code());
				throw new BusinessException(WalletErrorCode.PAYMENT_FAILED, e.getMessage());
			}
		}
		catch (TossPaymentsClient.Unavailable e) {
			throw new BusinessException(WalletErrorCode.PAYMENT_PENDING);
		}
		// 3단계: 응답을 주문과 대조하고 한 번만 지급
		return finish(userId, orderId, paymentKey, payment);
	}

	private Payment lookup(String orderId) {
		try {
			return toss.findByOrderId(orderId);
		}
		catch (TossPaymentsClient.Unavailable e) {
			throw new BusinessException(WalletErrorCode.PAYMENT_PENDING);
		}
		catch (TossPaymentsClient.Rejected e) {
			throw new BusinessException(WalletErrorCode.PAYMENT_FAILED);
		}
	}

	private void fail(String orderId, String code) {
		tx.executeWithoutResult(s -> jdbc.sql("""
				UPDATE wallet_charge_orders SET status = 'FAILED', failure_code = :c, updated_at = now()
				WHERE order_id = :o AND status IN ('PENDING', 'CONFIRMING')""").param("c", code).param("o", orderId).update());
	}

	private Order finish(UUID userId, String orderId, String paymentKey, Payment p) {
		boolean mismatch = Boolean.TRUE.equals(tx.execute(s -> {
			Row o = lockOrder(userId, orderId);
			if (o.status().equals("PAID")) {
				return false;
			}
			if (!o.status().equals("CONFIRMING")) {
				throw new BusinessException(WalletErrorCode.ORDER_CLOSED);
			}
			boolean ok = "DONE".equals(p.status()) && orderId.equals(p.orderId()) && paymentKey.equals(p.paymentKey())
					&& p.totalAmount() == o.amountKrw();
			if (!ok) {
				mark(orderId, "FAILED", null, "VERIFY_MISMATCH");
				return true;
			}
			ledger.charge(o.walletId(), orderId, o.webjeon(), "order:" + orderId + ":charge");
			mark(orderId, "PAID", paymentKey, null);
			return false;
		}));
		if (mismatch) {
			// 승인 응답이 주문과 다르면 지급하지 않고, 승인된 결제가 있다면 취소를 시도한다(실패해도 지급은 없다)
			try {
				toss.cancel(paymentKey, "주문 검증 불일치", "cancel-verify-" + orderId);
			}
			catch (RuntimeException e) {
				log.warn("검증 불일치 결제의 자동 취소에 실패했습니다: {}", e.getClass().getSimpleName());
			}
			throw new BusinessException(WalletErrorCode.PAYMENT_FAILED);
		}
		return get(userId, orderId);
	}

	/** 충전 주문 전체 취소. 해당 주문으로 지급된 웹전을 전혀 쓰지 않았을 때만 가능하다. */
	public Order cancel(UUID userId, String orderId) {
		if (!toss.enabled()) {
			throw new BusinessException(WalletErrorCode.CHARGE_DISABLED);
		}
		String[] paymentKey = new String[1];
		Boolean done = tx.execute(s -> {
			Row o = lockOrder(userId, orderId);
			if (o.status().equals("CANCELED")) {
				return true;
			}
			if (o.status().equals("PAID")) {
				// 지급분을 쓰지 않았는지 확인하고 지갑에서 먼저 빼 둔다(취소 중에 쓰이지 않게)
				ledger.cancelOrderLot(o.walletId(), orderId, "order:" + orderId + ":cancel:" + reverts(orderId));
				mark(orderId, "CANCELING", null, null);
			}
			else if (!o.status().equals("CANCELING")) {
				throw new BusinessException(WalletErrorCode.ORDER_CLOSED);
			}
			paymentKey[0] = o.paymentKey();
			return false;
		});
		if (Boolean.TRUE.equals(done)) {
			return get(userId, orderId);
		}
		try {
			toss.cancel(paymentKey[0], "고객 요청 취소", "cancel-" + orderId);
		}
		catch (TossPaymentsClient.Rejected e) {
			if (!"ALREADY_CANCELED_PAYMENT".equals(e.code())) {
				// 토스가 취소를 거절했다: 지갑에서 뺀 지급분을 되돌리고 주문을 결제 완료로 되돌린다
				tx.executeWithoutResult(s -> {
					Row o = lockOrder(userId, orderId);
					if (o.status().equals("CANCELING")) {
						ledger.revertOrderCancel(o.walletId(), orderId, "order:" + orderId + ":cancel-revert:" + reverts(orderId));
						mark(orderId, "PAID", null, null);
					}
				});
				throw new BusinessException(WalletErrorCode.PAYMENT_FAILED, e.getMessage());
			}
		}
		catch (TossPaymentsClient.Unavailable e) {
			throw new BusinessException(WalletErrorCode.PAYMENT_PENDING);
		}
		tx.executeWithoutResult(s -> {
			Row o = lockOrder(userId, orderId);
			if (o.status().equals("CANCELING")) {
				mark(orderId, "CANCELED", null, null);
			}
		});
		return get(userId, orderId);
	}

	/** 토스가 취소를 거절해 되돌린 횟수. 취소 시도마다 원장 멱등 키가 달라지게 한다(되돌린 뒤 다시 취소할 수 있다). */
	private int reverts(String orderId) {
		return jdbc.sql("SELECT count(*) FROM wallet_transactions WHERE ref_type = 'ORDER' AND ref_id = :o AND reason_code = 'ORDER_CANCEL_REVERT'")
			.param("o", orderId)
			.query(Integer.class)
			.single();
	}

	private static String newOrderId() {
		byte[] b = new byte[15];
		RANDOM.nextBytes(b);
		return "WTR-" + Base64.getUrlEncoder().withoutPadding().encodeToString(b);
	}

}
