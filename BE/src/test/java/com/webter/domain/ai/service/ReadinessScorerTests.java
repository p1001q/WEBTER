package com.webter.domain.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.webter.domain.ai.fetch.HtmlExtractor;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReadinessScorerTests {

	@Test
	void unreadablePageHasNoScore() {
		assertThat(ReadinessScorer.score(null)).isNull();
	}

	@Test
	void wellPreparedPageScoresFull() {
		String body = "웹 서비스를 소개하는 충분히 긴 본문입니다. ".repeat(20);
		var page = new HtmlExtractor.Page("웹터 - 웹이 모이는 터", "웹 서비스를 설치 없이 만나보는 공간으로 누구나 쉽게 찾아볼 수 있어요.",
				"웹터", "웹이 모이는 터", "웹터", List.of("https://x.test/og.png"), List.of("웹터"), body);
		var r = ReadinessScorer.score(page);
		assertThat(r.score()).isEqualTo(100);
		assertThat(r.missing()).isEmpty();
	}

	@Test
	void barePageListsWhatIsMissing() {
		var page = new HtmlExtractor.Page("Vite App", null, null, null, null, List.of(), List.of(), "");
		var r = ReadinessScorer.score(page);
		assertThat(r.score()).isZero();
		assertThat(r.missing()).contains("페이지 제목", "대표 이미지(og:image)", "읽을 수 있는 본문 글");
	}

}
