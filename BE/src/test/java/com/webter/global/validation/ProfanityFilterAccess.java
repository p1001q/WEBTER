package com.webter.global.validation;

/** 다른 패키지의 시험이 목록의 단어를 글에 쓰지 않고 가져다 쓰기 위한 시험용 접근자. */
public final class ProfanityFilterAccess {

	private ProfanityFilterAccess() {
	}

	public static String firstWord(ProfanityFilter filter) {
		return filter.words().get(0);
	}

}
