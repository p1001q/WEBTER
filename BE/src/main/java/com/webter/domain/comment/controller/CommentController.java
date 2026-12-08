package com.webter.domain.comment.controller;

import jakarta.validation.Valid;
import static com.webter.domain.reaction.service.ServiceInteractionAccess.viewerId;

import com.webter.domain.comment.dto.CommentInput;
import com.webter.domain.comment.dto.CommentSort;
import com.webter.domain.comment.dto.CommentView;
import com.webter.domain.comment.service.CommentService;
import com.webter.domain.reaction.dto.CursorPage;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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

@Tag(name = "댓글", description = "댓글 관련 API")
@RestController
@RequestMapping("/api/services/{serviceId}/comments")
@RequiredArgsConstructor
public class CommentController {

	private final CommentService comments;

	@GetMapping
	@Operation(operationId = "Comment_list",
		summary = "서비스 댓글·답글 조회",
		description = "로그인 없이 호출할 수 있다. parentId가 없으면 댓글, 있으면 해당 댓글의 답글을 조회한다. sort(OLDEST 기본·LATEST·RECOMMENDED)는 댓글 목록에만 적용되고 서비스의 전체 댓글에 대해 정렬한다. 다음 페이지는 응답 커서를 전달한다.")
	public ApiResponse<CursorPage<CommentView>> list(@PathVariable long serviceId,
			@RequestParam(required = false) Long parentId, @RequestParam(defaultValue = "OLDEST") CommentSort sort,
			@RequestParam(required = false) String cursor,
			@RequestParam(defaultValue = "20") int limit, @AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(comments.list(serviceId, viewerId(member), parentId, sort, cursor, limit));
	}

	@GetMapping("/{commentId}")
	@Operation(operationId = "Comment_get",
		summary = "댓글·답글 한 건 조회",
		description = "로그인 없이 호출할 수 있다. 목록 페이지 밖의 댓글·답글로 이동할 때 쓰며, 답글이면 parent로 원 댓글을 알 수 있다. 공개된 글만 조회되고 그 밖에는 404다.")
	public ApiResponse<CommentView> get(@PathVariable long serviceId, @PathVariable long commentId,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(comments.one(serviceId, commentId, viewerId(member)));
	}

	@PostMapping
	@Operation(operationId = "Comment_create",
		summary = "댓글·답글 작성",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본문과 선택한 parentId로 댓글 또는 답글을 작성한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CommentView> create(@PathVariable long serviceId, @Valid @RequestBody CommentInput input,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(comments.create(serviceId, viewerId(member), input));
	}

	@PatchMapping("/{commentId}")
	@Operation(operationId = "Comment_update",
		summary = "댓글·답글 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인이 작성한 댓글 또는 답글의 내용을 수정한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CommentView> update(@PathVariable long serviceId, @PathVariable long commentId,
			@Valid @RequestBody CommentInput input, @AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(comments.update(serviceId, commentId, viewerId(member), input));
	}

	@DeleteMapping("/{commentId}")
	@Operation(operationId = "Comment_delete",
		summary = "댓글·답글 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인이 작성한 댓글 또는 답글을 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(@PathVariable long serviceId, @PathVariable long commentId,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		comments.delete(serviceId, commentId, viewerId(member));
		return ApiResponse.ok();
	}

	@PutMapping("/{commentId}/reaction")
	@Operation(operationId = "Comment_react",
		summary = "댓글·답글 추천",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인 댓글과 삭제된 댓글에는 할 수 없고, 이미 추천했으면 그대로 둔다. 갱신된 댓글을 돌려준다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CommentView> react(@PathVariable long serviceId, @PathVariable long commentId,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(comments.react(serviceId, commentId, viewerId(member), true));
	}

	@DeleteMapping("/{commentId}/reaction")
	@Operation(operationId = "Comment_unreact",
		summary = "댓글·답글 추천 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 추천하지 않은 상태에서 호출해도 결과가 같다. 갱신된 댓글을 돌려준다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CommentView> unreact(@PathVariable long serviceId, @PathVariable long commentId,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(comments.react(serviceId, commentId, viewerId(member), false));
	}

}
