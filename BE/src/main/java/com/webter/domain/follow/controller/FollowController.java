package com.webter.domain.follow.controller;

import com.webter.domain.follow.dto.FollowProfile;
import com.webter.domain.follow.dto.FollowSummary;
import com.webter.domain.follow.service.FollowService;
import com.webter.domain.reaction.dto.CursorPage;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 제작자 팔로우. 팔로우·해제는 가입을 완료한 회원만 하고, 팔로워·팔로잉 목록과 인원은 로그인 없이 볼 수 있다.
 * 변경 요청의 응답에는 갱신된 인원을 담는다.
 */
@Tag(name = "팔로우", description = "팔로우 관련 API")
@RestController
@RequiredArgsConstructor
public class FollowController {

	private final FollowService follows;

	@PostMapping("/api/users/{userId}/follow")
	@Operation(operationId = "Follow_followUser",
		summary = "회원 팔로우",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 회원을 팔로우한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<FollowSummary> followUser(@PathVariable UUID userId, Authentication authentication) {
		UUID me = CurrentViewer.require(authentication);
		follows.followUser(me, userId);
		return ApiResponse.ok(follows.userSummary(userId, me));
	}

	@DeleteMapping("/api/users/{userId}/follow")
	@Operation(operationId = "Follow_unfollowUser",
		summary = "회원 팔로우 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 회원 팔로우를 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<FollowSummary> unfollowUser(@PathVariable UUID userId, Authentication authentication) {
		UUID me = CurrentViewer.require(authentication);
		follows.unfollowUser(me, userId);
		return ApiResponse.ok(follows.userSummary(userId, me));
	}

	@GetMapping("/api/users/{userId}/follow-summary")
	@Operation(operationId = "Follow_userSummary",
		summary = "회원 팔로우 현황 조회",
		description = "로그인 없이 호출할 수 있다. 회원 팔로우 현황을 조회한다.")
	public ApiResponse<FollowSummary> userSummary(@PathVariable UUID userId, Authentication authentication) {
		return ApiResponse.ok(follows.userSummary(userId, CurrentViewer.id(authentication)));
	}

	@GetMapping("/api/users/{userId}/followers")
	@Operation(operationId = "Follow_userFollowers",
		summary = "회원 팔로워 목록 조회",
		description = "로그인 없이 호출할 수 있다. 회원 팔로워 목록을 조회한다.")
	public ApiResponse<CursorPage<FollowProfile>> userFollowers(@PathVariable UUID userId,
			@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(follows.userFollowers(userId, cursor, limit));
	}

	@GetMapping("/api/users/{userId}/following")
	@Operation(operationId = "Follow_following",
		summary = "회원 팔로잉 목록 조회",
		description = "로그인 없이 호출할 수 있다. 회원 팔로잉 목록을 조회한다.")
	public ApiResponse<CursorPage<FollowProfile>> following(@PathVariable UUID userId,
			@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(follows.following(userId, cursor, limit));
	}

	@PostMapping("/api/teams/{teamId}/follow")
	@Operation(operationId = "Follow_followTeam",
		summary = "팀 팔로우",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀을 팔로우한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<FollowSummary> followTeam(@PathVariable long teamId, Authentication authentication) {
		UUID me = CurrentViewer.require(authentication);
		follows.followTeam(me, teamId);
		return ApiResponse.ok(follows.teamSummary(teamId, me));
	}

	@DeleteMapping("/api/teams/{teamId}/follow")
	@Operation(operationId = "Follow_unfollowTeam",
		summary = "팀 팔로우 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀 팔로우를 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<FollowSummary> unfollowTeam(@PathVariable long teamId, Authentication authentication) {
		UUID me = CurrentViewer.require(authentication);
		follows.unfollowTeam(me, teamId);
		return ApiResponse.ok(follows.teamSummary(teamId, me));
	}

	@GetMapping("/api/teams/{teamId}/follow-summary")
	@Operation(operationId = "Follow_teamSummary",
		summary = "팀 팔로우 현황 조회",
		description = "로그인 없이 호출할 수 있다. 팀 팔로우 현황을 조회한다.")
	public ApiResponse<FollowSummary> teamSummary(@PathVariable long teamId, Authentication authentication) {
		return ApiResponse.ok(follows.teamSummary(teamId, CurrentViewer.id(authentication)));
	}

	@GetMapping("/api/teams/{teamId}/followers")
	@Operation(operationId = "Follow_teamFollowers",
		summary = "팀 팔로워 목록 조회",
		description = "로그인 없이 호출할 수 있다. 팀 팔로워 목록을 조회한다.")
	public ApiResponse<CursorPage<FollowProfile>> teamFollowers(@PathVariable long teamId,
			@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(follows.teamFollowers(teamId, cursor, limit));
	}

}
