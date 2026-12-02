package com.webter.domain.team.dto;

import com.webter.domain.user.validation.PublicIdPolicy;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record PublicIdRequest(
		@NotBlank @Pattern(regexp = PublicIdPolicy.INPUT_REGEX, message = "공개 아이디 형식이 올바르지 않습니다.") String publicId) {
}
