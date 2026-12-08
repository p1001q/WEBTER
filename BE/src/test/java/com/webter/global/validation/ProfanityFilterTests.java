package com.webter.global.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProfanityFilterTests {

	private final ProfanityFilter filter = new ProfanityFilter();

	@Test
	void 목록의_단어가_들어간_글은_걸러낸다() {
		assertThat(filter.words()).isNotEmpty();
		String word = filter.words().get(0);
		assertThat(filter.contains(word)).isTrue();
		assertThat(filter.contains("앞에 붙인 " + word + " 뒤에 붙인 글")).isTrue();
	}

	@Test
	void 긴_단어에_공백과_기호를_끼워도_걸러낸다() {
		String word = filter.words().stream().filter(w -> w.length() >= 3).findFirst().orElseThrow();
		String spaced = String.join(" . ", word.split(""));
		assertThat(filter.contains(spaced)).isTrue();
		assertThat(filter.contains(word.charAt(0) + "​" + word.substring(1))).isTrue();
	}

	@Test
	void 일상적인_문장은_통과한다() {
		for (String text : new String[] { "사이드 프로젝트로 만든 미니게임 모음입니다", "유모차 대여 정보를 모아 보여 줘요", "동네 날씨 일기와 가계부 한 장",
				"처음 만들어 본 서비스예요. 피드백 환영합니다!", "" }) {
			assertThat(filter.contains(text)).as(text).isFalse();
		}
		assertThat(filter.contains(null)).isFalse();
	}

}
