package com.webter.domain.quality.controller;

import com.webter.domain.quality.dto.QualityDtos.Overview;
import com.webter.domain.quality.dto.QualityDtos.Report;
import com.webter.domain.quality.service.QualityReportService;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 서비스 배포 URL 품질 진단(PageSpeed Insights). 서비스 제작자만 조회·측정한다. */
@Tag(name = "서비스 품질 진단", description = "배포 URL의 PageSpeed Insights 점수 리포트 API")
@RestController
@RequiredArgsConstructor
public class QualityController {

	private final QualityReportService quality;

	@GetMapping("/api/services/{id}/quality")
	@Operation(operationId = "Quality_overview", summary = "품질 진단 현황 조회",
		description = "가입을 완료한 제작자의 로그인 세션이 필요하다. 기기(device: MOBILE·DESKTOP)별 최근 측정, 마지막 성공 결과, 다음 측정 가능 시각, 오늘 남은 횟수를 돌려준다. 외부 호출은 하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Overview> overview(@PathVariable long id, @RequestParam(defaultValue = "MOBILE") String device,
			Authentication authentication) {
		return ApiResponse.ok(quality.overview(id, CurrentViewer.require(authentication), device(device)));
	}

	@PostMapping("/api/services/{id}/quality")
	@Operation(operationId = "Quality_measure", summary = "품질 진단 측정",
		description = "가입을 완료한 제작자의 로그인 세션이 필요하다. 서비스에 등록된 배포 URL을 측정한다. 24시간 안의 성공 결과는 재사용하고 force=true로만 다시 측정한다. 서비스당 하루 성공 횟수와 최소 간격, 시스템 하루 호출 수가 제한된다. 실패하면 점수를 내지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Report> measure(@PathVariable long id, @RequestParam(defaultValue = "MOBILE") String device,
			@RequestParam(defaultValue = "false") boolean force, Authentication authentication) {
		return ApiResponse.ok(quality.measure(id, CurrentViewer.require(authentication), device(device), force));
	}

	/** 서비스 등록 화면의 Launch Check 요청. 아직 서비스가 없어서 주소를 직접 받는다. */
	public record CheckRequest(@NotBlank @Size(max = 2000) String url, String device, Boolean force) {
	}

	@PostMapping("/api/quality/check")
	@Operation(operationId = "Quality_check", summary = "등록 전 주소 품질 진단(Launch Check)",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 아직 등록하지 않은 배포 주소를 PageSpeed Insights로 측정한다. 같은 회원·주소·기기의 성공 결과는 24시간 재사용하고, 회원당 하루 횟수와 최소 간격이 제한된다. 등록 여부와 무관한 참고용이다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Report> check(@Valid @RequestBody CheckRequest body, Authentication authentication) {
		return ApiResponse.ok(quality.check(CurrentViewer.require(authentication), body.url(),
				device(body.device() == null ? "MOBILE" : body.device()), Boolean.TRUE.equals(body.force())));
	}

	private static String device(String raw) {
		if (!"MOBILE".equals(raw) && !"DESKTOP".equals(raw)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return raw;
	}

}
