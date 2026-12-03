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
@RestController
@RequestMapping("/api/community")
@RequiredArgsConstructor
public class CommunityController {

	private final CommunityPostService posts;

	private final CommunityOpinionService opinions;

	private final CommunityAttachmentService attachments;

	private final CommunityLaunchService launches;

	@GetMapping("/posts")
	public ApiResponse<CursorPage<Card>> list(Authentication auth, @RequestParam(required = false) Board board,
			@RequestParam(required = false) String q, @RequestParam(required = false) String sort,
			@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(posts.list(CurrentViewer.id(auth), board, q, sort, cursor, limit));
	}

	@GetMapping("/posts/{id}")
	public ApiResponse<Detail> detail(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.detail(CurrentViewer.id(auth), id));
	}

	@PostMapping("/posts")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<Detail> create(Authentication auth, @Valid @RequestBody CreatePost body) {
		return ApiResponse.ok(posts.create(CurrentViewer.require(auth), body));
	}

	@PutMapping("/posts/{id}")
	public ApiResponse<Detail> update(Authentication auth, @PathVariable long id, @Valid @RequestBody UpdatePost body) {
		return ApiResponse.ok(posts.update(CurrentViewer.require(auth), id, body));
	}

	@DeleteMapping("/posts/{id}")
	public ApiResponse<Void> delete(Authentication auth, @PathVariable long id) {
		posts.delete(CurrentViewer.require(auth), id);
		return ApiResponse.ok();
	}

	@PutMapping("/posts/{id}/opinion-setting")
	public ApiResponse<Detail> opinionSetting(Authentication auth, @PathVariable long id,
			@Valid @RequestBody OpinionSetting body) {
		return ApiResponse.ok(posts.setOpinionEnabled(CurrentViewer.require(auth), id, body.enabled()));
	}

	@PutMapping("/posts/{id}/empathy")
	public ApiResponse<Reaction> empathize(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.empathize(CurrentViewer.require(auth), id, true));
	}

	@DeleteMapping("/posts/{id}/empathy")
	public ApiResponse<Reaction> cancelEmpathy(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.empathize(CurrentViewer.require(auth), id, false));
	}

	@PutMapping("/posts/{id}/launch-subscription")
	public ApiResponse<Reaction> subscribe(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.subscribe(CurrentViewer.require(auth), id, true));
	}

	@DeleteMapping("/posts/{id}/launch-subscription")
	public ApiResponse<Reaction> unsubscribe(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.subscribe(CurrentViewer.require(auth), id, false));
	}

	@PutMapping("/posts/{id}/vote")
	public ApiResponse<Poll> vote(Authentication auth, @PathVariable long id, @Valid @RequestBody Vote body) {
		return ApiResponse.ok(posts.vote(CurrentViewer.require(auth), id, body.choice()));
	}

	@DeleteMapping("/posts/{id}/vote")
	public ApiResponse<Poll> cancelVote(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.cancelVote(CurrentViewer.require(auth), id));
	}

	@PostMapping("/posts/{id}/poll/close")
	public ApiResponse<Poll> closePoll(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(posts.closePoll(CurrentViewer.require(auth), id));
	}

	@GetMapping("/posts/{id}/opinions")
	public ApiResponse<CursorPage<Opinion>> opinions(Authentication auth, @PathVariable long id,
			@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
		return ApiResponse.ok(opinions.list(CurrentViewer.id(auth), id, cursor, limit));
	}

	@PutMapping("/posts/{id}/opinions/mine")
	public ApiResponse<Opinion> saveOpinion(Authentication auth, @PathVariable long id,
			@Valid @RequestBody OpinionBody body) {
		return ApiResponse.ok(opinions.save(CurrentViewer.require(auth), id, body.content()));
	}

	@DeleteMapping("/posts/{id}/opinions/mine")
	public ApiResponse<Void> deleteOpinion(Authentication auth, @PathVariable long id) {
		opinions.deleteMine(CurrentViewer.require(auth), id);
		return ApiResponse.ok();
	}

	@PostMapping("/posts/{id}/services")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<Detail> attach(Authentication auth, @PathVariable long id, @Valid @RequestBody Attach body) {
		UUID me = CurrentViewer.require(auth);
		attachments.attach(me, id, body.serviceId());
		return ApiResponse.ok(posts.detail(me, id));
	}

	@DeleteMapping("/posts/{id}/services/{attachmentId}")
	public ApiResponse<Detail> removeAttachment(Authentication auth, @PathVariable long id,
			@PathVariable long attachmentId) {
		UUID me = CurrentViewer.require(auth);
		attachments.remove(me, id, attachmentId);
		return ApiResponse.ok(posts.detail(me, id));
	}

	@PostMapping("/posts/{id}/launch")
	public ApiResponse<LaunchResult> launch(Authentication auth, @PathVariable long id,
			@Valid @RequestBody Launch body) {
		return ApiResponse.ok(launches.send(CurrentViewer.require(auth), id, body.serviceId(), body.message(),
				body.expectedRecipients()));
	}

	// ---- 내 정보가 필요한 조회 ----

	@GetMapping("/my/posts")
	public ApiResponse<List<Card>> myPosts(Authentication auth) {
		return ApiResponse.ok(posts.mine(CurrentViewer.require(auth)));
	}

	@GetMapping("/my/launch-services")
	public ApiResponse<List<LaunchTarget>> launchServices(Authentication auth) {
		return ApiResponse.ok(launches.targets(CurrentViewer.require(auth)));
	}

	@GetMapping("/my/launch-preview")
	public ApiResponse<LaunchPreview> launchPreview(Authentication auth, @RequestParam long postId) {
		return ApiResponse.ok(launches.preview(CurrentViewer.require(auth), postId));
	}

}
