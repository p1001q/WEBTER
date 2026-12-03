package com.webter.domain.analytics.controller;

import com.webter.domain.analytics.service.CreatorDashboardService;
import com.webter.domain.analytics.service.CreatorReportService;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "제작자 분석", description = "제작자 분석 관련 API")
@RestController
@RequestMapping("/api/creator-analytics")
@RequiredArgsConstructor
public class CreatorAnalyticsController {

	private final CreatorDashboardService dashboards;
	private final CreatorReportService reports;

	@GetMapping("/targets")
	@Operation(operationId = "CreatorAnalytics_targets",
		summary = "내 분석 대상 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 로그인한 제작자 본인이 분석할 수 있는 개인 서비스·모음터·본인 프로필 대상을 조회한다. 팀 분석은 제공하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CreatorDashboardService.Targets> targets(@AuthenticationPrincipal SessionPrincipal principal) {
		return ApiResponse.ok(dashboards.targets(member(principal)));
	}

	/** scope=services(기본, serviceIds 비우면 개인 소유 서비스 전체), scope=collection(collectionId) 또는 scope=profile(본인 프로필, profileId는 본인 것만). 기간 기본은 최근 30일. */
	@GetMapping("/dashboard")
	@Operation(operationId = "CreatorAnalytics_dashboard",
		summary = "제작자 분석 대시보드 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. scope=services·collection·profile로 조회한다. 서비스는 serviceIds, 모음터는 collectionId로 선택하며 기간 기본값은 최근 30일이다. 미수집과 실제 0건을 응답 상태로 구분한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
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
	@Operation(operationId = "CreatorAnalytics_versions",
		summary = "서비스 버전별 성과 비교",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인 소유 서비스의 버전별 성과를 비교한다. window의 기본값은 14일이다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<CreatorDashboardService.VersionCompare>> versions(@PathVariable long serviceId,
			@RequestParam(defaultValue = "14") int window, @AuthenticationPrincipal SessionPrincipal principal) {
		return ApiResponse.ok(dashboards.versions(member(principal), serviceId, window));
	}

	/** PDF·CSV 즉시 생성 다운로드. 파일은 서버에 저장하지 않는다. */
	@GetMapping("/report")
	@Operation(operationId = "CreatorAnalytics_report",
		summary = "분석 리포트 다운로드",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. format=pdf·csv와 대시보드와 같은 대상·기간을 전달한다. 파일을 즉시 생성해 다운로드하며 서버에 보관하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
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
