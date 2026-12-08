package com.webter.domain.ai.controller;

import com.webter.domain.ai.dto.AiDtos.AccessRequest;
import com.webter.domain.ai.dto.AiDtos.AccessView;
import com.webter.domain.ai.dto.AiDtos.AllowRequest;
import com.webter.domain.ai.dto.AiDtos.AllowedUserView;
import com.webter.domain.ai.dto.AiDtos.AdminSettingsView;
import com.webter.domain.ai.dto.AiDtos.BudgetView;
import com.webter.domain.ai.dto.AiDtos.LimitsRequest;
import com.webter.domain.ai.dto.AiDtos.LimitsView;
import com.webter.domain.ai.service.AiLimits;
import com.webter.domain.ai.service.AiSettingsService;
import com.webter.domain.ai.service.AiUsageService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AI 기능 한도·사용량 운영 API(운영진만). 원문 없이 횟수·비용만 보여 준다. */
@Tag(name = "AI 운영", description = "AI 기능 한도·사용량 운영 API")
@RestController
@RequestMapping("/api/admin/ai")
@RequiredArgsConstructor
public class AdminAiController {

	private final AiSettingsService settings;
	private final AiUsageService usage;

	@GetMapping("/settings")
	@Operation(operationId = "AdminAi_settings", summary = "AI 한도·이번 달 사용량 조회",
		description = "운영진 전용. 기능별 회원 일일 한도와 이번 달 AI 예산 사용 현황을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminSettingsView> get() {
		return ApiResponse.ok(view(settings.limits()));
	}

	@PutMapping("/settings")
	@Operation(operationId = "AdminAi_updateSettings", summary = "AI 기능별 회원 일일 한도 변경",
		description = "운영진 전용. 등록 자동 채우기·Launch Check·누비의 회원 일일 한도를 바꾸고 변경 이력을 남긴다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminSettingsView> update(Authentication auth, @Valid @RequestBody LimitsRequest body) {
		AiLimits next = settings.update(CurrentViewer.id(auth),
				new AiLimits(body.autofill(), body.launchCheck(), body.nubi()));
		return ApiResponse.ok(view(next));
	}

	@PutMapping("/access")
	@Operation(operationId = "AdminAi_updateAccess", summary = "AI 기능 사용 설정 변경",
		description = "운영진 전용. Gemini 기반 기능의 사용 스위치(기본 꺼짐)와 허용 계정 모드를 바꾸고 이력을 남긴다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminSettingsView> updateAccess(Authentication auth, @Valid @RequestBody AccessRequest body) {
		settings.updateAccess(CurrentViewer.id(auth), body.enabled(), body.allowlistOnly());
		return ApiResponse.ok(view(settings.limits()));
	}

	@PostMapping("/allowed-users")
	@Operation(operationId = "AdminAi_allowUser", summary = "AI 허용 계정 추가",
		description = "운영진 전용. 공개 아이디로 AI 기능 허용 계정을 추가한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminSettingsView> allow(Authentication auth, @Valid @RequestBody AllowRequest body) {
		settings.allow(CurrentViewer.id(auth), body.username());
		return ApiResponse.ok(view(settings.limits()));
	}

	@DeleteMapping("/allowed-users/{userId}")
	@Operation(operationId = "AdminAi_revokeUser", summary = "AI 허용 계정 제거",
		description = "운영진 전용. AI 기능 허용 계정을 뺀다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminSettingsView> revoke(Authentication auth, @PathVariable java.util.UUID userId) {
		settings.revoke(CurrentViewer.id(auth), userId);
		return ApiResponse.ok(view(settings.limits()));
	}

	private AdminSettingsView view(AiLimits limits) {
		var s = usage.summary();
		var access = settings.access();
		AccessView accessView = new AccessView(access.enabled(), access.allowlistOnly(), settings.allowedUsers().stream()
			.map(u -> new AllowedUserView(u.userId(), u.username(), u.nickname())).toList());
		return new AdminSettingsView(new LimitsView(limits.autofill(), limits.launchCheck(), limits.nubi()),
				new BudgetView(s.month(), s.budgetKrw(), s.spentKrw(), s.reservedKrw(), s.successCount(), s.failedCount()), accessView);
	}

}
