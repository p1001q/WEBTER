package com.webter.domain.wallet.controller;

import com.webter.domain.wallet.dto.WalletDtos.CheckoutOrder;
import com.webter.domain.wallet.dto.WalletDtos.Confirm;
import com.webter.domain.wallet.dto.WalletDtos.CreateOrder;
import com.webter.domain.wallet.dto.WalletDtos.Overview;
import com.webter.domain.wallet.dto.WalletDtos.Prices;
import com.webter.domain.wallet.dto.WalletDtos.Purchase;
import com.webter.domain.wallet.dto.WalletDtos.TestMode;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.ChargeService;
import com.webter.domain.wallet.service.PassService;
import com.webter.domain.wallet.service.TestAccounts;
import com.webter.domain.wallet.service.WalletLedger.Kind;
import com.webter.domain.wallet.service.WalletService;
import com.webter.domain.wallet.service.WalletSettingsService;
import com.webter.global.exception.BusinessException;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 마이페이지 웹전: 잔액·거래 내역·테스트 충전(승인된 테스트 계정만). 모든 요청은 가입을 완료한 회원의 본인 지갑에만 닿는다. */
@Tag(name = "웹전 지갑", description = "웹전 지갑·거래 내역·테스트 충전 관련 API")
@RestController
@RequestMapping("/api/wallet")
@RequiredArgsConstructor
public class WalletController {

	private final WalletService wallets;

	private final WalletSettingsService settings;

	private final ChargeService charges;

	private final TestAccounts testAccounts;

	private final PassService passes;

	@GetMapping
	@Operation(operationId = "Wallet_overview", summary = "내 웹전 지갑 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 운영 지갑 잔액, 승인된 테스트 계정이면 테스트 지갑 잔액과 충전 상품·상품 가격을 돌려준다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Overview> overview(Authentication auth) {
		var me = CurrentViewer.require(auth);
		var s = settings.get();
		var summary = wallets.summary(me);
		return ApiResponse.ok(new Overview(summary, charges.enabled() && summary.testAccount(),
				summary.testAccount() ? settings.products().stream().filter(WalletSettingsService.Product::onSale).toList() : List.of(),
				new Prices(s.reportTicketPrice(), s.dayPassPrice(), s.monthPassPrice(), s.hypePrice(), s.reportTicketOnSale(),
						s.dayPassOnSale(), s.monthPassOnSale(), s.hypeOnSale())));
	}

	@GetMapping("/transactions")
	@Operation(operationId = "Wallet_transactions", summary = "웹전 거래 내역 조회",
		description = "본인 지갑의 거래 내역을 최신순으로 조회한다. wallet=OPERATING(기본)·TEST(테스트 계정만), before는 이전 페이지의 nextBefore다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<WalletService.TxPage> transactions(@RequestParam(defaultValue = "OPERATING") String wallet,
			@RequestParam(required = false) Long before, @RequestParam(defaultValue = "20") int limit, Authentication auth) {
		var me = CurrentViewer.require(auth);
		Kind kind = parseKind(wallet);
		if (kind == Kind.TEST) {
			testAccounts.require(me);
		}
		return ApiResponse.ok(wallets.transactions(me, kind, before, limit));
	}

	@PutMapping("/test-mode")
	@Operation(operationId = "Wallet_testMode", summary = "테스트 모드 전환",
		description = "승인된 테스트 계정만 쓴다. 테스트 모드를 켜면 분석 권한 제한(이용권 필요)을 검증하고, 끄면 기존 무료 분석이 그대로 동작한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<WalletService.Summary> testMode(@Valid @RequestBody TestMode body, Authentication auth) {
		var me = CurrentViewer.require(auth);
		testAccounts.setTestMode(me, body.enabled());
		return ApiResponse.ok(wallets.summary(me));
	}

	@GetMapping("/charge-orders")
	@Operation(operationId = "Wallet_chargeOrders", summary = "내 충전 주문 조회",
		description = "승인된 테스트 계정의 최근 충전 주문(최대 30건)과 취소 가능 여부를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<ChargeService.Order>> orders(Authentication auth) {
		var me = CurrentViewer.require(auth);
		testAccounts.require(me);
		return ApiResponse.ok(charges.list(me));
	}

	@PostMapping("/charge-orders")
	@Operation(operationId = "Wallet_createOrder", summary = "테스트 충전 주문 생성",
		description = "승인된 테스트 계정만 쓴다. 상품으로 주문을 만들고 토스페이먼츠 결제창에 넘길 주문번호·금액을 돌려준다. 금액은 서버의 상품 값만 쓴다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ResponseEntity<ApiResponse<CheckoutOrder>> createOrder(@Valid @RequestBody CreateOrder body, Authentication auth) {
		var me = CurrentViewer.require(auth);
		var order = charges.createOrder(me, body.productId());
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(new CheckoutOrder(order, testAccounts.customerKey(me).toString())));
	}

	@PostMapping("/charge-orders/confirm")
	@Operation(operationId = "Wallet_confirmOrder", summary = "테스트 결제 승인",
		description = "결제창이 돌려준 paymentKey·orderId·amount로 서버가 토스페이먼츠에 승인을 요청하고 주문번호·금액·상태를 검증한 뒤 웹전을 지급한다. 같은 주문의 반복 요청은 한 번만 지급한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ChargeService.Order> confirm(@Valid @RequestBody Confirm body, Authentication auth) {
		var me = CurrentViewer.require(auth);
		testAccounts.require(me);
		return ApiResponse.ok(charges.confirm(me, body.paymentKey(), body.orderId(), body.amount()));
	}

	@PostMapping("/charge-orders/{orderId}/cancel")
	@Operation(operationId = "Wallet_cancelOrder", summary = "테스트 충전 주문 전체 취소",
		description = "해당 주문으로 지급된 웹전을 전혀 쓰지 않았을 때만 전체 취소한다. 부분 취소는 없다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ChargeService.Order> cancel(@PathVariable String orderId, Authentication auth) {
		var me = CurrentViewer.require(auth);
		testAccounts.require(me);
		return ApiResponse.ok(charges.cancel(me, orderId));
	}

	@GetMapping("/passes")
	@Operation(operationId = "Wallet_passes", summary = "내 분석 이용권 조회",
		description = "승인된 테스트 계정의 기간제 이용권 만료 시각, 미사용 리포트 1회권 수, 오늘 만든 새 리포트 수를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<PassService.Overview> passes(Authentication auth) {
		var me = CurrentViewer.require(auth);
		testAccounts.require(me);
		return ApiResponse.ok(passes.overview(me));
	}

	@PostMapping("/passes/purchase")
	@Operation(operationId = "Wallet_purchasePass", summary = "분석 이용권 구매(테스트 모드)",
		description = "승인된 테스트 계정이 테스트 지갑 웹전으로 REPORT(리포트 1회권)·DAY(24시간권)·MONTH(30일권)를 산다. 같은 requestKey의 재시도는 한 번만 차감한다. 구매 후 단순 변심 취소는 없다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<PassService.Bought> purchasePass(@Valid @RequestBody Purchase body, Authentication auth) {
		return ApiResponse.ok(passes.purchase(CurrentViewer.require(auth), body.product(), body.requestKey()));
	}

	static Kind parseKind(String value) {
		try {
			return Kind.valueOf(value.toUpperCase());
		}
		catch (IllegalArgumentException e) {
			throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
	}

}
