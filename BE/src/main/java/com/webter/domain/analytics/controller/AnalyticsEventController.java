package com.webter.domain.analytics.controller;

import com.webter.domain.analytics.service.AnalyticsEventService;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 사용자 지정 분석 이벤트(5차 A-6). 본인 소유 개인 서비스만 대상이며 이벤트 CRUD는 무료다. */
@Tag(name = "성과 분석", description = "성과 분석 관련 API")
@RestController
@RequestMapping("/api/creator-analytics/services/{serviceId}/events")
@RequiredArgsConstructor
public class AnalyticsEventController {

	/** description은 선택이다. date는 KST 달력 날짜(YYYY-MM-DD)다. */
	public record EventBody(String title, LocalDate date, String description) {
	}

	private final AnalyticsEventService events;

	@GetMapping
	@Operation(operationId = "CreatorAnalytics_events",
		summary = "분석 이벤트 목록 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인 소유 개인 서비스의 사용자 지정 이벤트(kind=CUSTOM, editable=true)와 버전 업데이트 자동 기록(kind=AUTO, editable=false)을 날짜 내림차순으로 보여 준다. key는 비교·리포트에서 이벤트를 가리키는 값(c-{id}, v-{id})이다. registeredDate는 서비스 등록일(KST)이며 그 이전 날짜의 이벤트에는 실제 성과 데이터가 없다. 팀 소유 서비스는 403, 없거나 남의 서비스는 404다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AnalyticsEventService.EventList> list(@PathVariable long serviceId,
			@AuthenticationPrincipal SessionPrincipal principal) {
		return ApiResponse.ok(events.list(member(principal), serviceId));
	}

	@PostMapping
	@Operation(operationId = "CreatorAnalytics_eventCreate",
		summary = "분석 이벤트 추가",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 제목(1~60자)·날짜(2000-01-01~오늘 KST, 미래 제외, 서비스 등록 이전 가능)·선택 설명(500자 이내)을 기록한다. 서비스당 최대 100개(초과 409)이고 같은 날짜에 여러 개를 둘 수 있다. 성과 집계 값은 바뀌지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ResponseEntity<ApiResponse<AnalyticsEventService.EventItem>> create(@PathVariable long serviceId, @RequestBody EventBody body,
			@AuthenticationPrincipal SessionPrincipal principal) {
		var created = events.create(member(principal), serviceId, body.title(), body.date(), body.description());
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
	}

	@PutMapping("/{eventId}")
	@Operation(operationId = "CreatorAnalytics_eventUpdate",
		summary = "분석 이벤트 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 사용자 지정 이벤트의 제목·날짜·설명을 고친다. 자동 기록(버전 업데이트)은 수정할 수 없다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AnalyticsEventService.EventItem> update(@PathVariable long serviceId, @PathVariable long eventId,
			@RequestBody EventBody body, @AuthenticationPrincipal SessionPrincipal principal) {
		return ApiResponse.ok(events.update(member(principal), serviceId, eventId, body.title(), body.date(), body.description()));
	}

	@DeleteMapping("/{eventId}")
	@Operation(operationId = "CreatorAnalytics_eventDelete",
		summary = "분석 이벤트 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 사용자 지정 이벤트를 삭제한다. 자동 기록(버전 업데이트)은 삭제할 수 없다. 성과 집계 값은 바뀌지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(@PathVariable long serviceId, @PathVariable long eventId,
			@AuthenticationPrincipal SessionPrincipal principal) {
		events.delete(member(principal), serviceId, eventId);
		return ApiResponse.ok();
	}

	@GetMapping("/compare")
	@Operation(operationId = "CreatorAnalytics_eventCompare",
		summary = "분석 이벤트 기준 비교",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. event(c-{id} 또는 v-{id})만 주면 이벤트 당일을 제외한 이전 7일(기준)과 이후 7일(현재)을, other까지 주면 두 이벤트 각각의 다음 날부터 7일(event=기준, other=현재)을 비교한다. 날짜가 같은 두 이벤트는 비교할 수 없다(400). "
				+ "context.base·current는 구간(from·to)과 state(READY·NO_DATA 서비스 등록 이전·PARTIAL 일부가 등록 이전·NOT_COMPLETE 아직 끝나지 않음)다. comparable=false이면 comparison이 없고 reason(BEFORE_·AFTER_·FIRST_·SECOND_ + state)을 알려 준다. 없는 데이터를 0건으로 채우지 않는다. "
				+ "comparable=true이면 comparison은 /api/creator-analytics/compare와 같은 형식이며 분당 호출 한도도 같다. 변화는 관찰된 차이이며 이벤트 때문이라고 단정하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AnalyticsEventService.EventCompare> compare(@PathVariable long serviceId, @RequestParam String event,
			@RequestParam(required = false) String other, @AuthenticationPrincipal SessionPrincipal principal) {
		return ApiResponse.ok(events.compare(member(principal), serviceId, event, other));
	}

	private static UUID member(SessionPrincipal principal) {
		if (!(principal instanceof SessionPrincipal.Member m)) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		return m.userId();
	}

}
