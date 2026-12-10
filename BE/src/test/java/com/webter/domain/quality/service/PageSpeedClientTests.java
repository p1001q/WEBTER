package com.webter.domain.quality.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.webter.domain.quality.service.PageSpeedClient.MeasureException;
import com.webter.domain.quality.service.PageSpeedClient.Measurement;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

// 실제 PageSpeed 응답(축약)에서 네 범주 점수·지표·권장사항·측정 정보를 정리하는지, 실패 응답이 점수 없는 실패가 되는지 확인한다.
class PageSpeedClientTests {

	static String sample() throws Exception {
		return new ClassPathResource("quality/psi-sample.json").getContentAsString(StandardCharsets.UTF_8);
	}

	@Test
	void parsesFourCategoriesMetricsAndMeasurementInfo() throws Exception {
		Measurement m = PageSpeedClient.parse(sample(), "https://example.com");
		assertThat(m.scores().performance()).isBetween(0, 100);
		assertThat(m.scores().accessibility()).isNotNull();
		assertThat(m.scores().bestPractices()).isNotNull();
		assertThat(m.scores().seo()).isNotNull();
		assertThat(m.details().metrics()).extracting(x -> x.id()).contains("first-contentful-paint", "largest-contentful-paint");
		assertThat(m.details().fetchedAt()).isNotBlank();
		assertThat(m.details().formFactor()).isEqualTo("mobile");
		assertThat(m.details().detailUrl()).startsWith("https://pagespeed.web.dev/analysis?url=https%3A%2F%2Fexample.com");
	}

	@Test
	void recommendationsOnlyIncludeFailingScoredAuditsWithinTheCap() throws Exception {
		Measurement m = PageSpeedClient.parse(sample(), "https://example.com");
		assertThat(m.details().recommendations()).isNotEmpty();
		assertThat(m.details().recommendations().stream().filter(x -> x.category().equals("seo")).count())
			.isLessThanOrEqualTo(PageSpeedClient.MAX_PER_CATEGORY);
	}

	@Test
	void runtimeErrorsAndGarbageAreFailuresNotZeroScores() {
		assertThatThrownBy(() -> PageSpeedClient.parse("{\"lighthouseResult\":{\"runtimeError\":{\"code\":\"FAILED_DOCUMENT_REQUEST\"}}}", "u"))
			.isInstanceOf(MeasureException.class);
		assertThatThrownBy(() -> PageSpeedClient.parse("not json", "u")).isInstanceOf(MeasureException.class);
		assertThatThrownBy(() -> PageSpeedClient.parse("{}", "u")).isInstanceOf(MeasureException.class);
	}

}
