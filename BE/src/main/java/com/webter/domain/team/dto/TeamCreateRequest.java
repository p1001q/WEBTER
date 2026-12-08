package com.webter.domain.team.dto;

import com.webter.global.validation.Clean;
import com.webter.domain.user.dto.LinkRequest;
import com.webter.domain.user.validation.PublicIdPolicy;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 팀 생성(독립 생성과 서비스 등록 중 신규 팀 생성이 같은 형식). */
public record TeamCreateRequest(
		@NotBlank @Size(max = 30, message = "팀 이름은 30자까지 입력할 수 있습니다.") @Clean String name,
		@NotBlank @Pattern(regexp = PublicIdPolicy.INPUT_REGEX, message = "공개 아이디 형식이 올바르지 않습니다.") String publicId,
		@Size(max = 80, message = "소개는 80자까지 입력할 수 있습니다.") @Clean String bio, String avatarUrl,
		@Size(max = 6, message = "외부 링크는 최대 6개까지 입력할 수 있습니다.") List<@Valid @NotNull LinkRequest> links,
		String contactEmail) {
}
