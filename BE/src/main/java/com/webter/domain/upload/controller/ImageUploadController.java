package com.webter.domain.upload.controller;

import com.webter.domain.upload.dto.UploadRequest;
import com.webter.domain.upload.dto.UploadResponse;
import com.webter.domain.upload.service.ImageUploadService;
import com.webter.domain.upload.service.ImageUploadUsage;
import com.webter.domain.upload.service.ImageVerifier;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 이미지 업로드 주소 발급. 가입을 완료한 회원만 쓸 수 있고 CSRF 토큰이 필요하다(SecurityConfig의 기본 규칙). */
@Tag(name = "이미지 업로드", description = "이미지 업로드 관련 API")
@RestController
@RequestMapping("/api/uploads/images")
@RequiredArgsConstructor
public class ImageUploadController {

	private final ImageUploadService uploads;
	private final ImageUploadUsage usage;
	private final ImageVerifier verifier;

	@PostMapping
	@Operation(operationId = "ImageUpload_issue",
		summary = "이미지 업로드 URL 발급",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 이미지 정보를 보내 직접 PUT 업로드할 URL을 발급받는다. 파일을 업로드한 뒤 완료 검증 API를 호출한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<UploadResponse> issue(@AuthenticationPrincipal SessionPrincipal.Member member, @Valid @RequestBody UploadRequest body) {
		return ApiResponse.ok(uploads.issue(member.userId(), body));
	}

	public record Complete(@NotBlank @Size(max = 2048) String imageUrl) { }

	@PostMapping("/complete")
	@Operation(operationId = "ImageUpload_complete",
		summary = "이미지 업로드 완료 검증",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 직접 업로드한 imageUrl을 전달한다. 본인 소유와 실제 이미지 형식을 검증한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> complete(@AuthenticationPrincipal SessionPrincipal.Member member, @Valid @RequestBody Complete body) {
		usage.requireOwner(member.userId(), body.imageUrl());
		verifier.verify(body.imageUrl());
		return ApiResponse.ok();
	}

}
