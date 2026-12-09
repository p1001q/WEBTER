package com.webter.domain.servicenews.controller;

import com.webter.domain.servicenews.dto.ServiceNewsStatus;
import com.webter.domain.servicenews.service.ServiceNewsService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

/** 서비스별 새소식 알림 받기. 상태는 로그인 없이 조회할 수 있고(비로그인은 항상 받지 않음) 설정·해제는 가입을 완료한 회원만 한다. */
@Tag(name = "서비스 새소식 알림", description = "서비스별 새소식(제작 일지·버전) 알림 API")
@RestController
@RequiredArgsConstructor
public class ServiceNewsController {

	private final ServiceNewsService news;

	@GetMapping("/api/services/{id}/news-subscription")
	@Operation(operationId = "ServiceNews_status",
		summary = "서비스 새소식 알림 상태 조회",
		description = "로그인 없이 호출할 수 있다. 내가 이 서비스의 새소식 알림을 받고 있는지 조회한다. 비로그인은 항상 false다.")
	public ApiResponse<ServiceNewsStatus> status(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(news.status(id, CurrentViewer.id(authentication)));
	}

	@PutMapping("/api/services/{id}/news-subscription")
	@Operation(operationId = "ServiceNews_subscribe",
		summary = "서비스 새소식 알림 받기",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 제작 일지 신규 공개와 버전 추가 알림을 받는다. 이미 받고 있으면 그대로다. 내 서비스·소속 팀 서비스는 설정할 수 없다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ServiceNewsStatus> subscribe(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(news.subscribe(CurrentViewer.require(authentication), id));
	}

	@DeleteMapping("/api/services/{id}/news-subscription")
	@Operation(operationId = "ServiceNews_unsubscribe",
		summary = "서비스 새소식 알림 해제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 새소식 알림 받기를 해제한다. 받고 있지 않아도 같은 상태가 된다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ServiceNewsStatus> unsubscribe(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(news.unsubscribe(CurrentViewer.require(authentication), id));
	}

}
