package com.webter.domain.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.webter.domain.ai.dto.LaunchCheckDtos.Result;
import com.webter.domain.ai.provider.AiProviderException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

// 실제 PageSpeed 응답(축약)에서 네 범주 점수·지표·권장사항·측정 정보를 정리하는지 확인한다.
class PageSpeedClientTests {

	static String sample() throws Exception {
		return new ClassPathResource("ai/psi-sample.json").getContentAsString(StandardCharsets.UTF_8);
	}

	@Test
	void parsesFourCategoriesMetricsAndMeasurementInfo() throws Exception {
		Result r = PageSpeedClient.parse(sample(), "https://example.com", "MOBILE");
		assertThat(r.scores().performance()).isBetween(0, 100);
		assertThat(r.scores().accessibility()).isNotNull();
		assertThat(r.scores().bestPractices()).isNotNull();
		assertThat(r.scores().seo()).isNotNull();
		assertThat(r.metrics()).extracting(m -> m.id()).contains("first-contentful-paint", "largest-contentful-paint");
		assertThat(r.fetchedAt()).isNotBlank();
		assertThat(r.lighthouseVersion()).isNotBlank();
		assertThat(r.formFactor()).isEqualTo("mobile");
		assertThat(r.source()).contains("PageSpeed Insights");
		assertThat(r.detailUrl()).startsWith("https://pagespeed.web.dev/analysis?url=https%3A%2F%2Fexample.com");
		assertThat(r.cached()).isFalse();
	}

	@Test
	void recommendationsOnlyIncludeFailingScoredAuditsWithinTheCap() throws Exception {
		Result r = PageSpeedClient.parse(sample(), "https://example.com", "MOBILE");
		assertThat(r.recommendations()).isNotEmpty();
		assertThat(r.recommendations().stream().filter(x -> x.category().equals("seo")).count())
			.isLessThanOrEqualTo(PageSpeedClient.MAX_PER_CATEGORY);
		assertThat(r.recommendations()).allSatisfy(x -> assertThat(x.title()).isNotBlank());
	}

	@Test
	void runtimeErrorsAndGarbageAreFailures() {
		assertThatThrownBy(() -> PageSpeedClient.parse("{\"lighthouseResult\":{\"runtimeError\":{\"code\":\"FAILED_DOCUMENT_REQUEST\"}}}", "u", "MOBILE"))
			.isInstanceOf(AiProviderException.class);
		assertThatThrownBy(() -> PageSpeedClient.parse("not json", "u", "MOBILE")).isInstanceOf(AiProviderException.class);
		assertThatThrownBy(() -> PageSpeedClient.parse("{}", "u", "MOBILE")).isInstanceOf(AiProviderException.class);
	}

}
