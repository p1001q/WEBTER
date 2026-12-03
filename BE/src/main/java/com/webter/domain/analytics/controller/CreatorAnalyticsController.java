package com.webter.domain.analytics.controller;

import com.webter.domain.analytics.service.CreatorDashboardService;
import com.webter.domain.analytics.service.CreatorReportService;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 개인 제작자 분석 대시보드·리포트(P1-4). 로그인 회원 본인의 개인 소유 서비스·모음터와 본인 프로필(scope=profile)만 대상이며 팀 소유 자산은 열람할 수 없다.
 * 현재는 모두 무료이며 결제·구독에 따른 접근 제한은 없다.
 */
@RestController
@RequestMapping("/api/creator-analytics")
@RequiredArgsConstructor
public class CreatorAnalyticsController {

	private final CreatorDashboardService dashboards;
	private final CreatorReportService reports;

	@GetMapping("/targets")
	public ApiResponse<CreatorDashboardService.Targets> targets(@AuthenticationPrincipal SessionPrincipal principal) {
		return ApiResponse.ok(dashboards.targets(member(principal)));
	}

	/** scope=services(기본, serviceIds 비우면 개인 소유 서비스 전체), scope=collection(collectionId) 또는 scope=profile(본인 프로필, profileId는 본인 것만). 기간 기본은 최근 30일. */
	@GetMapping("/dashboard")
	public ApiResponse<CreatorDashboardService.Dashboard> dashboard(@RequestParam(defaultValue = "services") String scope,
			@RequestParam(required = false) List<Long> serviceIds, @RequestParam(required = false) Long collectionId,
			@RequestParam(required = false) String profileId, @RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to, @AuthenticationPrincipal SessionPrincipal principal) {
		UUID viewer = member(principal);
		if ("profile".equalsIgnoreCase(scope)) {
			return ApiResponse.ok(dashboards.profile(viewer, profileId, from, to));
		}
		if ("collection".equalsIgnoreCase(scope)) {
			if (collectionId == null) {
				throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
			}
			return ApiResponse.ok(dashboards.collection(viewer, collectionId, from, to));
		}
		return ApiResponse.ok(dashboards.services(viewer, serviceIds, from, to));
	}

	@GetMapping("/services/{serviceId}/versions")
	public ApiResponse<List<CreatorDashboardService.VersionCompare>> versions(@PathVariable long serviceId,
			@RequestParam(defaultValue = "14") int window, @AuthenticationPrincipal SessionPrincipal principal) {
		return ApiResponse.ok(dashboards.versions(member(principal), serviceId, window));
	}

	/** PDF·CSV 즉시 생성 다운로드. 파일은 서버에 저장하지 않는다. */
	@GetMapping("/report")
	public ResponseEntity<byte[]> report(@RequestParam String format, @RequestParam(defaultValue = "services") String scope,
			@RequestParam(required = false) List<Long> serviceIds, @RequestParam(required = false) Long collectionId,
			@RequestParam(required = false) String profileId, @RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to, @AuthenticationPrincipal SessionPrincipal principal) {
		var report = reports.build(member(principal), format, scope, serviceIds, collectionId, profileId, from, to);
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(report.filename()).build().toString())
			.header("X-Content-Type-Options", "nosniff")
			.cacheControl(CacheControl.noStore())
			.contentType(MediaType.parseMediaType(report.contentType()))
			.body(report.bytes());
	}

	private static UUID member(SessionPrincipal principal) {
		if (!(principal instanceof SessionPrincipal.Member m)) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		return m.userId();
	}

}
