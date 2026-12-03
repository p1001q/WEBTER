package com.webter.domain.report.controller;

import static com.webter.domain.reaction.service.ServiceInteractionAccess.viewerId;

import com.webter.domain.report.dto.ReportInput;
import com.webter.domain.report.service.ReportService.Receipt;
import com.webter.domain.report.service.ReportService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "신고", description = "신고 관련 API")
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

	private final ReportService reports;

	@PostMapping
	@Operation(operationId = "Report_submit",
		summary = "신고 접수",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 신고 대상 유형·ID와 사유를 제출한다. 접수 성공 시 201과 접수 정보를 반환한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<Receipt> submit(@AuthenticationPrincipal SessionPrincipal.Member member,
			@Valid @RequestBody ReportInput input) {
		return ApiResponse.ok(reports.submit(viewerId(member), input));
	}
}
