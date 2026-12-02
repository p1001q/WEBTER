package com.webter.domain.team.dto;

import java.time.Instant;

/** 가입 코드 상태. active가 false면 나머지는 null이다. */
public record JoinCodeView(boolean active, String code, Instant expiresAt, Long secondsLeft) {

	public static JoinCodeView none() {
		return new JoinCodeView(false, null, null, null);
	}

}
