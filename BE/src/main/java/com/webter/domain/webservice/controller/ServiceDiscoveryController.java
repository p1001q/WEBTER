package com.webter.domain.webservice.controller;

import com.webter.domain.webservice.dto.DiscoveryResponses.RandomResult;
import com.webter.domain.webservice.dto.DiscoveryResponses.TagCount;
import com.webter.domain.webservice.dto.ServiceResponse;
import com.webter.domain.webservice.service.ServiceDiscoveryService;
import com.webter.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 랜덤 발견·유사 추천·태그 빈도. 로그인 없이 쓸 수 있다(공개이고 운영 중인 서비스만). */
@Tag(name = "서비스 발견", description = "서비스 발견 관련 API")
@RestController
@RequestMapping("/api/services")
@RequiredArgsConstructor
public class ServiceDiscoveryController {

	private final ServiceDiscoveryService discovery;

	/**
	 * 카테고리별 태그 상위 목록(서로 다른 서비스 수 기준). category는 쉼표로 여러 개이며 없으면 전체다.
	 * minServices는 태그를 쓰는 서비스 수의 하한(탐색 1, 등록 추천 2), limit은 최대 20이다(화면 표시는 10개).
	 */
	@GetMapping("/tags/popular")
	@Operation(operationId = "ServiceDiscovery_popularTags",
		summary = "인기 태그 조회",
		description = "로그인 없이 호출할 수 있다. 카테고리별 사용 서비스 수 기준 인기 태그를 조회한다. minServices는 최소 사용 서비스 수(탐색 1, 등록 추천 2), limit은 최대 20이다.")
	public ApiResponse<List<TagCount>> popularTags(@RequestParam(required = false) List<String> category,
			@RequestParam(defaultValue = "1") int minServices, @RequestParam(defaultValue = "10") int limit) {
		return ApiResponse.ok(discovery.popularTags(category, minServices, limit));
	}

	/**
	 * 랜덤 발견. exclude는 이 브라우저 세션에서 최근 발견한 서비스 id(최근 것부터), mobile=true면 모바일 지원 서비스만 뽑는다.
	 * 조회 기록이나 이용하기 집계를 남기지 않는다.
	 */
	@GetMapping("/random")
	@Operation(operationId = "ServiceDiscovery_random",
		summary = "랜덤 서비스 발견",
		description = "로그인 없이 호출할 수 있다. 공개·운영 중인 서비스를 무작위로 반환한다. exclude에는 최근 발견한 서비스 ID를 전달하고 mobile=true이면 모바일 지원 대상으로 제한한다. 이 요청 자체는 조회·실행 집계를 남기지 않는다.")
	public ApiResponse<RandomResult> random(@RequestParam(required = false) List<String> category,
			@RequestParam(defaultValue = "false") boolean mobile, @RequestParam(required = false) List<Long> exclude) {
		return ApiResponse.ok(discovery.random(category, mobile, exclude));
	}

	/** 유사 서비스(최대 6개). 부족하면 채우지 않는다. */
	@GetMapping("/{id}/similar")
	@Operation(operationId = "ServiceDiscovery_similar",
		summary = "유사 서비스 추천",
		description = "로그인 없이 호출할 수 있다. 대상과 유사한 공개 서비스를 최대 6개 반환한다. 후보가 부족하면 다른 서비스로 채우지 않는다.")
	public ApiResponse<List<ServiceResponse>> similar(@PathVariable long id) {
		return ApiResponse.ok(discovery.similar(id));
	}

}
