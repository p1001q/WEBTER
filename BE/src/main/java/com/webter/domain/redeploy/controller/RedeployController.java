package com.webter.domain.redeploy.controller;

import com.webter.domain.redeploy.dto.RedeploySummary;
import com.webter.domain.redeploy.service.RedeployService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** 운영 중지 서비스의 재배포 요청. 현황(인원)은 로그인 없이 볼 수 있고 요청·취소는 가입을 완료한 회원만 한다. */
@RestController
@RequiredArgsConstructor
public class RedeployController {

	private final RedeployService redeploys;

	@GetMapping("/api/services/{id}/redeploy-requests")
	public ApiResponse<RedeploySummary> summary(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(redeploys.summary(id, CurrentViewer.id(authentication)));
	}

	@PostMapping("/api/services/{id}/redeploy-requests")
	public ApiResponse<RedeploySummary> request(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(redeploys.request(CurrentViewer.require(authentication), id));
	}

	@DeleteMapping("/api/services/{id}/redeploy-requests")
	public ApiResponse<RedeploySummary> cancel(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(redeploys.cancel(CurrentViewer.require(authentication), id));
	}

}
