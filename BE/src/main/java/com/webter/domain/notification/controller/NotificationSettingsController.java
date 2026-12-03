package com.webter.domain.notification.controller;

import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationPolicy;
import com.webter.domain.notification.service.NotificationPreferenceService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 내 알림 수신 설정. 선택형 7종만 켜고 끌 수 있고 필수 알림은 목록에 안내용으로만 내려 준다. */
@Tag(name = "알림 설정", description = "알림 설정 관련 API")
@RestController
@RequestMapping("/api/notifications/settings")
@RequiredArgsConstructor
public class NotificationSettingsController {

	private final NotificationPreferenceService preferences;

	@GetMapping
	@Operation(operationId = "NotificationSettings_get",
		summary = "내 알림 수신 설정 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 선택 수신 유형별 설정과 수신을 끌 수 없는 필수 알림 유형을 함께 반환한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Settings> get(@AuthenticationPrincipal SessionPrincipal.Member member) {
		List<Item> optional = preferences.optionalSettings(member.userId())
			.entrySet()
			.stream()
			.map(e -> new Item(e.getKey(), e.getValue()))
			.toList();
		return ApiResponse.ok(new Settings(optional, List.copyOf(NotificationPolicy.REQUIRED)));
	}

	@PutMapping("/{type}")
	@Operation(operationId = "NotificationSettings_set",
		summary = "유형별 알림 수신 설정 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 선택형 알림 유형의 enabled를 변경한다. 필수 알림은 수신을 끌 수 없다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Item> set(@PathVariable String type, @RequestBody Update body,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		preferences.set(member.userId(), type, body.enabled());
		return ApiResponse.ok(new Item(NotificationType.valueOf(type), body.enabled()));
	}

	public record Settings(List<Item> optional, List<NotificationType> required) {
	}

	public record Item(NotificationType type, boolean enabled) {
	}

	public record Update(boolean enabled) {
	}

}
