package com.webter.domain.notice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class NoticeDto {

	private NoticeDto() {
	}

	public enum Kind {
		GENERAL, UPDATE, MAINTENANCE
	}

	/** NONE 알림 없음, GENERAL 일반 공지 알림(수신 설정으로 끌 수 있음), OPERATION 필수 운영 안내(끌 수 없음). */
	public enum Notify {
		NONE, GENERAL, OPERATION
	}

	public record Create(@NotNull Kind kind, @NotBlank @Size(max = 100) String title,
			@NotBlank @Size(max = 5000) String body, Boolean pinned, Notify notifyMode) {
	}

	/** 수정은 알림을 다시 보내지 않는다. 알림 관련 필드가 없다. */
	public record Update(@NotNull Kind kind, @NotBlank @Size(max = 100) String title,
			@NotBlank @Size(max = 5000) String body) {
	}

	public record Pin(@NotNull Boolean pinned) {
	}

	public record Reason(@NotBlank @Size(max = 1000) String reason) {
	}

	public record Summary(long id, Kind kind, String title, boolean pinned, Instant createdAt) {
	}

	public record Detail(long id, Kind kind, String title, String body, boolean pinned, Instant createdAt,
			Instant updatedAt) {
	}

	/** 운영진 목록 항목. 알림 발송 여부와 수신 인원을 함께 보여 준다. */
	public record AdminSummary(long id, Kind kind, String title, boolean pinned, Notify notifyMode, Instant notifiedAt,
			Integer notifiedCount, Instant createdAt, Instant updatedAt) {
	}

	public record Page<T>(List<T> items, int page, boolean hasNext) {
	}

}
