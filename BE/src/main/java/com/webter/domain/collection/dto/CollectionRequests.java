package com.webter.domain.collection.dto;

import com.webter.global.validation.Clean;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 컬렉션 요청 본문 모음. */
public final class CollectionRequests {

	private CollectionRequests() {
	}

	public record Ownership(@NotNull Type type, Long teamId) {

		public enum Type {
			PERSONAL, TEAM
		}

	}

	public record Create(@NotBlank @Size(max = 50, message = "제목은 50자까지 입력할 수 있습니다.") @Clean String title,
			@NotBlank @Size(max = 100, message = "한 줄 소개는 100자까지 입력할 수 있습니다.") @Clean String summary,
			@Size(max = 3000, message = "상세 설명은 3000자까지 입력할 수 있습니다.") @Clean String description, String coverImageUrl,
			@NotNull Visibility visibility, @NotNull @Valid Ownership ownership) {
	}

	public record Update(@NotBlank @Size(max = 50, message = "제목은 50자까지 입력할 수 있습니다.") @Clean String title,
			@NotBlank @Size(max = 100, message = "한 줄 소개는 100자까지 입력할 수 있습니다.") @Clean String summary,
			@Size(max = 3000, message = "상세 설명은 3000자까지 입력할 수 있습니다.") @Clean String description, String coverImageUrl) {
	}

	public enum Visibility {
		PUBLIC, PRIVATE
	}

	public record VisibilityChange(@NotNull Visibility visibility) {
	}

	public record NodeCreate(Long parentId, @NotBlank @Size(max = 30, message = "분류 이름은 30자까지 입력할 수 있습니다.") @Clean String name) {
	}

	public record NodeRename(@NotBlank @Size(max = 30, message = "분류 이름은 30자까지 입력할 수 있습니다.") @Clean String name) {
	}

	public record NodeMove(Long parentId, int index) {
	}

	public record ItemCreate(@NotNull Long serviceId, Long nodeId) {
	}

	public record ItemMove(Long nodeId, int index) {
	}

}
