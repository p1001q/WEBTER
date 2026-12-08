package com.webter.domain.savedfolder.dto;

import com.webter.global.validation.Clean;
import com.webter.domain.collection.dto.CollectionRequests.Visibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class FolderRequests {

	private FolderRequests() {
	}

	public record Create(Long parentId, String name) {
	}

	public record Rename(String name) {
	}

	public record Move(Long parentId, int index) {
	}

	public record ItemAdd(@NotNull Long serviceId) {
	}

	public record ItemMove(int index) {
	}

	/** 한 서비스가 속할 폴더를 한 번에 정한다(빈 목록이면 미분류). */
	public record Assign(@NotNull @Size(max = 100) List<Long> folderIds) {
	}

	public record Copy(@NotBlank @Size(max = 50, message = "제목은 50자까지 입력할 수 있습니다.") @Clean String title,
			@NotBlank @Size(max = 100, message = "한 줄 소개는 100자까지 입력할 수 있습니다.") @Clean String summary,
			@Size(max = 3000, message = "상세 설명은 3000자까지 입력할 수 있습니다.") @Clean String description,
			@NotNull Visibility visibility) {
	}

}
