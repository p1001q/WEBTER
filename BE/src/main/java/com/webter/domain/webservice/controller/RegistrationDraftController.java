package com.webter.domain.webservice.controller;

import com.webter.domain.webservice.dto.RegistrationDraftPayload;
import com.webter.domain.webservice.service.RegistrationDraftService.Draft;
import com.webter.domain.webservice.service.RegistrationDraftService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "등록 임시 저장", description = "등록 임시 저장 관련 API")
@RestController
@RequestMapping("/api/users/me/registration-draft")
@RequiredArgsConstructor
public class RegistrationDraftController {

	private final RegistrationDraftService drafts;

	public record SaveRequest(UUID expectedRevision, @Valid @NotNull RegistrationDraftPayload payload) {
	}

	@GetMapping
	@Operation(operationId = "RegistrationDraft_get",
		summary = "내 서비스 등록 초안 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 서비스 등록 초안을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Draft> get(@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(drafts.get(member.userId()));
	}

	@PutMapping
	@Operation(operationId = "RegistrationDraft_save",
		summary = "서비스 등록 초안 저장",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. expectedRevision과 등록 초안을 전달해 저장한다. 다른 탭에서 먼저 수정한 경우 충돌 응답으로 구분한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Draft> save(@AuthenticationPrincipal SessionPrincipal.Member member,
			@Valid @RequestBody SaveRequest request) {
		return ApiResponse.ok(drafts.save(member.userId(), request.expectedRevision(), request.payload()));
	}

	@DeleteMapping
	@Operation(operationId = "RegistrationDraft_discard",
		summary = "서비스 등록 초안 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 조회한 revision을 전달해 내 초안을 삭제한다. 최신 리비전이 다르면 삭제하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> discard(@AuthenticationPrincipal SessionPrincipal.Member member,
			@RequestParam UUID revision) {
		drafts.discard(member.userId(), revision);
		return ApiResponse.ok();
	}

}
