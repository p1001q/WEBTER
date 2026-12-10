package com.webter.domain.quality.service;

import com.webter.domain.quality.dto.QualityDtos.Details;
import com.webter.domain.quality.dto.QualityDtos.Metric;
import com.webter.domain.quality.dto.QualityDtos.Recommendation;
import com.webter.domain.quality.dto.QualityDtos.Scores;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Google PageSpeed Insights API(Lighthouse) 호출과 결과 정리. 성능·접근성·권장사항·SEO 네 범주를 명시적으로 요청한다.
 * 키는 서버 설정(PAGESPEED_API_KEY)에서만 읽고 응답·로그·오류에 담지 않는다.
 */
@Component
public class PageSpeedClient {

	/** 측정 결과 한 건. */
	public record Measurement(Scores scores, Details details) {
	}

	/** 측정 실패. 사유 코드만 담는다(키·원문 없음). */
	public static class MeasureException extends Exception {

		public MeasureException(String code) {
			super(code);
		}

	}

	private static final String ENDPOINT = "https://www.googleapis.com/pagespeedonline/v5/runPagespeed";
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final List<String> METRICS = List.of("first-contentful-paint", "largest-contentful-paint",
			"total-blocking-time", "cumulative-layout-shift", "speed-index");
	private static final Set<String> SKIP_MODES = Set.of("informative", "manual", "notApplicable", "error");
	static final int MAX_PER_CATEGORY = 5;

	private final String apiKey;
	private final RestClient client;

	public PageSpeedClient(@Value("${PAGESPEED_API_KEY:}") String apiKey) {
		this.apiKey = apiKey;
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
		factory.setReadTimeout(Duration.ofSeconds(90));
		this.client = RestClient.builder().requestFactory(factory).build();
	}

	public boolean available() {
		return apiKey != null && !apiKey.isBlank();
	}

	public Measurement run(String url, String device) throws MeasureException {
		String strategy = "MOBILE".equals(device) ? "mobile" : "desktop";
		var uri = UriComponentsBuilder.fromUriString(ENDPOINT)
			.queryParam("url", "{url}")
			.queryParam("strategy", strategy)
			.queryParam("category", "performance")
			.queryParam("category", "accessibility")
			.queryParam("category", "best-practices")
			.queryParam("category", "seo")
			.queryParam("locale", "ko")
			.queryParam("key", "{key}")
			.encode()
			.build(java.util.Map.of("url", url, "key", apiKey));
		String raw;
		try {
			raw = client.get().uri(uri).retrieve().body(String.class);
		}
		catch (org.springframework.web.client.RestClientResponseException ex) {
			throw new MeasureException("PSI_HTTP_" + ex.getStatusCode().value());
		}
		catch (RuntimeException ex) {
			throw new MeasureException("PSI_CONNECTION");
		}
		return parse(raw, url);
	}

	static Measurement parse(String raw, String url) throws MeasureException {
		JsonNode root;
		try {
			root = JSON.readTree(raw);
		}
		catch (RuntimeException ex) {
			throw new MeasureException("PSI_BAD_RESPONSE");
		}
		JsonNode lh = root.path("lighthouseResult");
		if (lh.isMissingNode() || !lh.path("runtimeError").isMissingNode()) {
			throw new MeasureException("PSI_RUNTIME_ERROR");
		}
		JsonNode categories = lh.path("categories");
		Scores scores = new Scores(score(categories, "performance"), score(categories, "accessibility"),
				score(categories, "best-practices"), score(categories, "seo"));
		if (scores.performance() == null && scores.accessibility() == null && scores.bestPractices() == null
				&& scores.seo() == null) {
			throw new MeasureException("PSI_NO_SCORES");
		}
		JsonNode audits = lh.path("audits");
		List<Metric> metrics = new ArrayList<>();
		for (String id : METRICS) {
			JsonNode audit = audits.path(id);
			if (audit.isMissingNode()) continue;
			metrics.add(new Metric(id, audit.path("title").asString(""), audit.path("displayValue").asString(""),
					audit.path("score").isNumber() ? (int) Math.round(audit.path("score").asDouble() * 100) : null));
		}
		String form = lh.path("configSettings").path("formFactor").asString("mobile");
		String encoded = URLEncoder.encode(url, StandardCharsets.UTF_8);
		return new Measurement(scores,
				new Details(lh.path("fetchTime").asString(""), lh.path("lighthouseVersion").asString(""), form,
						lh.path("environment").path("networkUserAgent").asString(""), metrics,
						recommendations(categories, audits),
						"https://pagespeed.web.dev/analysis?url=" + encoded + "&form_factor=" + form));
	}

	private static Integer score(JsonNode categories, String key) {
		JsonNode s = categories.path(key).path("score");
		return s.isNumber() ? (int) Math.round(s.asDouble() * 100) : null;
	}

	private static List<Recommendation> recommendations(JsonNode categories, JsonNode audits) {
		record Candidate(String category, String id, double weight, double score, String title, String display) {
		}
		List<Recommendation> out = new ArrayList<>();
		for (String category : List.of("performance", "accessibility", "best-practices", "seo")) {
			List<Candidate> found = new ArrayList<>();
			for (JsonNode ref : categories.path(category).path("auditRefs")) {
				String id = ref.path("id").asString("");
				JsonNode audit = audits.path(id);
				if (audit.isMissingNode() || !audit.path("score").isNumber()) continue;
				if (SKIP_MODES.contains(audit.path("scoreDisplayMode").asString(""))) continue;
				double score = audit.path("score").asDouble();
				if (score >= 0.9) continue;
				found.add(new Candidate(category, id, ref.path("weight").asDouble(0), score,
						audit.path("title").asString(""), audit.path("displayValue").asString("")));
			}
			found.sort(Comparator.comparingDouble(Candidate::weight).reversed().thenComparingDouble(Candidate::score));
			for (Candidate c : found.stream().limit(MAX_PER_CATEGORY).toList()) {
				out.add(new Recommendation(c.category(), c.id(), c.title(), c.display()));
			}
		}
		return out;
	}

}
