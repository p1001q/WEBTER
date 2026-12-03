package com.webter.domain.community.controller;

import com.webter.domain.community.dto.CommunityInput.AdminAnswer;
import com.webter.domain.community.dto.CommunityInput.AdminDisable;
import com.webter.domain.community.dto.CommunityInput.AdminReason;
import com.webter.domain.community.dto.CommunityInput.AdminStatus;
import com.webter.domain.community.dto.CommunityInput.AdminVisibility;
import com.webter.domain.community.service.CommunityAdminService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 소통터 운영 처리 API(운영진만). 서비스가 서버의 현재 권한으로 다시 검사한다. */
@Tag(name = "소통터 운영", description = "소통터 운영 관련 API")
@RestController
@RequestMapping("/api/admin/community")
@RequiredArgsConstructor
public class AdminCommunityController {

	private final CommunityAdminService admin;

	@PutMapping("/posts/{id}/opinions-disabled")
	@Operation(operationId = "AdminCommunity_postOpinions",
		summary = "게시글 의견 작성 제한 변경",
		description = "운영진 전용. 게시글 의견 작성 제한을 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> postOpinions(Authentication auth, @PathVariable long id,
			@Valid @RequestBody AdminDisable body) {
		admin.setPostOpinionsDisabled(CurrentViewer.id(auth), id, body.disabled());
		return ApiResponse.ok();
	}

	@PutMapping("/settings/opinions-disabled")
	@Operation(operationId = "AdminCommunity_globalOpinions",
		summary = "전체 의견 작성 제한 변경",
		description = "운영진 전용. 전체 의견 작성 제한을 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> globalOpinions(Authentication auth, @Valid @RequestBody AdminDisable body) {
		admin.setGlobalOpinionsDisabled(CurrentViewer.id(auth), body.disabled());
		return ApiResponse.ok();
	}

	@PutMapping("/opinions/{id}/hidden")
	@Operation(operationId = "AdminCommunity_opinionHidden",
		summary = "의견 숨김 상태 변경",
		description = "운영진 전용. 의견 숨김 상태를 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> opinionHidden(Authentication auth, @PathVariable long id,
			@Valid @RequestBody AdminVisibility body) {
		admin.setOpinionHidden(CurrentViewer.id(auth), id, body.hidden(), body.reason());
		return ApiResponse.ok();
	}

	@PostMapping("/opinions/{id}/delete")
	@Operation(operationId = "AdminCommunity_opinionDelete",
		summary = "의견 운영 삭제",
		description = "운영진 전용. 의견 운영을 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> opinionDelete(Authentication auth, @PathVariable long id,
			@Valid @RequestBody AdminReason body) {
		admin.deleteOpinion(CurrentViewer.id(auth), id, body.reason());
		return ApiResponse.ok();
	}

	@PutMapping("/suggestions/{id}/status")
	@Operation(operationId = "AdminCommunity_suggestionStatus",
		summary = "제안 처리 상태 변경",
		description = "운영진 전용. 제안 처리 상태를 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> suggestionStatus(Authentication auth, @PathVariable long id,
			@Valid @RequestBody AdminStatus body) {
		admin.setSuggestionStatus(CurrentViewer.id(auth), id, body.status());
		return ApiResponse.ok();
	}

	@PutMapping("/suggestions/{id}/answer")
	@Operation(operationId = "AdminCommunity_suggestionAnswer",
		summary = "제안 운영진 답변 등록",
		description = "운영진 전용. 제안 운영진 답변을 등록한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> suggestionAnswer(Authentication auth, @PathVariable long id,
			@Valid @RequestBody AdminAnswer body) {
		admin.answerSuggestion(CurrentViewer.id(auth), id, body.content());
		return ApiResponse.ok();
	}

}
