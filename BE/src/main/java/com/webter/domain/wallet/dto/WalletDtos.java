package com.webter.domain.wallet.dto;

import com.webter.domain.wallet.service.ChargeService;
import com.webter.domain.wallet.service.WalletService;
import com.webter.domain.wallet.service.WalletSettingsService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class WalletDtos {

	private WalletDtos() {
	}

	public record Overview(WalletService.Summary wallet, boolean chargeEnabled, List<WalletSettingsService.Product> products,
			Prices prices) {
	}

	/** 상품 가격과 판매 여부(웹전). 판매 중지는 신규·연장 구매만 막는다. */
	public record Prices(int reportTicket, int dayPass, int monthPass, int hype, boolean reportTicketOnSale, boolean dayPassOnSale,
			boolean monthPassOnSale, boolean hypeOnSale) {
	}

	public record CreateOrder(@NotNull Integer productId) {
	}

	public record CheckoutOrder(ChargeService.Order order, String customerKey) {
	}

	public record Confirm(@NotBlank @Size(max = 200) String paymentKey, @NotBlank @Size(max = 64) String orderId, @NotNull Long amount) {
	}

	public record TestMode(@NotNull Boolean enabled) {
	}

	public record Move(@NotBlank String userId, @NotNull String wallet, @NotNull Integer amount, @NotBlank @Size(max = 200) String reason,
			@NotBlank @Size(max = 64) String requestKey) {
	}

	public record Reason(@NotBlank @Size(max = 200) String reason) {
	}

	public record SettingsUpdate(@NotNull Integer signupReward, @NotNull Integer firstServiceReward, @NotNull Integer reportTicketPrice,
			@NotNull Integer dayPassPrice, @NotNull Integer monthPassPrice, @NotNull Integer hypePrice, @NotNull Boolean reportTicketOnSale,
			@NotNull Boolean dayPassOnSale, @NotNull Boolean monthPassOnSale, @NotNull Boolean hypeOnSale,
			@NotBlank @Size(max = 200) String reason) {
	}

	public record ProductUpdate(@NotNull Integer amountKrw, @NotNull Integer webjeon, @NotNull Boolean onSale,
			@NotBlank @Size(max = 200) String reason) {
	}

	public record Approve(@NotNull Boolean approved, @NotBlank @Size(max = 200) String reason) {
	}

	public record Purchase(@NotBlank @Size(max = 64) String product, @NotBlank @Size(max = 64) String requestKey) {
	}

	public record HypePurchase(@NotNull Long serviceId, @NotBlank @Size(max = 64) String requestKey) {
	}

	public record HypeEvent(@NotBlank String type) {
	}

}
