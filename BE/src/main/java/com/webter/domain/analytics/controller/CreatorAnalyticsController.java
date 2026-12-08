package com.webter.domain.analytics.controller;

import com.webter.domain.analytics.service.CreatorDashboardService;
import com.webter.domain.analytics.service.CreatorReportService;
import com.webter.domain.analytics.service.LaunchPerformanceService;
import com.webter.domain.analytics.service.PeriodComparisonService;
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
 * 개인 성과 분석 대시보드·분석 리포트(P1-4). 로그인 회원 본인의 개인 소유 서비스·컬렉션과 본인 프로필(scope=profile)만 대상이며 팀 소유 자산은 열람할 수 없다.
 * 현재는 모두 무료이며 결제·구독에 따른 접근 제한은 없다.
 */
@Tag(name = "성과 분석", description = "성과 분석 관련 API")
@RestController
@RequestMapping("/api/creator-analytics")
@RequiredArgsConstructor
public class CreatorAnalyticsController {

	private final CreatorDashboardService dashboards;
	private final CreatorReportService reports;
	private final PeriodComparisonService comparisons;
	private final LaunchPerformanceService launches;
	private final com.webter.domain.wallet.service.ReportAccess access;

	@GetMapping("/targets")
	@Operation(operationId = "CreatorAnalytics_targets",
		summary = "내 분석 대상 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 로그인한 제작자 본인이 분석할 수 있는 개인 서비스·컬렉션·본인 프로필 대상을 조회한다. 팀 분석은 제공하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CreatorDashboardService.Targets> targets(@AuthenticationPrincipal SessionPrincipal principal) {
		return ApiResponse.ok(dashboards.targets(member(principal)));
	}

