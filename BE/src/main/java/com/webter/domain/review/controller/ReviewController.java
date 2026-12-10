package com.webter.domain.review.controller;

import com.webter.global.validation.Clean;
import static com.webter.domain.reaction.service.ServiceInteractionAccess.viewerId;

import com.webter.domain.reaction.dto.CursorPage;
import com.webter.domain.review.dto.ReviewInput;
import com.webter.domain.review.dto.ReviewRatingFilter;
import com.webter.domain.review.dto.ReviewSort;
import com.webter.domain.review.dto.ReviewView.Votes;
import com.webter.domain.review.dto.ReviewView;
import com.webter.domain.review.entity.ReviewRating;
import com.webter.domain.review.entity.VoteType;
import com.webter.domain.review.service.ReviewService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "리뷰·평가", description = "리뷰·평가 관련 API")
@RestController
@RequestMapping("/api/services/{serviceId}")
@RequiredArgsConstructor
public class ReviewController {

	private final ReviewService reviews;

	@GetMapping("/reviews")
	@Operation(operationId = "Review_list",
		summary = "서비스 리뷰 목록 조회",
		description = "로그인 없이 호출할 수 있다. 정렬 조건·평가 필터(rating: ALL 기본·RECOMMEND·NOT_RECOMMEND)와 cursor로 리뷰를 조회한다. 필터는 전체 리뷰에 적용한 뒤 정렬한다. 다음 페이지는 응답의 커서를 사용하고 limit의 기본값은 20이다.")
	public ApiResponse<CursorPage<ReviewView>> list(@PathVariable long serviceId,
			@RequestParam(defaultValue = "RECOMMENDED") ReviewSort sort,
			@RequestParam(defaultValue = "ALL") ReviewRatingFilter rating, @RequestParam(required = false) String cursor,
			@RequestParam(defaultValue = "20") int limit, @AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reviews.list(serviceId, viewerId(member), sort, rating, cursor, limit));
	}

	@GetMapping("/reviews/{reviewId}")
	@Operation(operationId = "Review_get",
		summary = "리뷰 한 건 조회",
		description = "로그인 없이 호출할 수 있다. 목록 페이지 밖의 리뷰로 이동할 때 쓴다. 공개된 본문 리뷰만 조회되고 그 밖에는 404다.")
	public ApiResponse<ReviewView> get(@PathVariable long serviceId, @PathVariable long reviewId,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reviews.one(serviceId, reviewId, viewerId(member)));
	}

	@GetMapping("/reviews/me")
	@Operation(operationId = "Review_mine",
		summary = "해당 서비스의 내 리뷰 조회",
		description = "로그인 없이 호출할 수 있다. 해당 서비스의 내 리뷰를 조회한다.")
	public ApiResponse<ReviewView> mine(@PathVariable long serviceId, @AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reviews.mine(serviceId, viewerId(member)));
	}

	@PostMapping("/reviews")
	@Operation(operationId = "Review_create",
		summary = "회원 리뷰 작성",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 로그인한 회원이 서비스 리뷰를 작성한다. 평가와 리뷰 본문은 요청 Schema를 따른다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ReviewView> create(@PathVariable long serviceId, @Valid @RequestBody ReviewInput input,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reviews.create(serviceId, viewerId(member), input));
	}

	@PostMapping("/reviews/guest")
	@Operation(operationId = "Review_createGuest",
		summary = "비회원 리뷰 작성",
		description = "로그인 없이 호출할 수 있다. 비로그인 상태에서만 작성할 수 있는 비회원 리뷰다. 로그인 회원은 회원 리뷰 API를 사용한다. CSRF 토큰은 비회원도 필요하다.")
	public ApiResponse<ReviewView> createGuest(@PathVariable long serviceId, @Valid @RequestBody ReviewInput input,
			HttpServletRequest request) {
		return ApiResponse.ok(reviews.createGuest(serviceId, request.getRemoteAddr(), input));
	}

	@PatchMapping("/reviews/{reviewId}")
	@Operation(operationId = "Review_update",
		summary = "내 리뷰 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인이 작성한 서비스 리뷰의 내용을 수정한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ReviewView> update(@PathVariable long serviceId, @PathVariable long reviewId,
			@Valid @RequestBody ReviewInput input, @AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reviews.update(serviceId, reviewId, viewerId(member), input));
	}

	@DeleteMapping("/reviews/{reviewId}")
	@Operation(operationId = "Review_delete",
		summary = "내 리뷰 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인이 작성한 서비스 리뷰를 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(@PathVariable long serviceId, @PathVariable long reviewId,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		reviews.delete(serviceId, reviewId, viewerId(member));
		return ApiResponse.ok();
	}

	@PutMapping("/rating")
	@Operation(operationId = "Review_putRating",
		summary = "서비스 추천·비추천 등록",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. rate에 추천 또는 비추천 enum 값을 보내 본인의 평가를 설정한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ReviewView> putRating(@PathVariable long serviceId, @Valid @RequestBody RatingInput input,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reviews.putRating(serviceId, viewerId(member), input.rate()));
	}

	@DeleteMapping("/rating")
	@Operation(operationId = "Review_deleteRating",
		summary = "서비스 추천·비추천 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 서비스 추천·비추천을 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> deleteRating(@PathVariable long serviceId, @AuthenticationPrincipal SessionPrincipal.Member member) {
		reviews.deleteRating(serviceId, viewerId(member));
		return ApiResponse.ok();
	}

	@PutMapping("/reviews/{reviewId}/vote")
	@Operation(operationId = "Review_vote",
		summary = "리뷰 도움 평가 등록·변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. vote에 UP(도움돼요) 또는 DOWN(도움 안 돼요)을 보내 리뷰 도움 평가를 설정한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Votes> vote(@PathVariable long serviceId, @PathVariable long reviewId,
			@Valid @RequestBody VoteInput input, @AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reviews.setVote(serviceId, reviewId, viewerId(member), input.vote()));
	}

	@DeleteMapping("/reviews/{reviewId}/vote")
	@Operation(operationId = "Review_unvote",
		summary = "리뷰 도움 평가 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 리뷰 평가를 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Votes> unvote(@PathVariable long serviceId, @PathVariable long reviewId,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reviews.setVote(serviceId, reviewId, viewerId(member), null));
	}

	@PutMapping("/reviews/{reviewId}/reply")
	@Operation(operationId = "Review_reply",
		summary = "제작자 리뷰 답변 등록·수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 해당 서비스 제작 권한을 확인해 리뷰 답변을 등록하거나를 수정한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ReviewView> reply(@PathVariable long serviceId, @PathVariable long reviewId,
			@Valid @RequestBody ReplyInput input, @AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reviews.setReply(serviceId, reviewId, viewerId(member), input.text()));
	}

	@DeleteMapping("/reviews/{reviewId}/reply")
	@Operation(operationId = "Review_deleteReply",
		summary = "제작자 리뷰 답변 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 제작자 리뷰 답변을 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ReviewView> deleteReply(@PathVariable long serviceId, @PathVariable long reviewId,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reviews.setReply(serviceId, reviewId, viewerId(member), null));
	}

	public record RatingInput(@NotNull ReviewRating rate) {
	}

	public record VoteInput(@NotNull VoteType vote) {
	}

	public record ReplyInput(@NotNull @Clean String text) {
	}

}
