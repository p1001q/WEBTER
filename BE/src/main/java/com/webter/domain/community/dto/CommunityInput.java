package com.webter.domain.community.dto;

import com.webter.global.validation.Clean;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class CommunityInput {

	private CommunityInput() {
	}

	@Schema(description = "소통터 게시판: USER=To.제작자(원하는 서비스 제안), DEVELOPER=To.사용자(제작 아이디어 의견 확인), SUGGESTION=To.웹터(웹터 개선 제안)")
	public enum Board {
		USER, DEVELOPER, SUGGESTION
	}

	@Schema(description = "써보고 싶나요? 투표 선택: YES=사용 의향 있음, CONDITIONAL=조건부 있음, NO=없음")
	public enum Choice {
		YES, CONDITIONAL, NO
	}

	public enum SuggestionStatus {
		RECEIVED, REVIEWING, PLANNED, DONE, DECLINED
	}

	public record CreatePost(@NotNull Board board, @NotBlank @Size(max = 60) @Clean String title, @Size(max = 5000) @Clean String body,
			@Size(max = 5) List<@NotBlank @Size(max = 2048) String> images, Boolean opinionEnabled,
			@Size(max = 500) String surveyUrl, Boolean pollEnabled) {
	}

	/** 게시판 유형은 바꿀 수 없으므로 수정 요청에는 없다. */
	public record UpdatePost(@NotBlank @Size(max = 60) @Clean String title, @Size(max = 5000) @Clean String body,
			@Size(max = 5) List<@NotBlank @Size(max = 2048) String> images, @Size(max = 500) String surveyUrl) {
	}

	public record OpinionSetting(@NotNull Boolean enabled) {
	}

	public record Vote(@NotNull Choice choice) {
	}

	public record OpinionBody(@NotBlank @Size(max = 300) @Clean String content, Long serviceId) {
	}

	public record Attach(@NotNull Long serviceId) {
	}

	public record Launch(@NotNull Long serviceId, @Size(max = 200) @Clean String message, @NotNull Long expectedRecipients) {
	}

	public record AdminDisable(@NotNull Boolean disabled) {
	}

	public record AdminVisibility(@NotNull Boolean hidden, @NotBlank @Size(max = 1000) String reason) {
	}

	public record AdminReason(@NotBlank @Size(max = 1000) String reason) {
	}

	public record AdminStatus(@NotNull SuggestionStatus status) {
	}

	public record AdminAnswer(@NotBlank @Size(max = 2000) String content) {
	}

}
