package com.webter.domain.stats.controller;

import com.webter.domain.analytics.service.AnalyticsIngestService;
import com.webter.domain.analytics.service.OfficialEventContextService;
import com.webter.domain.stats.entity.EventType;
import com.webter.domain.stats.service.ServiceEventService;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "공식 집계", description = "공식 집계 관련 API")
@RestController
@RequestMapping("/api/services/{serviceId}/events")
@RequiredArgsConstructor
public class ServiceEventController {

	private final ServiceEventService events;

	/** 본문은 선택이다. 선택 동의한 브라우저만 분석 세션과 클릭 위치(card·detail·other)를 보낸다. */
	public record Body(String sessionId, String visitorKey, String placement) {
	}

	@PostMapping("/{type}")
	@Operation(operationId = "ServiceEvent_record",
		summary = "서비스 조회·실행 이벤트 기록",
		description = "로그인 없이 호출할 수 있다. type은 VIEW·LAUNCH다. 가입 대기는 허용하지 않으며 비회원도 기록할 수 있다. 본문은 선택이며 상세 분석에 동의한 브라우저만 sessionId·visitorKey·placement를 보낸다.")
	public ApiResponse<Map<String, String>> record(@PathVariable long serviceId, @PathVariable EventType type,
			@RequestBody(required = false) Body body, @AuthenticationPrincipal SessionPrincipal principal,
			HttpServletRequest request) {
		if (principal instanceof SessionPrincipal.PendingSignup) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		boolean bot = request.getHeader("User-Agent") != null
				&& AnalyticsIngestService.BOT.matcher(request.getHeader("User-Agent")).find();
		var context = body == null || bot ? null
				: new OfficialEventContextService.Context(body.sessionId(), body.visitorKey(), body.placement());
		String status = events.record(serviceId, principal instanceof SessionPrincipal.Member member ? member.userId() : null,
				type, request.getRemoteAddr(), context);
		return ApiResponse.ok(Map.of("analytics", status));
	}

}
