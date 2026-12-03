package com.webter.domain.redeploy.controller;

import com.webter.domain.redeploy.dto.RedeploySummary;
import com.webter.domain.redeploy.service.RedeployService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** 운영 중지 서비스의 다시 쓰고 싶어요 요청. 현황(인원)은 로그인 없이 볼 수 있고 요청·취소는 가입을 완료한 회원만 한다. */
@Tag(name = "다시 쓰고 싶어요 요청", description = "다시 쓰고 싶어요 요청 관련 API")
@RestController
@RequiredArgsConstructor
public class RedeployController {

	private final RedeployService redeploys;

	@GetMapping("/api/services/{id}/redeploy-requests")
	@Operation(operationId = "Redeploy_summary",
		summary = "다시 쓰고 싶어요 요청 현황 조회",
		description = "로그인 없이 호출할 수 있다. 다시 쓰고 싶어요 요청 현황을 조회한다.")
	public ApiResponse<RedeploySummary> summary(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(redeploys.summary(id, CurrentViewer.id(authentication)));
	}

	@PostMapping("/api/services/{id}/redeploy-requests")
	@Operation(operationId = "Redeploy_request",
		summary = "서비스 다시 쓰고 싶어요 요청",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 운영 중지된 서비스에 다시 쓰고 싶다는 요청을 보낸다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<RedeploySummary> request(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(redeploys.request(CurrentViewer.require(authentication), id));
	}

	@DeleteMapping("/api/services/{id}/redeploy-requests")
	@Operation(operationId = "Redeploy_cancel",
		summary = "서비스 다시 쓰고 싶어요 요청 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 서비스 다시 쓰고 싶어요 요청을 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<RedeploySummary> cancel(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(redeploys.cancel(CurrentViewer.require(authentication), id));
	}

}
