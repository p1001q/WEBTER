package com.webter.domain.follow.controller;

import com.webter.domain.follow.dto.FollowProfile;
import com.webter.domain.follow.dto.FollowSummary;
import com.webter.domain.follow.service.FollowService;
import com.webter.domain.reaction.dto.CursorPage;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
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
@RestController
@RequiredArgsConstructor
public class FollowController {

	private final FollowService follows;

	@PostMapping("/api/users/{userId}/follow")
	public ApiResponse<FollowSummary> followUser(@PathVariable UUID userId, Authentication authentication) {
		UUID me = CurrentViewer.require(authentication);
		follows.followUser(me, userId);
		return ApiResponse.ok(follows.userSummary(userId, me));
	}

	@DeleteMapping("/api/users/{userId}/follow")
	public ApiResponse<FollowSummary> unfollowUser(@PathVariable UUID userId, Authentication authentication) {
		UUID me = CurrentViewer.require(authentication);
		follows.unfollowUser(me, userId);
		return ApiResponse.ok(follows.userSummary(userId, me));
	}

	@GetMapping("/api/users/{userId}/follow-summary")
	public ApiResponse<FollowSummary> userSummary(@PathVariable UUID userId, Authentication authentication) {
		return ApiResponse.ok(follows.userSummary(userId, CurrentViewer.id(authentication)));
	}

	@GetMapping("/api/users/{userId}/followers")
	public ApiResponse<CursorPage<FollowProfile>> userFollowers(@PathVariable UUID userId,
			@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(follows.userFollowers(userId, cursor, limit));
	}

	@GetMapping("/api/users/{userId}/following")
	public ApiResponse<CursorPage<FollowProfile>> following(@PathVariable UUID userId,
			@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(follows.following(userId, cursor, limit));
	}

	@PostMapping("/api/teams/{teamId}/follow")
	public ApiResponse<FollowSummary> followTeam(@PathVariable long teamId, Authentication authentication) {
		UUID me = CurrentViewer.require(authentication);
		follows.followTeam(me, teamId);
		return ApiResponse.ok(follows.teamSummary(teamId, me));
	}

	@DeleteMapping("/api/teams/{teamId}/follow")
	public ApiResponse<FollowSummary> unfollowTeam(@PathVariable long teamId, Authentication authentication) {
		UUID me = CurrentViewer.require(authentication);
		follows.unfollowTeam(me, teamId);
		return ApiResponse.ok(follows.teamSummary(teamId, me));
	}

	@GetMapping("/api/teams/{teamId}/follow-summary")
	public ApiResponse<FollowSummary> teamSummary(@PathVariable long teamId, Authentication authentication) {
		return ApiResponse.ok(follows.teamSummary(teamId, CurrentViewer.id(authentication)));
	}

	@GetMapping("/api/teams/{teamId}/followers")
	public ApiResponse<CursorPage<FollowProfile>> teamFollowers(@PathVariable long teamId,
			@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(follows.teamFollowers(teamId, cursor, limit));
	}

}
