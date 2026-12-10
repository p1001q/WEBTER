package com.webter.domain.admin.demo;

import com.webter.domain.community.service.CommunityMembers;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 운영진 시연 리모콘이 쓰는 API. 시연하는 운영진 본인에게만 작용한다.
 * 알림 예시는 본인에게만 저장하고, 횟수 초기화는 본인의 일일 사용 기록만 되돌린다(다른 회원·서비스 데이터는 건드리지 않는다).
 */
@Tag(name = "운영진 시연", description = "운영진 시연 리모콘 API")
@RestController
@RequestMapping("/api/admin/demo")
@RequiredArgsConstructor
public class AdminDemoController {

	private final CommunityMembers members;

	private final NotificationDispatcher dispatcher;

	private final JdbcClient jdbc;

	public record NotificationRequest(List<String> types) {
	}

	public record CountResult(int count) {
	}

	@PostMapping("/notifications")
	@Operation(operationId = "AdminDemo_notifications",
		summary = "시연용 알림 보내기",
		description = "운영진 전용. 알림 종류별 예시 알림을 운영진 본인에게 만든다. types를 비우면 모든 종류를 만든다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@Transactional
	public ApiResponse<CountResult> notifications(Authentication auth, @RequestBody(required = false) NotificationRequest body) {
		UUID me = CurrentViewer.id(auth);
		members.requireAdmin(me);
		List<NotificationType> types = new ArrayList<>();
		if (body == null || body.types() == null || body.types().isEmpty()) {
			types.addAll(List.of(NotificationType.values()));
		}
		else {
			for (String t : body.types()) {
				try {
					types.add(NotificationType.valueOf(t));
				}
				catch (IllegalArgumentException e) {
					throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
				}
			}
		}
		Long service = jdbc.sql("SELECT service_id FROM services WHERE owner_id = :u ORDER BY service_id LIMIT 1")
			.param("u", me).query(Long.class).optional()
			.or(() -> jdbc.sql("SELECT service_id FROM services ORDER BY service_id LIMIT 1").query(Long.class).optional())
			.orElse(null);
		UUID actor = jdbc.sql("SELECT user_id FROM users WHERE user_id <> :u ORDER BY created_at LIMIT 1")
			.param("u", me).query(UUID.class).optional().orElse(null);
		long stamp = System.currentTimeMillis();
		int saved = 0;
		for (NotificationType type : types) {
			Event e = Event.of(type, "demo:" + type.name() + ":" + stamp).actor(actor).service(service)
				.team(null, "시연 팀");
			String kind = switch (type) {
				case POST_NEW_OPINION, COMMUNITY_LAUNCH -> "POST";
				case SUGGESTION_STATUS -> "SUGGESTION";
				case NOTICE_GENERAL -> "NOTICE";
				case INQUIRY_ANSWER -> "INQUIRY";
				case OPERATION_NOTICE -> "OPERATION";
				case ACCOUNT_SECURITY -> "ACCOUNT";
				case SERVICE_NEWS -> "REFLECTION";
				default -> null;
			};
			if (kind != null) {
				e = e.target(kind, null, "시연용 알림이에요");
			}
			if (type == NotificationType.REGISTRATION_RESTRICTED || type == NotificationType.SERVICE_BLOCKED
					|| type == NotificationType.CONTENT_HIDDEN || type == NotificationType.SERVICE_HIDDEN
					|| type == NotificationType.COLLECTION_HIDDEN) {
				e = e.reason("시연용 사유 문구예요");
			}
			saved += dispatcher.dispatch(e, me);
		}
		return ApiResponse.ok(new CountResult(saved));
	}

	@PostMapping("/reset-limits")
	@Operation(operationId = "AdminDemo_resetLimits",
		summary = "시연용 횟수 제한 초기화",
		description = "운영진 전용. 운영진 본인의 오늘 서비스 등록·AI 기능·누비 대화·품질 측정 횟수를 되돌린다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@Transactional
	public ApiResponse<CountResult> resetLimits(Authentication auth) {
		UUID me = CurrentViewer.id(auth);
		members.requireAdmin(me);
		int n = jdbc.sql("DELETE FROM daily_usage WHERE user_id = :u").param("u", me).update();
		n += jdbc.sql("DELETE FROM ai_daily_usage WHERE user_id = :u").param("u", me).update();
		// 측정 기록은 지우지 않고 하루 전으로 옮겨 오늘 횟수와 24시간 재사용에서 빠지게 한다
		n += jdbc.sql("UPDATE service_quality_reports SET measured_at = measured_at - interval '2 days' WHERE requested_by = :u AND measured_at > now() - interval '2 days'")
			.param("u", me).update();
		return ApiResponse.ok(new CountResult(n));
	}

}
