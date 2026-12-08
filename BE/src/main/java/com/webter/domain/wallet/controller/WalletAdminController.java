package com.webter.domain.wallet.controller;

import com.webter.domain.wallet.dto.WalletDtos.Approve;
import com.webter.domain.wallet.dto.WalletDtos.Move;
import com.webter.domain.wallet.dto.WalletDtos.ProductUpdate;
import com.webter.domain.wallet.dto.WalletDtos.SettingsUpdate;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.TestAccounts;
import com.webter.domain.wallet.service.WalletService;
import com.webter.domain.wallet.service.WalletSettingsService;
import com.webter.domain.admin.service.AdminGuard;
import com.webter.global.exception.BusinessException;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 운영진 웹전 관리: 보상량·상품 가격·판매 여부, 지급·회수(사유 필수·조치 이력), 테스트 계정 승인. */
@Tag(name = "운영진 웹전 관리", description = "운영진 웹전 관리 관련 API")
@RestController
@RequestMapping("/api/admin/wallet")
@RequiredArgsConstructor
public class WalletAdminController {

	private final WalletSettingsService settings;

	private final WalletService wallets;

	private final TestAccounts testAccounts;

	private final AdminGuard guard;

	private final JdbcClient jdbc;

	@GetMapping("/settings")
	@Operation(operationId = "AdminWallet_settings", summary = "웹전 보상·상품 설정 조회",
		description = "운영진 전용. 보상량, 이용권·하입 가격과 판매 여부, 충전 상품을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<java.util.Map<String, Object>> settings(Authentication auth) {
		guard.require(CurrentViewer.id(auth));
		return ApiResponse.ok(java.util.Map.of("settings", settings.get(), "products", settings.products()));
	}

	@PutMapping("/settings")
	@Operation(operationId = "AdminWallet_updateSettings", summary = "웹전 보상·가격·판매 여부 변경",
		description = "운영진 전용. 사유가 필요하며 조치 이력이 남는다. 이후 거래에만 적용된다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<WalletSettingsService.Settings> updateSettings(@Valid @RequestBody SettingsUpdate b, Authentication auth) {
		var admin = guard.require(CurrentViewer.id(auth));
		return ApiResponse.ok(settings.update(admin,
				new WalletSettingsService.Settings(b.signupReward(), b.firstServiceReward(), b.reportTicketPrice(), b.dayPassPrice(),
						b.monthPassPrice(), b.hypePrice(), b.reportTicketOnSale(), b.dayPassOnSale(), b.monthPassOnSale(), b.hypeOnSale()),
				b.reason()));
	}

	@PutMapping("/products/{id}")
	@Operation(operationId = "AdminWallet_updateProduct", summary = "테스트 충전 상품 변경",
		description = "운영진 전용. 충전 상품의 금액·지급 웹전·판매 여부를 바꾼다. 이미 만든 주문에는 적용되지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<WalletSettingsService.Product> updateProduct(@PathVariable int id, @Valid @RequestBody ProductUpdate b,
			Authentication auth) {
		var admin = guard.require(CurrentViewer.id(auth));
		return ApiResponse.ok(settings.updateProduct(admin, id, b.amountKrw(), b.webjeon(), b.onSale(), b.reason()));
	}

	@GetMapping("/lookup")
	@Operation(operationId = "AdminWallet_lookup", summary = "회원 웹전 조회",
		description = "운영진 전용. 공개 아이디 또는 회원 ID로 잔액과 최근 거래를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<WalletService.AdminLookup> lookup(@RequestParam String key, Authentication auth) {
		guard.require(CurrentViewer.id(auth));
		return ApiResponse.ok(wallets.lookup(key));
	}

	@PostMapping("/grant")
	@Operation(operationId = "AdminWallet_grant", summary = "웹전 지급",
		description = "운영진 전용. 사유가 필요하며 조치 이력이 남는다. 같은 requestKey의 재시도는 한 번만 지급한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<WalletService.Summary> grant(@Valid @RequestBody Move b, Authentication auth) {
		var admin = guard.require(CurrentViewer.id(auth));
		var target = parseUser(b.userId());
		wallets.adminGrant(admin, target, WalletController.parseKind(b.wallet()), b.amount(), b.reason(), b.requestKey());
		return ApiResponse.ok(wallets.summary(target));
	}

	@PostMapping("/revoke")
	@Operation(operationId = "AdminWallet_revoke", summary = "웹전 회수",
		description = "운영진 전용. 사유가 필요하며 조치 이력이 남는다. 잔액이 부족하면 일부만 회수하지 않고 전체를 거절한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<WalletService.Summary> revoke(@Valid @RequestBody Move b, Authentication auth) {
		var admin = guard.require(CurrentViewer.id(auth));
		var target = parseUser(b.userId());
		wallets.adminRevoke(admin, target, WalletController.parseKind(b.wallet()), b.amount(), b.reason(), b.requestKey());
		return ApiResponse.ok(wallets.summary(target));
	}

	@GetMapping("/test-accounts")
	@Operation(operationId = "AdminWallet_testAccounts", summary = "테스트 계정 목록",
		description = "운영진 전용. 승인된 테스트 계정 목록을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<java.util.Map<String, Object>>> testAccounts(Authentication auth) {
		guard.require(CurrentViewer.id(auth));
		return ApiResponse.ok(jdbc.sql("""
				SELECT u.user_id, u.username, u.nickname, t.approved_at, t.test_mode FROM wallet_test_accounts t
				JOIN users u ON u.user_id = t.user_id ORDER BY t.approved_at DESC LIMIT 100""")
			.query((rs, i) -> java.util.Map.<String, Object>of("userId", rs.getString(1), "username", rs.getString(2), "nickname",
					rs.getString(3), "approvedAt", rs.getTimestamp(4).toInstant().toString(), "testMode", rs.getBoolean(5)))
			.list());
	}

	@PutMapping("/test-accounts/{userId}")
	@Operation(operationId = "AdminWallet_approveTestAccount", summary = "테스트 계정 승인·철회",
		description = "운영진 전용. 사유가 필요하며 조치 이력이 남는다. 철회해도 지갑과 거래 내역은 남는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> approve(@PathVariable String userId, @Valid @RequestBody Approve b, Authentication auth) {
		var admin = guard.require(CurrentViewer.id(auth));
		testAccounts.setApproved(admin, parseUser(userId), b.approved(), b.reason());
		return ApiResponse.ok();
	}

	private static UUID parseUser(String id) {
		try {
			return UUID.fromString(id);
		}
		catch (IllegalArgumentException e) {
			throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
	}

}
