package com.webter.domain.user.service;

import com.webter.domain.user.exception.UserErrorCode;
import com.webter.global.exception.BusinessException;
import java.util.regex.Pattern;

/** 프로필 연락 이메일 검증. 프론트의 입력 검사(domain/contactEmail.ts)와 같은 규칙이다. */
public final class ContactEmails {

	static final int MAX_LENGTH = 254;

	private static final String LABEL = "[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?";

	private static final Pattern FORMAT = Pattern
		.compile("[A-Za-z0-9._%+-]{1,64}@(?:" + LABEL + "\\.)+[A-Za-z]{2,}");

	private ContactEmails() {
	}

	/** 앞뒤 공백을 지운 주소. 비어 있으면 null이다. */
	public static String normalize(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String email = raw.strip();
		if (email.length() > MAX_LENGTH || !FORMAT.matcher(email).matches()) {
			throw new BusinessException(UserErrorCode.INVALID_CONTACT_EMAIL);
		}
		return email;
	}

}