	/** scope=services(기본, serviceIds 비우면 개인 소유 서비스 전체), scope=collection(collectionId) 또는 scope=profile(본인 프로필, profileId는 본인 것만). 기간 기본은 최근 30일. */
	@GetMapping("/dashboard")
	@Operation(operationId = "CreatorAnalytics_dashboard",
		summary = "성과 분석 대시보드 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. scope=services·collection·profile로 조회한다. 서비스는 serviceIds, 컬렉션은 collectionId로 선택하며 기간 기본값은 최근 30일이다. 비교 대상은 직전 동일 길이 기간이며 두 기간을 직접 고르는 비교는 /api/creator-analytics/compare를 쓴다. 미수집과 실제 0건을 응답 상태로 구분한다. 서비스 범위의 sources에는 유입 경로별 rows(category 포함)와 일반 검색·AI 검색·SNS·내부 화면·직접 방문·출처 미확인 분류별 groups가 있다. Referrer와 허용 파라미터로 확인되지 않은 유입은 AI 검색으로 분류하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CreatorDashboardService.Dashboard> dashboard(@RequestParam(defaultValue = "services") String scope,
			@RequestParam(required = false) List<Long> serviceIds, @RequestParam(required = false) Long collectionId,
			@RequestParam(required = false) String profileId, @RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to, @AuthenticationPrincipal SessionPrincipal principal) {
		UUID viewer = member(principal);
		access.requireAnalysis(viewer);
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

	/** 두 기간 직접 선택 비교. baseFrom·baseTo가 없으면 직전 동일 길이 기간과 비교한다. */
	@GetMapping("/compare")
	@Operation(operationId = "CreatorAnalytics_compare",
		summary = "성과 분석 기간 비교 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인 개인 서비스(scope=services, serviceIds를 비우면 개인 서비스 전체)나 개인 컬렉션(scope=collection, collectionId)의 성과를 두 기간으로 비교한다. 개인 프로필과 팀 소유 자산에는 쓸 수 없다. "
				+ "from·to는 현재 기간(B, 기본 최근 30일), baseFrom·baseTo는 기준 기간(A)이며 둘 다 있어야 한다(없으면 직전 동일 길이). 한 기간은 최대 366일이고 종료일이 오늘(KST) 이후이면 진행 중인 기간으로 보고 오늘까지만 집계한다. "
				+ "equalDays=true이면 두 기간을 짧은 쪽 일수에 맞춰 시작일부터 자른다. trendMonths(1~24, 기본 12)는 월별 추이 개월 수다. 분당 호출 한도가 있다. "
				+ "응답: dashboard는 기존 대시보드(current=기간 B, previous=기간 A)이고, compare.base·compare.current는 요청 범위(requestedFrom·requestedTo)와 실제 집계 범위(from·to·days), 진행 중 여부(inProgress), 동일 일수로 잘렸는지(trimmedForEqualDays)를 담는다. "
				+ "rows는 지표별 값(cur=B, prev=A), 일평균(curAvg·prevAvg), 값 종류(curKind·prevKind: VALUE 실제 값(0 포함)·NOT_COLLECTED 미수집·OUT_OF_RETENTION 보관 범위 밖·UNAVAILABLE 계산 불가·ZERO_DENOMINATOR 분모 0), 변화(changeKind: COMPUTED면 changePct, POINTS면 changePoints(%p), BASE_ZERO 기준값 0·NOT_COMPARABLE 값 없음이면 변화율을 계산하지 않음)다. "
				+ "순방문자는 각 기간의 실제 모집단에서 중복 제거하고 전환율은 각 기간의 분자·분모로 계산한다. compare.monthly는 월별 전체 성과 추이(values의 각 값은 status·value·reason)이고, compare.insights는 규칙 기반 인사이트다: items의 observation은 관측 사실, suggestion은 선택적 개선 제안이며 원인을 단정하지 않고, limited는 표본 부족·미수집 등으로 제공하지 않은 규칙(have·need는 표본 건수)이다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<PeriodComparisonService.Comparison> compare(@RequestParam(defaultValue = "services") String scope,
			@RequestParam(required = false) List<Long> serviceIds, @RequestParam(required = false) Long collectionId,
			@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
			@RequestParam(required = false) LocalDate baseFrom, @RequestParam(required = false) LocalDate baseTo,
			@RequestParam(defaultValue = "false") boolean equalDays, @RequestParam(required = false) Integer trendMonths,
			@AuthenticationPrincipal SessionPrincipal principal) {
		access.requireAnalysis(member(principal));
		return ApiResponse.ok(comparisons.compare(member(principal), scope, serviceIds, collectionId, from, to, baseFrom, baseTo,
				equalDays, trendMonths));
	}

	@GetMapping("/launch-performance")
	@Operation(operationId = "CreatorAnalytics_launchPerformance",
		summary = "수요조사 출시 전후 성과 비교",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내가 소통터에서 출시 알림을 보낸 글(최근 20건)과 연결한 서비스의 출시 전후 성과를 보여 준다. days는 7·14·30(기본 30)이며 발송 다음 날부터 N일(오늘까지)을 출시 후 구간으로 쓴다. "
				+ "before는 알림을 보낸 시점에 보존한 집계(투표 참여자 수, 이용 의향 YES·CONDITIONAL·NO 수와 비율, 출시 알림 신청자 수, 공개 의견 수)이며 state가 NOT_RECORDED이면 집계 보존 이전의 발송이라 복원할 수 없어 값이 비어 있다(현재 집계로 대체하지 않는다). notifiedRecipients는 발송 당시 알림 수신 인원이다. "
				+ "after는 기존 유효 지표 묶음(공식 조회·이용하기 클릭, 동의 기반 순방문자, 신규 저장·리뷰)이며 state가 READY일 때만 있다. sentAt은 WEBTER의 알림 발송 기록 시각이며 외부 서비스의 실제 배포 시각이 아니다. 투표자 개인과 실제 이용을 연결하거나 외부 서비스 이용 여부를 추적하지 않는다. 팀 소유 서비스는 상세 분석 보류(TEAM_SERVICE_HELD)다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<LaunchPerformanceService.Result> launchPerformance(@RequestParam(required = false) Integer days,
			@AuthenticationPrincipal SessionPrincipal principal) {
		access.requireAnalysis(member(principal));
		return ApiResponse.ok(launches.list(member(principal), days));
	}

	@GetMapping("/services/{serviceId}/versions")
	@Operation(operationId = "CreatorAnalytics_versions",
		summary = "서비스 버전별 성과 비교",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인 소유 서비스의 버전별 성과를 비교한다. window의 기본값은 14일이다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<CreatorDashboardService.VersionCompare>> versions(@PathVariable long serviceId,
			@RequestParam(defaultValue = "14") int window, @AuthenticationPrincipal SessionPrincipal principal) {
		access.requireAnalysis(member(principal));
		return ApiResponse.ok(dashboards.versions(member(principal), serviceId, window));
	}

	/** PDF·CSV 즉시 생성 다운로드. 파일은 서버에 저장하지 않는다. */
	@GetMapping("/report")
	@Operation(operationId = "CreatorAnalytics_report",
		summary = "분석 리포트 다운로드",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. format=pdf·csv와 대시보드와 같은 대상·기간을 전달한다. baseFrom·baseTo(두 값을 함께)와 equalDays를 주면 /compare와 같은 두 기간 비교 조건이 PDF·CSV 요약, 일평균, 월별 추이, 유입 분류, 규칙 기반 인사이트에 그대로 적용되고, 주지 않으면 직전 동일 길이 비교다. 종료일이 오늘 이후인 진행 중인 기간은 오늘까지만 집계하고 실제 집계 범위를 표시한다. 개인 프로필(scope=profile)에는 두 기간 비교를 적용하지 않는다. 분석 이벤트 기준 비교는 scope=services와 serviceIds 1개에 eventKey(c-{id} 사용자 지정, v-{id} 자동 기록)를 주면 이벤트 이전·이후 7일(당일 제외), otherEventKey까지 주면 두 이벤트 다음 날부터 7일씩 비교하며 선택한 이벤트·구간 정보가 PDF·CSV에 포함된다(이때 from·to·baseFrom·baseTo는 무시). 비교 구간에 서비스 등록 이전·미완료 기간이 있으면 409다. 파일을 즉시 생성해 다운로드하며 서버에 보관하지 않는다. 요청 반복·동시 생성·CSV 행 수는 기존 한도를 따른다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ResponseEntity<byte[]> report(@RequestParam String format, @RequestParam(defaultValue = "services") String scope,
			@RequestParam(required = false) List<Long> serviceIds, @RequestParam(required = false) Long collectionId,
			@RequestParam(required = false) String profileId, @RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to, @RequestParam(required = false) LocalDate baseFrom,
			@RequestParam(required = false) LocalDate baseTo, @RequestParam(defaultValue = "false") boolean equalDays,
			@RequestParam(required = false) String eventKey, @RequestParam(required = false) String otherEventKey,
			@AuthenticationPrincipal SessionPrincipal principal) {
		UUID viewer = member(principal);
		// 테스트 모드의 테스트 계정만 이용권을 확인하고 같은 생성본은 24시간 재사용한다. 그 밖의 회원은 기존처럼 무료로 즉시 생성한다.
		String genKey = String.join("|", scope, String.valueOf(serviceIds == null ? List.of() : serviceIds.stream().sorted().toList()),
				String.valueOf(collectionId), String.valueOf(profileId), String.valueOf(from), String.valueOf(to), String.valueOf(baseFrom),
				String.valueOf(baseTo), String.valueOf(equalDays), String.valueOf(eventKey), String.valueOf(otherEventKey));
		var report = access.report(viewer, genKey, format, f -> reports.build(viewer, f, scope, serviceIds, collectionId, profileId, from,
				to, baseFrom, baseTo, equalDays, eventKey, otherEventKey));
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
