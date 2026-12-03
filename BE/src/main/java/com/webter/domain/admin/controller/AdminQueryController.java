package com.webter.domain.admin.controller;

import com.webter.domain.admin.dto.AdminView.AssetRef;
import com.webter.domain.admin.dto.AdminView.CollectionDetail;
import com.webter.domain.admin.dto.AdminView.CollectionRow;
import com.webter.domain.admin.dto.AdminView.CommunitySettings;
import com.webter.domain.admin.dto.AdminView.Dashboard;
import com.webter.domain.admin.dto.AdminView.LaunchResult;
import com.webter.domain.admin.dto.AdminView.MemberDetail;
import com.webter.domain.admin.dto.AdminView.MemberRow;
import com.webter.domain.admin.dto.AdminView.OpinionRow;
import com.webter.domain.admin.dto.AdminView.PostInsights;
import com.webter.domain.admin.dto.AdminView.PostRow;
import com.webter.domain.admin.dto.AdminView.ServiceRow;
import com.webter.domain.admin.dto.AdminView.TagCount;
import com.webter.domain.admin.dto.AdminView.Taxonomy;
import com.webter.domain.admin.dto.AdminView.TeamDetail;
import com.webter.domain.admin.dto.AdminView.TeamRow;
import com.webter.domain.admin.service.AdminCommunityQueryService;
import com.webter.domain.admin.service.AdminDirectoryService;
import com.webter.domain.admin.service.AdminHistoryService;
import com.webter.domain.admin.service.AdminOverviewService;
import com.webter.domain.report.dto.ModerationView.Action;
import com.webter.domain.report.dto.ModerationView.Page;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 운영진 대시보드·회원·자산·소통터·카테고리·조치 이력 조회 API(읽기 전용). 모든 /api/admin/** 요청은 AdminAccessInterceptor가 서버의
 * 현재 운영진 권한으로 먼저 걸러내고, 각 서비스가 한 번 더 확인한다. 쓰기 조치는 기존 신고 조치·소통터 운영 API를 쓴다.
 */
