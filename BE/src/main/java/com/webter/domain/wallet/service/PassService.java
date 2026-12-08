package com.webter.domain.wallet.service;

import com.webter.domain.admin.service.AdminAudit;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.WalletLedger.Kind;
import com.webter.global.exception.BusinessException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 분석 이용권 구매(리포트 1회권·24시간권·30일권). 승인된 테스트 계정이 테스트 지갑 웹전으로만 구매하며 일반 회원의 기존 분석·리포트는 계속 무료다.
 * 구매는 같은 requestKey의 재시도에 한 번만 차감하고, 활성 기간권을 다시 사면 기존 만료 시각에서 기간을 더한다(동시 구매도 합산).
 * 구매 후 단순 변심 취소는 없고, 시스템 오류는 운영진이 확인해 복원한다.
 */
@Service
@RequiredArgsConstructor
public class PassService {

	public static final int DAILY_REPORT_LIMIT = 10;

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	public record Overview(Instant dayEndsAt, Instant monthEndsAt, int unusedReportTickets, int reportsToday, int dailyLimit) {
	}

	public record Bought(String product, int price, long balanceAfter, boolean duplicate, Overview overview) {
	}

	private final JdbcClient jdbc;

	private final WalletLedger ledger;

	private final WalletSettingsService settings;

	private final TestAccounts testAccounts;

	private final AdminAudit audit;

	public Overview overview(UUID userId) {
		Instant day = end(userId, "DAY");
		Instant month = end(userId, "MONTH");
		int tickets = jdbc.sql("SELECT count(*) FROM report_tickets WHERE user_id = :u AND status = 'UNUSED'")
			.param("u", userId)
			.query(Integer.class)
			.single();
		return new Overview(day, month, tickets, reportsToday(userId), DAILY_REPORT_LIMIT);
	}

	Instant end(UUID userId, String kind) {
		return jdbc.sql("SELECT ends_at FROM analysis_passes WHERE user_id = :u AND kind = :k AND ends_at > now()")
			.param("u", userId)
			.param("k", kind)
			.query((rs, i) -> rs.getTimestamp(1).toInstant())
			.optional()
			.orElse(null);
	}

	boolean hasActivePass(UUID userId) {
		return end(userId, "DAY") != null || end(userId, "MONTH") != null;
	}

	int reportsToday(UUID userId) {
		LocalDate today = LocalDate.now(KST);
		return jdbc.sql("""
				SELECT count(*) FROM report_generations WHERE user_id = :u AND source = 'PASS'
				  AND created_at >= :from AND created_at < :to""")
			.param("u", userId)
			.param("from", java.sql.Timestamp.from(today.atStartOfDay(KST).toInstant()))
			.param("to", java.sql.Timestamp.from(today.plusDays(1).atStartOfDay(KST).toInstant()))
			.query(Integer.class)
			.single();
	}

