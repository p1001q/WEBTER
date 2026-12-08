package com.webter.domain.wallet.service;

import com.webter.domain.admin.service.AdminAudit;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.global.exception.BusinessException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 운영진이 관리하는 보상량·상품 가격·판매 여부와 충전 상품. 값 변경은 이후 거래에만 적용된다. */
@Service
@RequiredArgsConstructor
public class WalletSettingsService {

	public record Settings(int signupReward, int firstServiceReward, int reportTicketPrice, int dayPassPrice, int monthPassPrice,
			int hypePrice, boolean reportTicketOnSale, boolean dayPassOnSale, boolean monthPassOnSale, boolean hypeOnSale) {
	}

	public record Product(int id, int amountKrw, int webjeon, boolean onSale, int sortOrder) {
	}

	private final JdbcClient jdbc;

	private final AdminAudit audit;

	public Settings get() {
		return jdbc.sql("""
				SELECT signup_reward, first_service_reward, report_ticket_price, day_pass_price, month_pass_price, hype_price,
				       report_ticket_on_sale, day_pass_on_sale, month_pass_on_sale, hype_on_sale
				FROM wallet_settings WHERE settings_id = 1""")
			.query((rs, i) -> new Settings(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getInt(6),
					rs.getBoolean(7), rs.getBoolean(8), rs.getBoolean(9), rs.getBoolean(10)))
			.single();
	}

	@Transactional
	public Settings update(UUID admin, Settings next, String reason) {
		requireReason(reason);
		validate(next);
		Settings before = get();
		jdbc.sql("""
				UPDATE wallet_settings SET signup_reward = :a, first_service_reward = :b, report_ticket_price = :c, day_pass_price = :d,
				  month_pass_price = :e, hype_price = :f, report_ticket_on_sale = :g, day_pass_on_sale = :h, month_pass_on_sale = :i,
				  hype_on_sale = :j, updated_at = now(), updated_by = :u WHERE settings_id = 1""")
			.param("a", next.signupReward())
			.param("b", next.firstServiceReward())
			.param("c", next.reportTicketPrice())
			.param("d", next.dayPassPrice())
			.param("e", next.monthPassPrice())
			.param("f", next.hypePrice())
			.param("g", next.reportTicketOnSale())
			.param("h", next.dayPassOnSale())
			.param("i", next.monthPassOnSale())
			.param("j", next.hypeOnSale())
			.param("u", admin)
			.update();
		audit.record(admin, "WALLET_SETTINGS", "1", "WALLET_SETTINGS_UPDATE", reason.strip(), describe(before), describe(next));
		return next;
	}

	public List<Product> products() {
		return jdbc.sql("SELECT product_id, amount_krw, webjeon, on_sale, sort_order FROM wallet_charge_products ORDER BY sort_order, product_id")
			.query((rs, i) -> new Product(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getBoolean(4), rs.getInt(5)))
			.list();
	}

	public Product product(int id) {
		return products().stream().filter(p -> p.id() == id).findFirst().orElseThrow(() -> new BusinessException(WalletErrorCode.NOT_FOUND));
	}

	@Transactional
	public Product updateProduct(UUID admin, int id, int amountKrw, int webjeon, boolean onSale, String reason) {
		requireReason(reason);
		if (amountKrw < 100 || amountKrw > 1_000_000 || webjeon < 1 || webjeon > 1_000_000) {
			throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
		Product before = product(id);
		jdbc.sql("UPDATE wallet_charge_products SET amount_krw = :a, webjeon = :w, on_sale = :s WHERE product_id = :id")
			.param("a", amountKrw)
			.param("w", webjeon)
			.param("s", onSale)
			.param("id", id)
			.update();
		audit.record(admin, "WALLET_PRODUCT", String.valueOf(id), "WALLET_PRODUCT_UPDATE", reason.strip(),
				AdminAudit.state("amountKrw", before.amountKrw(), "webjeon", before.webjeon(), "onSale", before.onSale()),
				AdminAudit.state("amountKrw", amountKrw, "webjeon", webjeon, "onSale", onSale));
		return product(id);
	}

	private static void validate(Settings s) {
		int[] values = {s.signupReward(), s.firstServiceReward()};
		for (int v : values) {
			if (v < 0 || v > 100_000) {
				throw new BusinessException(WalletErrorCode.INVALID_INPUT);
			}
		}
		for (int v : new int[] {s.reportTicketPrice(), s.dayPassPrice(), s.monthPassPrice(), s.hypePrice()}) {
			if (v < 1 || v > 100_000) {
				throw new BusinessException(WalletErrorCode.INVALID_INPUT);
			}
		}
	}

	static void requireReason(String reason) {
		if (reason == null || reason.isBlank() || reason.strip().length() > 200) {
			throw new BusinessException(WalletErrorCode.INVALID_INPUT, "사유를 200자 이내로 입력해 주세요.");
		}
	}

	private static java.util.Map<String, Object> describe(Settings s) {
		return AdminAudit.state("signupReward", s.signupReward(), "firstServiceReward", s.firstServiceReward(), "reportTicketPrice",
				s.reportTicketPrice(), "dayPassPrice", s.dayPassPrice(), "monthPassPrice", s.monthPassPrice(), "hypePrice", s.hypePrice(),
				"reportTicketOnSale", s.reportTicketOnSale(), "dayPassOnSale", s.dayPassOnSale(), "monthPassOnSale", s.monthPassOnSale(),
				"hypeOnSale", s.hypeOnSale());
	}

}
