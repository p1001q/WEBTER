package com.webter.domain.community.controller;

import com.webter.domain.community.dto.CommunityInput.Attach;
import com.webter.domain.community.dto.CommunityInput.Board;
import com.webter.domain.community.dto.CommunityInput.CreatePost;
import com.webter.domain.community.dto.CommunityInput.Launch;
import com.webter.domain.community.dto.CommunityInput.OpinionBody;
import com.webter.domain.community.dto.CommunityInput.OpinionSetting;
import com.webter.domain.community.dto.CommunityInput.UpdatePost;
import com.webter.domain.community.dto.CommunityInput.Vote;
import com.webter.domain.community.dto.CommunityView.Card;
import com.webter.domain.community.dto.CommunityView.Detail;
import com.webter.domain.community.dto.CommunityView.LaunchPreview;
import com.webter.domain.community.dto.CommunityView.LaunchResult;
import com.webter.domain.community.dto.CommunityView.LaunchTarget;
import com.webter.domain.community.dto.CommunityView.Opinion;
import com.webter.domain.community.dto.CommunityView.Poll;
import com.webter.domain.community.dto.CommunityView.Reaction;
import com.webter.domain.community.service.CommunityAttachmentService;
import com.webter.domain.community.service.CommunityLaunchService;
import com.webter.domain.community.service.CommunityOpinionService;
import com.webter.domain.community.service.CommunityPostService;
import com.webter.domain.reaction.dto.CursorPage;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 소통터 API. 목록·상세·의견 열람은 비회원도 되고(GET /api/community/posts/**), 그 밖의 요청은 가입을 완료한 회원만 보낸다.
 * 내 정보가 필요한 조회는 /api/community/my/** 아래에 둔다.
 */
@Tag(name = "소통터", description = "소통터 관련 API")
@RestController
@RequestMapping("/api/community")
@RequiredArgsConstructor
public class CommunityController {

	private final CommunityPostService posts;

	private final CommunityOpinionService opinions;

	private final CommunityAttachmentService attachments;

	private final CommunityLaunchService launches;

	@GetMapping("/posts")
	@Operation(operationId = "Community_list",
		summary = "소통터 글 목록 조회",
		description = "로그인 없이 호출할 수 있다. 게시판 board·검색어 q·정렬 sort로 글을 조회한다. 다음 목록은 응답의 nextCursor를 요청 파라미터 cursor로 전달한다.")
	public ApiResponse<CursorPage<Card>> list(Authentication auth, @RequestParam(required = false) Board board,
			@RequestParam(required = false) String q, @RequestParam(required = false) String sort,
			@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(posts.list(CurrentViewer.id(auth), board, q, sort, cursor, limit));
	}

	@GetMapping("/posts/{id}")
	@Operation(operationId = "Community_detail",
		summary = "소통터 글 상세 조회",
		description = "로그인 없이 호출할 수 있다. 소통터 글 상세를 조회한다.")
	public ApiResponse<Detail> detail(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.detail(CurrentViewer.id(auth), id));
	}

	@PostMapping("/posts")
	@Operation(operationId = "Community_create",
		summary = "소통터 글 작성",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 게시판 종류와 글 내용을 제출한다. 투표 등 추가 항목은 요청 Schema를 따른다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<Detail> create(Authentication auth, @Valid @RequestBody CreatePost body) {
		return ApiResponse.ok(posts.create(CurrentViewer.require(auth), body));
	}

	@PutMapping("/posts/{id}")
	@Operation(operationId = "Community_update",
		summary = "소통터 글 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인이 작성한 글의 내용을 수정한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> update(Authentication auth, @PathVariable long id, @Valid @RequestBody UpdatePost body) {
		return ApiResponse.ok(posts.update(CurrentViewer.require(auth), id, body));
	}

	@DeleteMapping("/posts/{id}")
	@Operation(operationId = "Community_delete",
		summary = "소통터 글 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 소통터 글을 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(Authentication auth, @PathVariable long id) {
		posts.delete(CurrentViewer.require(auth), id);
		return ApiResponse.ok();
	}

	@PutMapping("/posts/{id}/opinion-setting")
	@Operation(operationId = "Community_opinionSetting",
		summary = "글 의견 수신 설정 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 글 의견 수신 설정을 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> opinionSetting(Authentication auth, @PathVariable long id,
			@Valid @RequestBody OpinionSetting body) {
		return ApiResponse.ok(posts.setOpinionEnabled(CurrentViewer.require(auth), id, body.enabled()));
	}

	@PutMapping("/posts/{id}/empathy")
	@Operation(operationId = "Community_empathize",
		summary = "글 공감",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 글에 공감을 표시한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Reaction> empathize(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.empathize(CurrentViewer.require(auth), id, true));
	}

	@DeleteMapping("/posts/{id}/empathy")
	@Operation(operationId = "Community_cancelEmpathy",
		summary = "글 공감 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 글 공감을 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Reaction> cancelEmpathy(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.empathize(CurrentViewer.require(auth), id, false));
	}

	@PutMapping("/posts/{id}/launch-subscription")
	@Operation(operationId = "Community_subscribe",
		summary = "출시 알림 구독",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 글의 출시 알림을 구독한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Reaction> subscribe(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.subscribe(CurrentViewer.require(auth), id, true));
	}

	@DeleteMapping("/posts/{id}/launch-subscription")
	@Operation(operationId = "Community_unsubscribe",
		summary = "출시 알림 구독 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 출시 알림 구독을 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Reaction> unsubscribe(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.subscribe(CurrentViewer.require(auth), id, false));
	}

	@PutMapping("/posts/{id}/vote")
	@Operation(operationId = "Community_vote",
		summary = "투표 참여·변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. choice에 투표 항목을 전달해 참여하거나 기존 선택을 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Poll> vote(Authentication auth, @PathVariable long id, @Valid @RequestBody Vote body) {
		return ApiResponse.ok(posts.vote(CurrentViewer.require(auth), id, body.choice()));
	}

	@DeleteMapping("/posts/{id}/vote")
	@Operation(operationId = "Community_cancelVote",
		summary = "투표 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 투표를 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Poll> cancelVote(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.cancelVote(CurrentViewer.require(auth), id));
	}

	@PostMapping("/posts/{id}/poll/close")
	@Operation(operationId = "Community_closePoll",
		summary = "투표 마감",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 투표를 마감한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Poll> closePoll(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.closePoll(CurrentViewer.require(auth), id));
	}

	@GetMapping("/posts/{id}/opinions")
	@Operation(operationId = "Community_opinions",
		summary = "글 의견 목록 조회",
		description = "로그인 없이 호출할 수 있다. 공개된 글의 의견을 cursor와 limit으로 조회한다.")
	public ApiResponse<CursorPage<Opinion>> opinions(Authentication auth, @PathVariable long id,
			@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(opinions.list(CurrentViewer.id(auth), id, cursor, limit));
	}

	@PutMapping("/posts/{id}/opinions/mine")
	@Operation(operationId = "Community_saveOpinion",
		summary = "내 의견 작성·수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 해당 글에 본인의 의견을 작성하거나 수정한다. 글·전체 의견 제한 및 회원 상태를 확인한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Opinion> saveOpinion(Authentication auth, @PathVariable long id,
			@Valid @RequestBody OpinionBody body) {
		return ApiResponse.ok(opinions.save(CurrentViewer.require(auth), id, body.content(), body.serviceId()));
	}

	@DeleteMapping("/posts/{id}/opinions/mine")
	@Operation(operationId = "Community_deleteOpinion",
		summary = "내 의견 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 의견을 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> deleteOpinion(Authentication auth, @PathVariable long id) {
		opinions.deleteMine(CurrentViewer.require(auth), id);
		return ApiResponse.ok();
	}

	@PostMapping("/posts/{id}/services")
	@Operation(operationId = "Community_attach",
		summary = "글에 서비스 연결",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. serviceId로 글에 서비스를 연결한다. 글과 서비스의 관리 권한을 확인한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<Detail> attach(Authentication auth, @PathVariable long id, @Valid @RequestBody Attach body) {
		UUID me = CurrentViewer.require(auth);
		attachments.attach(me, id, body.serviceId());
		return ApiResponse.ok(posts.detail(me, id));
	}

	@DeleteMapping("/posts/{id}/services/{attachmentId}")
	@Operation(operationId = "Community_removeAttachment",
		summary = "글의 서비스 연결 해제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 글의 서비스 연결을 해제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> removeAttachment(Authentication auth, @PathVariable long id,
			@PathVariable long attachmentId) {
		UUID me = CurrentViewer.require(auth);
		attachments.remove(me, id, attachmentId);
		return ApiResponse.ok(posts.detail(me, id));
	}

	@PostMapping("/posts/{id}/launch")
	@Operation(operationId = "Community_launch",
		summary = "출시 알림 발송",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 출시 알림 미리보기의 예상 수신자 수와 함께 발송 요청을 보낸다. 서비스와 글의 관리 권한을 서버에서 확인한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<LaunchResult> launch(Authentication auth, @PathVariable long id,
			@Valid @RequestBody Launch body) {
		return ApiResponse.ok(launches.send(CurrentViewer.require(auth), id, body.serviceId(), body.message(),
				body.expectedRecipients()));
	}

	// ---- 내 정보가 필요한 조회 ----

	@GetMapping("/my/opinions")
	@Operation(operationId = "Community_myOpinions",
		summary = "내 소통터 의견 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내가 소통터 글에 남긴 의견을 최신순으로 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<com.webter.domain.community.dto.CommunityView.MyOpinionItem>> myOpinions(Authentication auth) {
		return ApiResponse.ok(opinions.mine(CurrentViewer.require(auth)));
	}

	@GetMapping("/my/posts")
	@Operation(operationId = "Community_myPosts",
		summary = "내 소통터 글 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 소통터 글을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<Card>> myPosts(Authentication auth) {
		return ApiResponse.ok(posts.mine(CurrentViewer.require(auth)));
	}

	@GetMapping("/my/launch-services")
	@Operation(operationId = "Community_launchServices",
		summary = "출시 알림 대상 서비스 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 출시 알림 대상 서비스를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<LaunchTarget>> launchServices(Authentication auth) {
		return ApiResponse.ok(launches.targets(CurrentViewer.require(auth)));
	}

	@GetMapping("/my/launch-preview")
	@Operation(operationId = "Community_launchPreview",
		summary = "출시 알림 발송 미리보기",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. postId에 대한 출시 알림 발송 대상과 예상 수신자 수를 확인한다. 발송 API 호출 전에 사용한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<LaunchPreview> launchPreview(Authentication auth, @RequestParam long postId) {
		return ApiResponse.ok(launches.preview(CurrentViewer.require(auth), postId));
	}

}
