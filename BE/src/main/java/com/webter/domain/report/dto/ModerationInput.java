package com.webter.domain.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class ModerationInput {

	private ModerationInput() {
	}

	public enum Decision {
		RESTORE, HIDE, DELETE, DISMISS
	}

	public enum Sanction {
		WARNING, REGISTRATION_RESTRICTED, SUSPENDED
	}

	/** confirmed는 영구 삭제처럼 되돌릴 수 없는 조치에서 영향 범위 안내를 보고 최종 확인했다는 표시다. */
	public record Resolve(@NotNull Decision action, @NotBlank @Size(max = 1000) String reason, Boolean confirmed) {

		public Resolve(Decision action, String reason) {
			this(action, reason, null);
		}
	}

	public record SanctionMember(@NotNull Sanction action, @NotBlank @Size(max = 1000) String reason, Boolean confirmed) {

		public SanctionMember(Sanction action, String reason) {
			this(action, reason, null);
		}
	}

	public record ReleaseSanction(@NotBlank @Size(max = 1000) String reason) {
	}
}
