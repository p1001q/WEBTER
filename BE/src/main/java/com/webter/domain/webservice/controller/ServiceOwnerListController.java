package com.webter.domain.webservice.controller;

import com.webter.domain.webservice.dto.ServicePageResponse;
import com.webter.domain.webservice.service.ServiceQueryService;
import com.webter.global.response.ApiResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 회원·팀 단위 공개 서비스 목록(프로필·팀 프로필 탭). 로그인 없이 쓸 수 있다. */
@RestController
@RequiredArgsConstructor
public class ServiceOwnerListController {

	private final ServiceQueryService queries;

	/** 한 회원의 개인 서비스·소속 팀 서비스(공개만, 최신순). scope는 all·personal·team. */
	@GetMapping("/api/users/{userId}/services")
	public ApiResponse<ServicePageResponse> userServices(@PathVariable UUID userId,
			@RequestParam(defaultValue = "all") String scope, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(queries.userServices(userId, scope, page, size));
	}

	/** 한 팀의 공개 서비스(최신순). */
	@GetMapping("/api/teams/{teamId}/services")
	public ApiResponse<ServicePageResponse> teamServices(@PathVariable long teamId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(queries.teamServices(teamId, page, size));
	}

}
