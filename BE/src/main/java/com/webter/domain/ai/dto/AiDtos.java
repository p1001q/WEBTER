package com.webter.domain.ai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public final class AiDtos {

	private AiDtos() {
	}

	/** 운영진이 바꾸는 기능별 회원 일일 한도(한국 시간 매일 0시 초기화). 0은 기능 중지. */
	public record LimitsRequest(@NotNull @Min(0) @Max(100) Integer autofill,
			@NotNull @Min(0) @Max(100) Integer launchCheck, @NotNull @Min(0) @Max(200) Integer nubi) {
	}

	public record LimitsView(int autofill, int launchCheck, int nubi) {
	}

	public record BudgetView(String month, BigDecimal budgetKrw, BigDecimal spentKrw, BigDecimal reservedKrw,
			long successCount, long failedCount) {
	}

	public record AccessView(boolean enabled, boolean allowlistOnly, java.util.List<AllowedUserView> allowedUsers) {
	}

	public record AllowedUserView(java.util.UUID userId, String username, String nickname) {
	}

	public record AccessRequest(@NotNull Boolean enabled, @NotNull Boolean allowlistOnly) {
	}

	public record AllowRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 30) String username) {
	}

	public record AdminSettingsView(LimitsView limits, BudgetView budget, AccessView access) {
	}

	/** 회원이 보는 기능별 오늘 사용량. */
	public record FeatureUsage(int limit, int used, int remaining) {
	}

	/** aiAvailable은 Gemini 기반 기능(등록 자동 채우기)을 이 회원이 지금 쓸 수 있는지(운영 설정·허용 계정·서버 키 모두 충족). */
	public record MyUsageView(FeatureUsage autofill, FeatureUsage launchCheck, boolean aiAvailable,
			boolean launchCheckAvailable) {
	}

}
