package com.webter.domain.report.controller;

import static com.webter.domain.reaction.service.ServiceInteractionAccess.viewerId;
import static com.webter.domain.report.repository.ReportTargetStore.ref;

import com.webter.domain.report.dto.ModerationInput.ReleaseSanction;
import com.webter.domain.report.dto.ModerationInput.Resolve;
import com.webter.domain.report.dto.ModerationInput.SanctionMember;
import com.webter.domain.report.dto.ModerationView.Action;
import com.webter.domain.report.dto.ModerationView.DeleteImpact;
import com.webter.domain.report.dto.ModerationView.Detail;
import com.webter.domain.report.dto.ModerationView.HiddenTarget;
import com.webter.domain.report.dto.ModerationView.Page;
import com.webter.domain.report.dto.ModerationView.Queue;
import com.webter.domain.report.entity.ReportTargetType;
import com.webter.domain.report.service.AdminModerationService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "신고·제재 운영", description = "신고·제재 운영 관련 API")
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminModerationController {

	private final AdminModerationService moderation;

	@GetMapping("/reports")
	@Operation(operationId = "AdminModeration_queue",
		summary = "신고 대기 목록 조회",
		description = "운영진 전용. 신고 대기 목록을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Queue> queue(@AuthenticationPrincipal SessionPrincipal.Member admin,
			@RequestParam(defaultValue = "true") boolean pendingOnly, @RequestParam(required = false) String status,
			@RequestParam(required = false) ReportTargetType type, @RequestParam(defaultValue = "0") int page) {
		String effective = status != null && !status.isBlank() ? status : pendingOnly ? "ACTIVE" : "ALL";
		return ApiResponse.ok(moderation.queue(viewerId(admin), effective, type, page));
	}

	@GetMapping("/reports/{type}/{id}")
	@Operation(operationId = "AdminModeration_detail",
		summary = "신고 대상 상세 조회",
		description = "운영진 전용. 신고 대상 상세를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> detail(@AuthenticationPrincipal SessionPrincipal.Member admin,
			@PathVariable ReportTargetType type, @PathVariable String id, @RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(moderation.detail(viewerId(admin), ref(type, id), page));
	}

	@PostMapping("/reports/{type}/{id}/actions")
	@Operation(operationId = "AdminModeration_resolve",
		summary = "신고 대상 운영 조치",
		description = "운영진 전용. 신고 대상의 운영 조치를 수행한다. 조치 유형별 추가 값과 확인 항목은 요청 Schema를 따른다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Action> resolve(@AuthenticationPrincipal SessionPrincipal.Member admin,
			@PathVariable ReportTargetType type, @PathVariable String id, @Valid @RequestBody Resolve input) {
		return ApiResponse.ok(moderation.resolve(viewerId(admin), ref(type, id), input));
	}

	@PostMapping("/reports/{type}/{id}/review")
	@Operation(operationId = "AdminModeration_startReview",
		summary = "신고 검토 시작",
		description = "운영진 전용. 신고 대상의 검토를 시작하고 처리 상태를 갱신한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> startReview(@AuthenticationPrincipal SessionPrincipal.Member admin,
			@PathVariable ReportTargetType type, @PathVariable String id) {
		moderation.startReview(viewerId(admin), ref(type, id));
		return ApiResponse.ok();
	}

	@GetMapping("/reports/{type}/{id}/delete-impact")
	@Operation(operationId = "AdminModeration_deleteImpact",
		summary = "운영 삭제 영향 조회",
		description = "운영진 전용. 운영 삭제 전에 대상 삭제의 영향을 확인한다. 실제 조치는 별도 운영 조치 API에서 수행한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<DeleteImpact> deleteImpact(@AuthenticationPrincipal SessionPrincipal.Member admin,
			@PathVariable ReportTargetType type, @PathVariable String id) {
		return ApiResponse.ok(moderation.deleteImpact(viewerId(admin), ref(type, id)));
	}

	@PostMapping("/users/{id}/sanctions/release")
	@Operation(operationId = "AdminModeration_release",
		summary = "회원 제재 해제",
		description = "운영진 전용. 지정한 회원에게 적용된 제재를 해제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Action> release(@AuthenticationPrincipal SessionPrincipal.Member admin, @PathVariable UUID id,
			@Valid @RequestBody ReleaseSanction input) {
		return ApiResponse.ok(moderation.releaseSanction(viewerId(admin), id, input));
	}

	@GetMapping("/temporarily-hidden")
	@Operation(operationId = "AdminModeration_temporarilyHidden",
		summary = "임시 숨김 대상 조회",
		description = "운영진 전용. 임시 숨김 대상을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<HiddenTarget>> temporarilyHidden(@AuthenticationPrincipal SessionPrincipal.Member admin,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(moderation.temporarilyHidden(viewerId(admin), page));
	}

	@PostMapping("/users/{id}/sanctions")
	@Operation(operationId = "AdminModeration_sanction",
		summary = "회원 제재 적용",
		description = "운영진 전용. 지정한 회원에게 사유와 제재 내용을 적용한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Action> sanction(@AuthenticationPrincipal SessionPrincipal.Member admin, @PathVariable UUID id,
			@Valid @RequestBody SanctionMember input) {
		return ApiResponse.ok(moderation.sanction(viewerId(admin), id, input));
	}

	@GetMapping("/moderation-actions")
	@Operation(operationId = "AdminModeration_history",
		summary = "신고·제재 조치 이력 조회",
		description = "운영진 전용. 신고·제재 조치 이력을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<Action>> history(@AuthenticationPrincipal SessionPrincipal.Member admin,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(moderation.history(viewerId(admin), page));
	}
}