@Tag(name = "운영진 조회", description = "운영진 조회 관련 API")
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminQueryController {

	private final AdminOverviewService overview;

	private final AdminDirectoryService directory;

	private final AdminCommunityQueryService community;

	private final AdminHistoryService history;

	@GetMapping("/dashboard")
	@Operation(operationId = "AdminQuery_dashboard",
		summary = "운영 대시보드 조회",
		description = "운영진 전용. range에 따른 운영 현황과 처리할 항목을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Dashboard> dashboard(Authentication auth, @RequestParam(required = false) String range) {
		return ApiResponse.ok(overview.dashboard(CurrentViewer.id(auth), range));
	}

	@GetMapping("/members")
	@Operation(operationId = "AdminQuery_members",
		summary = "회원 목록 검색",
		description = "운영진 전용. 회원 목록을 검색한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<MemberRow>> members(Authentication auth, @RequestParam(required = false) String q,
			@RequestParam(required = false) String status,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(directory.members(CurrentViewer.id(auth), q, status, from, to, page));
	}

	@GetMapping("/members/{id}")
	@Operation(operationId = "AdminQuery_member",
		summary = "회원 상세 조회",
		description = "운영진 전용. 회원 상세를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<MemberDetail> member(Authentication auth, @PathVariable UUID id) {
		return ApiResponse.ok(directory.member(CurrentViewer.id(auth), id));
	}

	@GetMapping("/services")
	@Operation(operationId = "AdminQuery_services",
		summary = "서비스 목록 검색",
		description = "운영진 전용. 서비스 목록을 검색한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<ServiceRow>> services(Authentication auth, @RequestParam(required = false) String q,
			@RequestParam(required = false) String visibility, @RequestParam(required = false) String availability,
			@RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(
				directory.services(CurrentViewer.id(auth), q, visibility, availability, categoryId, from, to, page));
	}

	@GetMapping("/teams")
	@Operation(operationId = "AdminQuery_teams",
		summary = "팀 목록 검색",
		description = "운영진 전용. 팀 목록을 검색한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<TeamRow>> teams(Authentication auth, @RequestParam(required = false) String q,
			@RequestParam(required = false) String visibility,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(directory.teams(CurrentViewer.id(auth), q, visibility, from, to, page));
	}

	@GetMapping("/teams/{id}")
	@Operation(operationId = "AdminQuery_team",
		summary = "팀 상세 조회",
		description = "운영진 전용. 팀 상세를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<TeamDetail> team(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(directory.team(CurrentViewer.id(auth), id));
	}

	@GetMapping("/collections")
	@Operation(operationId = "AdminQuery_collections",
		summary = "모음터 목록 검색",
		description = "운영진 전용. 모음터 목록을 검색한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<CollectionRow>> collections(Authentication auth, @RequestParam(required = false) String q,
			@RequestParam(required = false) String visibility, @RequestParam(required = false) String moderation,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(directory.collections(CurrentViewer.id(auth), q, visibility, moderation, from, to, page));
	}

	@GetMapping("/collections/{id}")
	@Operation(operationId = "AdminQuery_collection",
		summary = "모음터 상세 조회",
		description = "운영진 전용. 모음터 상세를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CollectionDetail> collection(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(directory.collection(CurrentViewer.id(auth), id));
	}

	// ---- 소통터(조회) ----

	@GetMapping("/community/posts")
	@Operation(operationId = "AdminQuery_posts",
		summary = "소통터 글 목록 검색",
		description = "운영진 전용. 소통터 글 목록을 검색한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<PostRow>> posts(Authentication auth, @RequestParam(required = false) String board,
			@RequestParam(required = false) String q, @RequestParam(required = false) String visibility,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(community.posts(CurrentViewer.id(auth), board, q, visibility, page));
	}

	@GetMapping("/community/posts/{id}")
	@Operation(operationId = "AdminQuery_post",
		summary = "소통터 글 상세 조회",
		description = "운영진 전용. 소통터 글 상세를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<PostRow> post(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(community.post(CurrentViewer.id(auth), id));
	}

	@GetMapping("/community/posts/{id}/opinions")
	@Operation(operationId = "AdminQuery_opinions",
		summary = "소통터 의견 목록 조회",
		description = "운영진 전용. 소통터 의견 목록을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<OpinionRow>> opinions(Authentication auth, @PathVariable long id,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(community.opinions(CurrentViewer.id(auth), id, page));
	}

	@GetMapping("/community/posts/{id}/insights")
	@Operation(operationId = "AdminQuery_insights",
		summary = "소통터 글 지표 조회",
		description = "운영진 전용. 소통터 글 지표를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<PostInsights> insights(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(community.insights(CurrentViewer.id(auth), id));
	}

	@GetMapping("/community/launches")
	@Operation(operationId = "AdminQuery_launches",
		summary = "출시 알림 이력 조회",
		description = "운영진 전용. 출시 알림 이력을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<LaunchResult>> launches(Authentication auth, @RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(community.launches(CurrentViewer.id(auth), page));
	}

	@GetMapping("/community/settings")
	@Operation(operationId = "AdminQuery_communitySettings",
		summary = "소통터 운영 설정 조회",
		description = "운영진 전용. 소통터 운영 설정을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CommunitySettings> communitySettings(Authentication auth) {
		return ApiResponse.ok(community.settings(CurrentViewer.id(auth)));
	}

	// ---- 카테고리·태그(조회) ----

	@GetMapping("/taxonomy/categories")
	@Operation(operationId = "AdminQuery_categories",
		summary = "카테고리 현황 조회",
		description = "운영진 전용. 카테고리 현황을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Taxonomy> categories(Authentication auth) {
		return ApiResponse.ok(overview.categories(CurrentViewer.id(auth)));
	}

	@GetMapping("/taxonomy/tags")
	@Operation(operationId = "AdminQuery_tags",
		summary = "태그 목록 검색",
		description = "운영진 전용. 태그 목록을 검색한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<TagCount>> tags(Authentication auth, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(overview.tags(CurrentViewer.id(auth), q, page));
	}

	@GetMapping("/taxonomy/tags/{id}/services")
	@Operation(operationId = "AdminQuery_tagServices",
		summary = "태그별 서비스 조회",
		description = "운영진 전용. 태그별 서비스를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<AssetRef>> tagServices(Authentication auth, @PathVariable long id,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(overview.tagServices(CurrentViewer.id(auth), id, page));
	}

	// ---- 조치 이력(읽기 전용) ----

	@GetMapping("/audit-log")
	@Operation(operationId = "AdminQuery_auditLog",
		summary = "운영 조치 이력 조회",
		description = "운영진 전용. 대상 유형·조치 유형·처리자 ID로 운영 조치 이력을 조회한다. 이 경로는 조회만 제공한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<Action>> auditLog(Authentication auth, @RequestParam(required = false) String targetType,
			@RequestParam(required = false) String actionType, @RequestParam(required = false) UUID actorId,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(history.page(CurrentViewer.id(auth), targetType, actionType, actorId, page));
	}

}
