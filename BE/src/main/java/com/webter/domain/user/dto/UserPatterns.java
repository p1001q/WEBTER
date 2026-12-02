package com.webter.domain.user.dto;

import com.webter.domain.user.validation.PublicIdPolicy;

/** 아이디 형식(정책서 2.1). 프론트의 입력 검사(domain/validation.ts)와 같은 규칙이다. 닉네임은 {@link ValidNickname}. */
public final class UserPatterns {

	/** 공개 아이디 입력 형식. 규칙은 {@link PublicIdPolicy}에 있다. 저장할 때는 소문자로 바꾼다. */
	public static final String USERNAME = PublicIdPolicy.INPUT_REGEX;

	private UserPatterns() {
	}

}
