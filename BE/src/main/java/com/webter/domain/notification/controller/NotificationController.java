package com.webter.domain.notification.controller;

import com.webter.domain.notification.dto.NotificationView;
import com.webter.domain.notification.service.NotificationService;
import com.webter.domain.reaction.dto.CursorPage;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 내 알림. 가입을 완료한 회원만 쓰며 본인 알림만 다룬다(SecurityConfig의 기본 규칙). */
@Tag(name = "알림", description = "알림 관련 API")
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

	private final NotificationService notifications;

	@GetMapping
	@Operation(operationId = "Notification_list",
		summary = "내 알림 목록 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인의 알림만 조회한다. unread=true이면 안 읽은 알림으로 제한하며 cursor와 limit으로 페이지를을 이동한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CursorPage<NotificationView>> list(@AuthenticationPrincipal SessionPrincipal.Member member,
			@RequestParam(defaultValue = "false") boolean unread, @RequestParam(required = false) String cursor,
			@RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(notifications.list(member.userId(), unread, cursor, limit));
	}

	@GetMapping("/unread-count")
	@Operation(operationId = "Notification_unreadCount",
		summary = "안 읽은 알림 수 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 안 읽은 알림 수를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<UnreadCount> unreadCount(@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(new UnreadCount(notifications.unreadCount(member.userId())));
	}

	@PutMapping("/read-all")
	@Operation(operationId = "Notification_readAll",
		summary = "내 알림 모두 읽음 처리",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인의 모든 알림을 읽음 처리한다. 이용 제한 계정도 호출할 수 있다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> readAll(@AuthenticationPrincipal SessionPrincipal.Member member) {
		notifications.markAllRead(member.userId());
		return ApiResponse.ok();
	}

	/** 알림을 눌러 이동하기 전에 대상에 지금도 접근할 수 있는지 서버가 다시 확인한다. */
	@GetMapping("/{id}/access")
	@Operation(operationId = "Notification_access",
		summary = "알림 대상 접근 가능 여부 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 알림이 가리키는 대상에 현재 접근할 수 있는지 확인한다. 화면 이동 전에 호출한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Access> access(@PathVariable long id, @AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(new Access(notifications.canAccessTarget(member.userId(), id)));
	}

	@PutMapping("/{id}/read")
	@Operation(operationId = "Notification_read",
		summary = "내 알림 읽음 처리",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인의 알림을 읽음 처리한다. 이용 제한 계정도 가능하며 타인 알림은 404로 처리한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> read(@PathVariable long id, @AuthenticationPrincipal SessionPrincipal.Member member) {
		notifications.markRead(member.userId(), id);
		return ApiResponse.ok();
	}

	@DeleteMapping("/{id}")
	@Operation(operationId = "Notification_delete",
		summary = "내 알림 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 알림을 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(@PathVariable long id, @AuthenticationPrincipal SessionPrincipal.Member member) {
		notifications.delete(member.userId(), id);
		return ApiResponse.ok();
	}

	@DeleteMapping
	@Operation(operationId = "Notification_deleteAll",
		summary = "내 알림 전체 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 알림 전체를 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> deleteAll(@AuthenticationPrincipal SessionPrincipal.Member member) {
		notifications.deleteAll(member.userId());
		return ApiResponse.ok();
	}

	public record UnreadCount(long count) {
	}

	public record Access(boolean accessible) {
	}

}
