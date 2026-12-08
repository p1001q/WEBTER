package com.webter.domain.wallet.controller;

import com.webter.domain.wallet.dto.WalletDtos.HypePurchase;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.HypeService;
import com.webter.global.exception.BusinessException;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 하입: 구매(관리 권한 회원)·내 현황·홈 캐러셀 노출(공개)·노출 성과 집계(공개). */
@Tag(name = "하입", description = "하입(간절한 공간 노출) 관련 API")
@RestController
@RequestMapping("/api/hype")
@RequiredArgsConstructor
public class HypeController {

	private final HypeService hypes;

	@GetMapping("/carousel")
	@Operation(operationId = "Hype_carousel", summary = "간절한 공간 탭 서비스 조회",
		description = "로그인 없이 호출할 수 있다. 선택한 카테고리(코드, 쉼표 구분·비우면 전체)에 맞는 적격 활성 하입을 최대 10개의 서로 다른 서비스 묶음으로 돌려준다. 활성 하입이 10개를 넘으면 시간 창마다 묶음이 바뀌어 모두 고르게 노출된다. 모든 항목은 광고(Sponsored)이며 일반 최신·급상승·인기 결과와 섞지 않는다.")
	public ApiResponse<HypeService.Carousel> carousel(@RequestParam(required = false) List<String> category) {
		return ApiResponse.ok(hypes.carousel(category, Instant.now()));
	}

	@PostMapping("/events")
	@Operation(operationId = "Hype_events", summary = "하입 노출·이동·클릭 집계",
		description = "로그인 없이 호출할 수 있다. type은 IMPRESSION(노출)·DETAIL(상세 이동)·LAUNCH(이용하기 클릭)이고 hypeIds는 최대 10개다. 활성 하입만 집계하며 노출·클릭 횟수를 보장하지 않는다.")
	public ApiResponse<Void> events(@RequestBody EventBody body) {
		if (body == null) {
			throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
		hypes.record(body.type(), body.hypeIds());
		return ApiResponse.ok();
	}

	public record EventBody(String type, List<Long> hypeIds) {
	}

	@PostMapping("/purchase")
	@Operation(operationId = "Hype_purchase", summary = "하입 구매·연장",
		description = "공개·운영 중인 본인 관리 서비스(팀은 소유자·관리자)를 운영 지갑 웹전으로 24시간 하입한다. 활성 중이면 기존 종료 시각에서 24시간을 늘린다. 같은 requestKey의 재시도는 한 번만 차감·연장한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<HypeService.Bought> purchase(@Valid @RequestBody HypePurchase body, Authentication auth) {
		return ApiResponse.ok(hypes.purchase(CurrentViewer.require(auth), body.serviceId(), body.requestKey()));
	}

	@GetMapping("/mine")
	@Operation(operationId = "Hype_mine", summary = "내 서비스 하입 현황",
		description = "관리하는 서비스의 하입 상태·종료 시각과 노출·상세 이동·이용하기 클릭 누적을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<HypeService.Mine>> mine(Authentication auth) {
		return ApiResponse.ok(hypes.mine(CurrentViewer.require(auth)));
	}

}
