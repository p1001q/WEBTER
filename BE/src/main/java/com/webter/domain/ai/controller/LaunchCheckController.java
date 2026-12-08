package com.webter.domain.ai.controller;

import com.webter.domain.ai.dto.LaunchCheckDtos.Request;
import com.webter.domain.ai.dto.LaunchCheckDtos.Result;
import com.webter.domain.ai.service.LaunchCheckService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** WEBTER Launch Check API. 측정은 선택 실행이며 점수와 무관하게 서비스를 등록할 수 있다. */
@Tag(name = "Launch Check", description = "서비스 등록 전 선택형 진단 API")
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class LaunchCheckController {

	private final LaunchCheckService service;

	@PostMapping("/launch-check")
	@Operation(operationId = "LaunchCheck_run", summary = "Launch Check 실행",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 서비스 대표 URL 1개를 PageSpeed Insights(Lighthouse)로 진단한다. 동일 회원·URL·기기 24시간 임시 캐시를 쓰며 force로 다시 측정한다. 회원당 하루 한도가 있고 실패하면 차감하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Result> run(Authentication auth, @Valid @RequestBody Request body) {
		return ApiResponse.ok(service.check(CurrentViewer.require(auth), body));
	}

}
