package com.webter.domain.community.controller;

import com.webter.domain.community.dto.CommunityInput.AdminAnswer;
import com.webter.domain.community.dto.CommunityInput.AdminDisable;
import com.webter.domain.community.dto.CommunityInput.AdminReason;
import com.webter.domain.community.dto.CommunityInput.AdminStatus;
import com.webter.domain.community.dto.CommunityInput.AdminVisibility;
import com.webter.domain.community.service.CommunityAdminService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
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
@RestController
@RequestMapping("/api/admin/community")
@RequiredArgsConstructor
public class AdminCommunityController {

	private final CommunityAdminService admin;

	@PutMapping("/posts/{id}/opinions-disabled")
	public ApiResponse<Void> postOpinions(Authentication auth, @PathVariable long id,
			@Valid @RequestBody AdminDisable body) {
		admin.setPostOpinionsDisabled(CurrentViewer.id(auth), id, body.disabled());
		return ApiResponse.ok();
	}

	@PutMapping("/settings/opinions-disabled")
	public ApiResponse<Void> globalOpinions(Authentication auth, @Valid @RequestBody AdminDisable body) {
		admin.setGlobalOpinionsDisabled(CurrentViewer.id(auth), body.disabled());
		return ApiResponse.ok();
	}

	@PutMapping("/opinions/{id}/hidden")
	public ApiResponse<Void> opinionHidden(Authentication auth, @PathVariable long id,
			@Valid @RequestBody AdminVisibility body) {
		admin.setOpinionHidden(CurrentViewer.id(auth), id, body.hidden(), body.reason());
		return ApiResponse.ok();
	}

	@PostMapping("/opinions/{id}/delete")
	public ApiResponse<Void> opinionDelete(Authentication auth, @PathVariable long id,
			@Valid @RequestBody AdminReason body) {
		admin.deleteOpinion(CurrentViewer.id(auth), id, body.reason());
		return ApiResponse.ok();
	}

	@PutMapping("/suggestions/{id}/status")
	public ApiResponse<Void> suggestionStatus(Authentication auth, @PathVariable long id,
			@Valid @RequestBody AdminStatus body) {
		admin.setSuggestionStatus(CurrentViewer.id(auth), id, body.status());
		return ApiResponse.ok();
	}

	@PutMapping("/suggestions/{id}/answer")
	public ApiResponse<Void> suggestionAnswer(Authentication auth, @PathVariable long id,
			@Valid @RequestBody AdminAnswer body) {
		admin.answerSuggestion(CurrentViewer.id(auth), id, body.content());
		return ApiResponse.ok();
	}

}
