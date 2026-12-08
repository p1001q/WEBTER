package com.webter.domain.team.dto;

import com.webter.global.validation.Clean;
import com.webter.domain.user.dto.LinkRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 팀 일반 정보 수정(전체 교체). avatarUrl이 null이면 기존 이미지를 유지하고 빈 문자열이면 지운다. */
public record TeamUpdateRequest(
		@NotBlank @Size(max = 30, message = "팀 이름은 30자까지 입력할 수 있습니다.") @Clean String name,
		@Size(max = 80, message = "소개는 80자까지 입력할 수 있습니다.") @Clean String bio, String avatarUrl,
		@Size(max = 6, message = "외부 링크는 최대 6개까지 입력할 수 있습니다.") List<@Valid @NotNull LinkRequest> links,
		String contactEmail) {
}
