package com.webter.domain.nubi.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class NubiDtos {

	/** 입력 한도. 구현 중 조정하는 값이며 화면의 입력 제한과 같다. */
	public static final int MAX_MESSAGE = 200;
	public static final int MAX_HISTORY = 12;
	public static final int MAX_HISTORY_TEXT = 500;

	private NubiDtos() {
	}

	/** 이전 대화 한 줄. 서버에는 저장하지 않고 이번 요청의 문맥으로만 쓴다. */
	public record Turn(@NotBlank @Pattern(regexp = "user|nubi") String role,
			@NotBlank @Size(max = MAX_HISTORY_TEXT) String text) {
	}

	public record ChatRequest(@NotBlank @Size(max = MAX_MESSAGE) String message,
			@Valid @Size(max = MAX_HISTORY) List<Turn> history, boolean angry) {
	}

	public record ChatReply(String reply, int remaining) {
	}

	/** available은 이 회원이 지금 AI 대화를 쓸 수 있는지(운영 설정·허용 계정·서버 키). 꺼져 있어도 캐릭터 모션은 동작한다. */
	public record Status(boolean available, int dailyLimit, int remaining) {
	}

}
