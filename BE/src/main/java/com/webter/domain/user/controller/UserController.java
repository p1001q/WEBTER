package com.webter.domain.user.controller;

import com.webter.domain.user.dto.MemberResponse;
import com.webter.domain.user.dto.UpdateProfileRequest;
import com.webter.domain.user.service.AccountService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 로그인한 회원 본인의 계정 설정. 가입을 완료한 회원만 호출할 수 있다(SecurityConfig). */
@Tag(name = "내 계정", description = "내 계정 관련 API")
@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class UserController {

	private final AccountService accountService;

	private final com.webter.domain.analytics.service.AnalyticsConsentService analyticsConsents;

	public record AnalyticsConsentRequest(@jakarta.validation.constraints.NotNull Boolean granted) {
	}

	@PutMapping
	@Operation(operationId = "User_update",
		summary = "내 프로필 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인의 프로필 정보를 수정하고 갱신된 회원 정보를 반환한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<MemberResponse> update(Authentication authentication, @Valid @RequestBody UpdateProfileRequest body) {
		return ApiResponse.ok(accountService.updateProfile(memberId(authentication), body));
	}

	/** 자체 상세 분석(선택) 동의를 바꾼다. 철회하면 연결된 분석 기록의 식별값을 지운다. */
	@PutMapping("/analytics-consent")
	@Operation(operationId = "User_analyticsConsent",
		summary = "상세 분석 수집 동의 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 상세 분석 수집에 대한 본인의 선택 동의를 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AnalyticsConsentRequest> analyticsConsent(Authentication authentication,
			@Valid @RequestBody AnalyticsConsentRequest body) {
		analyticsConsents.set(memberId(authentication), body.granted());
		return ApiResponse.ok(body);
	}

	/** 탈퇴하면 이 세션도 즉시 끊는다. */
	@DeleteMapping
	@Operation(operationId = "User_withdraw",
		summary = "회원 탈퇴",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 회원 탈퇴 후 현재 로그인 세션도 즉시 종료한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> withdraw(Authentication authentication, HttpServletRequest request,
			HttpServletResponse response) {
		accountService.withdraw(memberId(authentication));
		new SecurityContextLogoutHandler().logout(request, response, authentication);
		return ApiResponse.ok();
	}

	private static java.util.UUID memberId(Authentication authentication) {
		return ((SessionPrincipal.Member) authentication.getPrincipal()).userId();
	}

}
