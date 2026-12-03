package com.webter.domain.inquiry.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class InquiryDto {

	private InquiryDto() {
	}

	public enum Kind {
		ACCOUNT, SERVICE_REGISTRATION, BUG, SANCTION, OTHER
	}

	public record Write(@NotNull Kind kind, @NotBlank @Size(max = 60) String title,
			@NotBlank @Size(max = 2000) String body, @Size(max = 3) List<Long> attachmentIds) {
	}

	public record AppealWrite(@NotBlank @Size(max = 2000) String body) {
	}

	public record Answer(@NotBlank @Size(max = 2000) String content) {
	}

	public record AttachmentView(String id, String contentType, long size) {
	}

	/** 문의 작성자 정보는 운영진 화면에만 담긴다(본인 화면에서는 null). */
	public record Requester(String id, String username, String nickname) {
	}

	public record Summary(String id, String kind, boolean appeal, String title, String status, Instant createdAt,
			Instant answeredAt, Requester requester) {
	}

	public record Detail(String id, String kind, boolean appeal, String appealAccountStatus, String title, String body,
			String status, String answer, Instant createdAt, Instant updatedAt, Instant answeredAt,
			List<AttachmentView> attachments, Requester requester) {
	}

	public record SanctionAction(String type, String reason, Instant createdAt) {
	}

	/** 제재 회원이 보는 본인 제재 현황과 이의 제기 내역. */
	public record SanctionOverview(String accountStatus, String restrictionReason, List<SanctionAction> history,
			List<Summary> appeals) {
	}

}
