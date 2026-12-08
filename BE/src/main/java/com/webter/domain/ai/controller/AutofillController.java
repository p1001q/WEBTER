package com.webter.domain.ai.controller;

import com.webter.domain.ai.dto.AutofillDtos.ImageRequest;
import com.webter.domain.ai.dto.AutofillDtos.ImageResult;
import com.webter.domain.ai.dto.AutofillDtos.Request;
import com.webter.domain.ai.dto.AutofillDtos.Result;
import com.webter.domain.ai.service.AutofillService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AI 서비스 등록 자동 채우기 API. 제안만 돌려주며 등록·수정은 제작자가 양식에서 확인한 뒤 기존 API로 한다. */
@Tag(name = "AI 자동 채우기", description = "서비스 등록 AI 자동 채우기 API")
@RestController
@RequestMapping("/api/ai/autofill")
@RequiredArgsConstructor
public class AutofillController {

	private final AutofillService service;

	@PostMapping
	@Operation(operationId = "Autofill_run", summary = "AI 등록 자동 채우기",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 배포 URL과 선택 자료(설명·MD·공개 GitHub)에서 확인되는 정보만으로 서비스명·소개·설명·카테고리·태그·OG 이미지 후보를 제안한다. 동일 회원·동일 입력은 24시간 결과를 재사용하고(미차감) force로 다시 분석한다(차감). 실패·입력 오류는 차감하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Result> run(Authentication auth, @Valid @RequestBody Request body) {
		return ApiResponse.ok(service.autofill(CurrentViewer.require(auth), body));
	}

	@PostMapping("/image")
	@Operation(operationId = "Autofill_image", summary = "OG 이미지 후보 가져오기",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 선택한 공개 이미지(JPG·PNG·WebP, 5MB 이하)를 서버가 안전하게 가져와 data 주소로 돌려준다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ImageResult> image(Authentication auth, @Valid @RequestBody ImageRequest body) {
		return ApiResponse.ok(service.importImage(CurrentViewer.require(auth), body));
	}

}
