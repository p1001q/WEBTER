package com.webter.domain.user.controller;

import com.webter.domain.user.service.ReflectionService.Entry;
import com.webter.domain.user.service.ReflectionService.Page;
import com.webter.domain.user.service.ReflectionService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "개발 회고", description = "개발 회고 관련 API")
@RestController
@RequestMapping("/api/users/me/reflections")
@RequiredArgsConstructor
public class ReflectionController {

	private final ReflectionService reflections;

	public record Create(@NotNull @Positive Long serviceId, @NotBlank @Size(max = 100) String title,
			@NotBlank @Size(max = 10000) String body) {
	}

	public record Update(@NotNull UUID revision, @Positive Long serviceId, @NotBlank @Size(max = 100) String title,
			@NotBlank @Size(max = 10000) String body) {
	}

	@GetMapping
	@Operation(operationId = "Reflection_list",
		summary = "내 개발 회고 목록 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 개발 회고 목록을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page> list(@AuthenticationPrincipal SessionPrincipal.Member member,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
			@RequestParam(required = false) Long serviceId) {
		return ApiResponse.ok(reflections.list(member.userId(), page, size, serviceId));
	}

	@GetMapping("/{id}")
	@Operation(operationId = "Reflection_get",
		summary = "내 개발 회고 상세 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 개발 회고 상세를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Entry> get(@AuthenticationPrincipal SessionPrincipal.Member member, @PathVariable UUID id) {
		return ApiResponse.ok(reflections.get(member.userId(), id));
	}

	@PostMapping
	@Operation(operationId = "Reflection_create",
		summary = "개발 회고 작성",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 제목·본문과 선택한 서비스 ID로 본인의 개발 회고를 작성한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Entry> create(@AuthenticationPrincipal SessionPrincipal.Member member, @Valid @RequestBody Create body) {
		return ApiResponse.ok(reflections.create(member.userId(), body.serviceId(), body.title(), body.body()));
	}

	@PutMapping("/{id}")
	@Operation(operationId = "Reflection_update",
		summary = "개발 회고 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 조회한 revision과 수정 내용을 전달한다. 다른 요청에서 먼저 수정한 경우 충돌로 처리한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Entry> update(@AuthenticationPrincipal SessionPrincipal.Member member, @PathVariable UUID id,
			@Valid @RequestBody Update body) {
		return ApiResponse.ok(reflections.update(member.userId(), id, body.revision(), body.serviceId(), body.title(), body.body()));
	}

	@DeleteMapping("/{id}")
	@Operation(operationId = "Reflection_delete",
		summary = "개발 회고 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 조회한 revision을 쿼리로 전달해 본인의 개발 회고를을 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(@AuthenticationPrincipal SessionPrincipal.Member member, @PathVariable UUID id,
			@RequestParam UUID revision) {
		reflections.delete(member.userId(), id, revision);
		return ApiResponse.ok();
	}

}