	@Transactional
	public Bought purchase(UUID userId, String product, String requestKey) {
		testAccounts.require(userId);
		String code = product == null ? "" : product.toUpperCase();
		var s = settings.get();
		int price;
		boolean onSale;
		switch (code) {
			case "REPORT" -> {
				price = s.reportTicketPrice();
				onSale = s.reportTicketOnSale();
			}
			case "DAY" -> {
				price = s.dayPassPrice();
				onSale = s.dayPassOnSale();
			}
			case "MONTH" -> {
				price = s.monthPassPrice();
				onSale = s.monthPassOnSale();
			}
			default -> throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
		if (requestKey == null || requestKey.isBlank() || requestKey.length() > 64) {
			throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
		long wallet = ledger.walletId(userId, Kind.TEST);
		// 같은 요청의 재시도는 판매 중지 이후에도 처음 결과를 돌려준다(차감·지급은 한 번)
		var prior = jdbc.sql("SELECT price FROM webjeon_purchases WHERE user_id = :u AND request_key = :k AND product_code = :c")
			.param("u", userId)
			.param("k", requestKey)
			.param("c", code)
			.query(Integer.class)
			.optional();
		if (prior.isPresent()) {
			return new Bought(code, prior.get(), ledger.balance(userId, Kind.TEST), true, overview(userId));
		}
		if (!onSale) {
			throw new BusinessException(WalletErrorCode.NOT_ON_SALE);
		}
		var spent = ledger.spend(wallet, "TICKET_PURCHASE", price, idem(userId, requestKey), "PURCHASE", code, null);
		if (spent.duplicate()) {
			return new Bought(code, price, spent.balanceAfter(), true, overview(userId));
		}
		long purchase = jdbc.sql("""
				INSERT INTO webjeon_purchases (user_id, product_code, price, request_key, tx_id) VALUES (:u, :c, :p, :k, :t)
				RETURNING purchase_id""")
			.param("u", userId)
			.param("c", code)
			.param("p", price)
			.param("k", requestKey)
			.param("t", spent.txId())
			.query(Long.class)
			.single();
		if (code.equals("REPORT")) {
			jdbc.sql("INSERT INTO report_tickets (user_id, purchase_id) VALUES (:u, :p)").param("u", userId).param("p", purchase).update();
		}
		else {
			jdbc.sql("""
					INSERT INTO analysis_passes (user_id, kind, ends_at) VALUES (:u, :k, now() + :d::interval)
					ON CONFLICT (user_id, kind) DO UPDATE SET ends_at = GREATEST(analysis_passes.ends_at, now()) + :d::interval, updated_at = now()""")
				.param("u", userId)
				.param("k", code)
				.param("d", code.equals("DAY") ? "24 hours" : "30 days")
				.update();
		}
		return new Bought(code, price, spent.balanceAfter(), false, overview(userId));
	}

	static String idem(UUID userId, String requestKey) {
		return "purchase:" + userId + ":" + requestKey;
	}

	/**
	 * 시스템 오류로 운영진이 확인한 구매 복원. 웹전을 되돌리고 미사용 리포트 1회권은 무효로, 기간권은 구매한 기간만큼 줄인다.
	 * 이미 사용한 리포트 1회권은 복원하지 않는다.
	 */
	@Transactional
	public void adminRestore(UUID admin, long purchaseId, String reason) {
		WalletSettingsService.requireReason(reason);
		record P(UUID user, String code, String status) {
		}
		P p = jdbc.sql("SELECT user_id, product_code, status FROM webjeon_purchases WHERE purchase_id = :p AND product_code <> 'HYPE' FOR UPDATE")
			.param("p", purchaseId)
			.query((rs, i) -> new P(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
			.optional()
			.orElseThrow(() -> new BusinessException(WalletErrorCode.NOT_FOUND));
		if (p.status().equals("RESTORED")) {
			return;
		}
		if (p.code().equals("REPORT")) {
			int updated = jdbc.sql("UPDATE report_tickets SET status = 'RESTORED' WHERE purchase_id = :p AND status = 'UNUSED'")
				.param("p", purchaseId)
				.update();
			if (updated == 0) {
				throw new BusinessException(WalletErrorCode.INVALID_INPUT, "이미 사용한 리포트 1회권은 복원할 수 없습니다.");
			}
		}
		else {
			jdbc.sql("""
					UPDATE analysis_passes SET ends_at = GREATEST(ends_at - :d::interval, now()), updated_at = now()
					WHERE user_id = :u AND kind = :k""")
				.param("u", p.user())
				.param("k", p.code())
				.param("d", p.code().equals("DAY") ? "24 hours" : "30 days")
				.update();
		}
		long wallet = ledger.walletId(p.user(), Kind.TEST);
		var r = ledger.restore(wallet, idem(p.user(), jdbc.sql("SELECT request_key FROM webjeon_purchases WHERE purchase_id = :p").param("p", purchaseId)
			.query(String.class).single()), "purchase-restore:" + purchaseId, "PURCHASE_RESTORE", admin);
		jdbc.sql("UPDATE webjeon_purchases SET status = 'RESTORED', restored_at = now() WHERE purchase_id = :p").param("p", purchaseId).update();
		audit.record(admin, "WALLET", p.user().toString(), "PURCHASE_RESTORE", reason.strip(), AdminAudit.state("purchaseId", purchaseId, "product", p.code()),
				AdminAudit.state("balance", r.balanceAfter()));
	}

}
