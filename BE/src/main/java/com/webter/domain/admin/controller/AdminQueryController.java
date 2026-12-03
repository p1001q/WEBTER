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
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminQueryController {

	private final AdminOverviewService overview;

	private final AdminDirectoryService directory;

	private final AdminCommunityQueryService community;

	private final AdminHistoryService history;

	@GetMapping("/dashboard")
	public ApiResponse<Dashboard> dashboard(Authentication auth, @RequestParam(required = false) String range) {
		return ApiResponse.ok(overview.dashboard(CurrentViewer.id(auth), range));
	}

	@GetMapping("/members")
	public ApiResponse<Page<MemberRow>> members(Authentication auth, @RequestParam(required = false) String q,
			@RequestParam(required = false) String status,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(directory.members(CurrentViewer.id(auth), q, status, from, to, page));
	}

	@GetMapping("/members/{id}")
	public ApiResponse<MemberDetail> member(Authentication auth, @PathVariable UUID id) {
		return ApiResponse.ok(directory.member(CurrentViewer.id(auth), id));
	}

	@GetMapping("/services")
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
	public ApiResponse<Page<TeamRow>> teams(Authentication auth, @RequestParam(required = false) String q,
			@RequestParam(required = false) String visibility,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(directory.teams(CurrentViewer.id(auth), q, visibility, from, to, page));
	}

	@GetMapping("/teams/{id}")
	public ApiResponse<TeamDetail> team(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(directory.team(CurrentViewer.id(auth), id));
	}

	@GetMapping("/collections")
	public ApiResponse<Page<CollectionRow>> collections(Authentication auth, @RequestParam(required = false) String q,
			@RequestParam(required = false) String visibility, @RequestParam(required = false) String moderation,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(directory.collections(CurrentViewer.id(auth), q, visibility, moderation, from, to, page));
	}

	@GetMapping("/collections/{id}")
	public ApiResponse<CollectionDetail> collection(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(directory.collection(CurrentViewer.id(auth), id));
	}

	// ---- 소통터(조회) ----

	@GetMapping("/community/posts")
	public ApiResponse<Page<PostRow>> posts(Authentication auth, @RequestParam(required = false) String board,
			@RequestParam(required = false) String q, @RequestParam(required = false) String visibility,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(community.posts(CurrentViewer.id(auth), board, q, visibility, page));
	}

	@GetMapping("/community/posts/{id}")
	public ApiResponse<PostRow> post(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(community.post(CurrentViewer.id(auth), id));
	}

	@GetMapping("/community/posts/{id}/opinions")
	public ApiResponse<Page<OpinionRow>> opinions(Authentication auth, @PathVariable long id,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(community.opinions(CurrentViewer.id(auth), id, page));
	}

	@GetMapping("/community/posts/{id}/insights")
	public ApiResponse<PostInsights> insights(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(community.insights(CurrentViewer.id(auth), id));
	}

	@GetMapping("/community/launches")
	public ApiResponse<Page<LaunchResult>> launches(Authentication auth, @RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(community.launches(CurrentViewer.id(auth), page));
	}

	@GetMapping("/community/settings")
	public ApiResponse<CommunitySettings> communitySettings(Authentication auth) {
		return ApiResponse.ok(community.settings(CurrentViewer.id(auth)));
	}

	// ---- 카테고리·태그(조회) ----

	@GetMapping("/taxonomy/categories")
	public ApiResponse<Taxonomy> categories(Authentication auth) {
		return ApiResponse.ok(overview.categories(CurrentViewer.id(auth)));
	}

	@GetMapping("/taxonomy/tags")
	public ApiResponse<Page<TagCount>> tags(Authentication auth, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(overview.tags(CurrentViewer.id(auth), q, page));
	}

	@GetMapping("/taxonomy/tags/{id}/services")
	public ApiResponse<Page<AssetRef>> tagServices(Authentication auth, @PathVariable long id,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(overview.tagServices(CurrentViewer.id(auth), id, page));
	}

	// ---- 조치 이력(읽기 전용) ----

	@GetMapping("/audit-log")
	public ApiResponse<Page<Action>> auditLog(Authentication auth, @RequestParam(required = false) String targetType,
			@RequestParam(required = false) String actionType, @RequestParam(required = false) UUID actorId,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(history.page(CurrentViewer.id(auth), targetType, actionType, actorId, page));
	}

}
