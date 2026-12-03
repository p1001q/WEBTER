package com.webter.domain.seo.controller;

import com.webter.domain.seo.dto.SitemapDtos.Counts;
import com.webter.domain.seo.dto.SitemapDtos.Page;
import com.webter.domain.seo.service.SitemapService;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 검색엔진 사이트맵용 공개 경량 목록. 로그인 없이 호출하며 공개 대상의 식별자와 수정 시각만 준다. */
@Tag(name = "SEO", description = "검색 노출(사이트맵) 관련 API")
@RestController
@RequestMapping("/api/seo/sitemap")
@RequiredArgsConstructor
public class SitemapController {

	private final SitemapService sitemap;

	@GetMapping("/counts")
	@Operation(operationId = "Sitemap_counts",
		summary = "사이트맵 대상 수",
		description = "로그인 없이 호출할 수 있다. 서비스·모음터·팀·회원별 공개 대상 수를 준다.")
	public ApiResponse<Counts> counts() {
		return ApiResponse.ok(sitemap.counts());
	}

	@GetMapping("/{kind}")
	@Operation(operationId = "Sitemap_list",
		summary = "사이트맵 대상 목록",
		description = "로그인 없이 호출할 수 있다. kind는 services·collections·teams·users이다. 공개 상태인 대상(운영 중지 서비스 포함)의 id와 수정 시각을 id 오름차순으로 주며, after에 이전 응답의 nextCursor를 넘겨 이어 받는다. size는 1~5000이고 기본 1000이다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
			description = "kind가 지원하지 않는 값이거나 size·after 형식이 올바르지 않음")
	public ApiResponse<Page> list(@PathVariable String kind, @RequestParam(required = false) String after,
			@RequestParam(required = false) Integer size) {
		return ApiResponse.ok(switch (kind) {
			case "services" -> sitemap.services(after, size);
			case "collections" -> sitemap.collections(after, size);
			case "teams" -> sitemap.teams(after, size);
			case "users" -> sitemap.users(after, size);
			default -> throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		});
	}

}
