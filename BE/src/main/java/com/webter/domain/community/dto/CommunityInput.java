package com.webter.domain.community.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class CommunityInput {

	private CommunityInput() {
	}

	public enum Board {
		USER, DEVELOPER, SUGGESTION
	}

	public enum Choice {
		YES, CONDITIONAL, NO
	}

	public enum SuggestionStatus {
		RECEIVED, REVIEWING, PLANNED, DONE, DECLINED
	}

	public record CreatePost(@NotNull Board board, @NotBlank @Size(max = 60) String title, @Size(max = 5000) String body,
			@Size(max = 5) List<@NotBlank @Size(max = 2048) String> images, Boolean opinionEnabled,
			@Size(max = 500) String surveyUrl) {
	}

	/** 게시판 유형은 바꿀 수 없으므로 수정 요청에는 없다. */
	public record UpdatePost(@NotBlank @Size(max = 60) String title, @Size(max = 5000) String body,
			@Size(max = 5) List<@NotBlank @Size(max = 2048) String> images, @Size(max = 500) String surveyUrl) {
	}

	public record OpinionSetting(@NotNull Boolean enabled) {
	}

	public record Vote(@NotNull Choice choice) {
	}

	public record OpinionBody(@NotBlank @Size(max = 300) String content) {
	}

	public record Attach(@NotNull Long serviceId) {
	}

	public record Launch(@NotNull Long serviceId, @Size(max = 200) String message, @NotNull Long expectedRecipients) {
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
