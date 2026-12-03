package com.webter.domain.policy.controller;

import com.webter.domain.policy.dto.CurrentPolicyResponse;
import com.webter.domain.policy.dto.PolicyContentResponse;
import com.webter.domain.policy.entity.DocumentType;
import com.webter.domain.policy.service.PolicyService;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "약관·정책", description = "약관·정책 관련 API")
@RestController
@RequestMapping("/api/policies")
@RequiredArgsConstructor
public class PolicyController {

	private final PolicyService policyService;

	@GetMapping("/current")
	@Operation(operationId = "Policy_current",
		summary = "현재 약관·정책 버전 목록 조회",
		description = "로그인 없이 호출할 수 있다. 가입·동의 화면에 사용할 현재 약관과 정책의 버전 정보를을 조회한다.")
	public ApiResponse<List<CurrentPolicyResponse>> current() {
		return ApiResponse.ok(policyService.currentAll().stream().map(CurrentPolicyResponse::of).toList());
	}

	/** 종류별 현재 문서의 원문. 종류는 대소문자를 구분하지 않는다(terms, privacy 등). */
	@GetMapping("/{documentType}")
	@Operation(operationId = "Policy_content",
		summary = "약관·정책 원문 조회",
		description = "로그인 없이 호출할 수 있다. documentType에 해당하는 현재 약관·정책 원문을 조회한다. 대소문자를 구분하지 않으며 없는 종류는 404를 반환한다.")
	public ApiResponse<PolicyContentResponse> content(@PathVariable String documentType) {
		DocumentType type = parse(documentType);
		return ApiResponse.ok(policyService.current(type)
			.map(PolicyContentResponse::of)
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND)));
	}

	private static DocumentType parse(String value) {
		try {
			return DocumentType.valueOf(value.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException e) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
	}

}
