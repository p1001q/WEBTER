package com.webter.domain.user.controller;

import com.webter.domain.comment.dto.CommentView;
import com.webter.domain.comment.service.CommentService;
import com.webter.domain.review.dto.ReviewView;
import com.webter.domain.review.service.ReviewService;
import com.webter.domain.user.dto.MyRatingResponse;
import com.webter.domain.user.dto.SavedServiceResponse;
import com.webter.domain.user.dto.UserProfileResponse;
import com.webter.domain.user.service.UserActivityService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 제작자 프로필(공개)과 마이페이지의 저장한 서비스·내 리뷰·내 댓글(본인). */
@Tag(name = "회원 활동", description = "회원 활동 관련 API")
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserActivityController {

	private final UserActivityService activity;

	private final ReviewService reviews;

	private final CommentService comments;

	@GetMapping("/{id}")
	@Operation(operationId = "UserActivity_profile",
		summary = "회원 공개 프로필 조회",
		description = "로그인 없이 호출할 수 있다. 회원 공개 프로필을 조회한다.")
	public ApiResponse<UserProfileResponse> profile(@PathVariable UUID id) {
		return ApiResponse.ok(activity.profile(id));
	}

	/** 내가 좋아요한 서비스의 id(좋아요 시각 오름차순). */
	@GetMapping("/me/liked")
	@Operation(operationId = "UserActivity_liked",
		summary = "내가 좋아요한 서비스 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내가 좋아요한 서비스 ID 목록을 좋아요 시각 오름차순으로 반환한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<String>> liked(@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(activity.liked(member.userId()));
	}

	@GetMapping("/me/saved")
	@Operation(operationId = "UserActivity_saved",
		summary = "내가 저장한 서비스 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내가 저장한 서비스를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<SavedServiceResponse>> saved(@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(activity.saved(member.userId()));
	}

	/** 내가 남긴 서비스 추천·비추천(목록 카드의 내 평가 표시용). */
	@GetMapping("/me/ratings")
	@Operation(operationId = "UserActivity_ratings",
		summary = "내 서비스 평가 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내가 남긴 서비스 추천·비추천(목록 카드의 내 평가 표시용).",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<MyRatingResponse>> ratings(@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(activity.ratings(member.userId()));
	}

	/** 내가 쓴 리뷰(최근 순). limit은 1~100이고 기본 100이다. */
	@GetMapping("/me/reviews")
	@Operation(operationId = "UserActivity_myReviews",
		summary = "내가 작성한 리뷰 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내가 작성한 리뷰를 최근순으로 조회한다. limit은 1~100이며 기본값은 100이다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<ReviewView>> myReviews(@AuthenticationPrincipal SessionPrincipal.Member member,
			@RequestParam(defaultValue = "100") int limit) {
		return ApiResponse.ok(reviews.myReviews(member.userId(), limit));
	}

	/** 내가 쓴 댓글·답글(최근 순). limit은 1~100이고 기본 100이다. */
	@GetMapping("/me/comments")
	@Operation(operationId = "UserActivity_myComments",
		summary = "내가 작성한 댓글·답글 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내가 작성한 댓글과 답글을 최근순으로 조회한다. limit은 1~100이며 기본값은 100이다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<CommentView>> myComments(@AuthenticationPrincipal SessionPrincipal.Member member,
			@RequestParam(defaultValue = "100") int limit) {
		return ApiResponse.ok(comments.myComments(member.userId(), limit));
	}

}
