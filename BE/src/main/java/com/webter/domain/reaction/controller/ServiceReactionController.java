package com.webter.domain.reaction.controller;

import static com.webter.domain.reaction.service.ServiceInteractionAccess.viewerId;

import com.webter.domain.reaction.entity.ReactionType;
import com.webter.domain.reaction.service.ServiceReactionService.State;
import com.webter.domain.reaction.service.ServiceReactionService.Toggle;
import com.webter.domain.reaction.service.ServiceReactionService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "서비스 반응", description = "서비스 반응 관련 API")
@RestController
@RequestMapping("/api/services/{serviceId}/reactions")
@RequiredArgsConstructor
public class ServiceReactionController {

	private final ServiceReactionService reactions;

	@GetMapping
	@Operation(operationId = "ServiceReaction_state",
		summary = "서비스 반응 상태 조회",
		description = "로그인 없이 호출할 수 있다. 서비스 반응 상태를 조회한다.")
	public ApiResponse<State> state(@PathVariable long serviceId, @AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reactions.state(serviceId, viewerId(member)));
	}

	@PutMapping("/{type}")
	@Operation(operationId = "ServiceReaction_add",
		summary = "서비스 좋아요·저장",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. type에 따라 서비스 좋아요 또는 저장을 설정한다. 동일한 상태를 반복 요청해도 상태를 유지한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Toggle> add(@PathVariable long serviceId, @PathVariable ReactionType type,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reactions.set(serviceId, viewerId(member), type, true));
	}

	@DeleteMapping("/{type}")
	@Operation(operationId = "ServiceReaction_remove",
		summary = "서비스 좋아요·저장 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. type에 해당하는 서비스 좋아요 또는 저장을을 해제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Toggle> remove(@PathVariable long serviceId, @PathVariable ReactionType type,
			@AuthenticationPrincipal SessionPrincipal.Member member) {
		return ApiResponse.ok(reactions.set(serviceId, viewerId(member), type, false));
	}

}
