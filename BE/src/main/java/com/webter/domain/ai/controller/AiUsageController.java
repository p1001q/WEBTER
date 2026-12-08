package com.webter.domain.ai.controller;

import com.webter.domain.ai.config.AiProperties;
import com.webter.domain.ai.dto.AiDtos.FeatureUsage;
import com.webter.domain.ai.dto.AiDtos.MyUsageView;
import com.webter.domain.ai.service.AiFeature;
import com.webter.domain.ai.service.AiSettingsService;
import com.webter.domain.ai.service.AiUsageService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 회원 본인의 AI·진단 기능별 오늘 사용 현황(한국 시간 매일 0시 초기화). */
@Tag(name = "AI 사용량", description = "AI·진단 기능 사용량 API")
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiUsageController {

	private final AiSettingsService settings;
	private final AiUsageService usage;
	private final AiProperties properties;
	private final com.webter.domain.ai.service.AiAccess access;

	@GetMapping("/usage")
	@Operation(operationId = "Ai_usage", summary = "내 AI 기능 오늘 사용량",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 등록 자동 채우기·Launch Check의 오늘 한도와 사용 횟수를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<MyUsageView> usage(Authentication auth) {
		var id = CurrentViewer.require(auth);
		var limits = settings.limits();
		return ApiResponse.ok(new MyUsageView(feature(id, AiFeature.AUTOFILL, limits.autofill()),
				feature(id, AiFeature.LAUNCH_CHECK, limits.launchCheck()), properties.geminiConfigured() && access.allowed(id, AiFeature.AUTOFILL),
				properties.pagespeedConfigured()));
	}

	private FeatureUsage feature(java.util.UUID id, AiFeature feature, int limit) {
		int used = usage.usedToday(id, feature);
		return new FeatureUsage(limit, used, Math.max(limit - used, 0));
	}

}
