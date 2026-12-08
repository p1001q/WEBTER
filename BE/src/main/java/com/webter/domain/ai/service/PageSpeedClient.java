package com.webter.domain.ai.service;

import com.webter.domain.ai.config.AiProperties;
import com.webter.domain.ai.dto.LaunchCheckDtos.Metric;
import com.webter.domain.ai.dto.LaunchCheckDtos.Recommendation;
import com.webter.domain.ai.dto.LaunchCheckDtos.Result;
import com.webter.domain.ai.dto.LaunchCheckDtos.Scores;
import com.webter.domain.ai.provider.AiProviderException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Google PageSpeed Insights API(Lighthouse) 호출과 결과 정리. 성능·접근성·권장사항·SEO 네 범주를 명시적으로 요청한다.
 * 키는 서버 설정에서만 읽고 응답·오류에 담지 않는다. 진단 대상 주소는 호출 전에 서비스 주소 규칙과 접속·유해성 검사를 통과한 값이다.
 */
@Component
public class PageSpeedClient {

	private static final String ENDPOINT = "https://www.googleapis.com/pagespeedonline/v5/runPagespeed";
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final List<String> METRICS = List.of("first-contentful-paint", "largest-contentful-paint",
			"total-blocking-time", "cumulative-layout-shift", "speed-index");
	private static final Set<String> SKIP_MODES = Set.of("informative", "manual", "notApplicable", "error");
	static final int MAX_PER_CATEGORY = 6;

	private final AiProperties properties;
	private final RestClient client;

	public PageSpeedClient(AiProperties properties) {
		this.properties = properties;
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
		factory.setReadTimeout(Duration.ofSeconds(80));
		this.client = RestClient.builder().requestFactory(factory).build();
	}

	public boolean available() {
		return properties.pagespeedConfigured();
	}

	/** 진단을 실행한다. 실패하면 사유 코드만 담은 예외를 던진다(횟수 복원은 호출한 쪽 게이트웨이가 처리). */
	public Result run(String url, String device) throws AiProviderException {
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
			.build(java.util.Map.of("url", url, "key", properties.pagespeedApiKey()));
		String raw;
		try {
			raw = client.get().uri(uri).retrieve().body(String.class);
		}
		catch (org.springframework.web.client.RestClientResponseException ex) {
			throw new AiProviderException("PSI_HTTP_" + ex.getStatusCode().value());
		}
		catch (RuntimeException ex) {
			throw new AiProviderException("PSI_CONNECTION");
		}
		return parse(raw, url, device);
	}

	static Result parse(String raw, String url, String device) throws AiProviderException {
		JsonNode root;
		try {
			root = JSON.readTree(raw);
		}
		catch (RuntimeException ex) {
			throw new AiProviderException("PSI_BAD_RESPONSE");
		}
		JsonNode lh = root.path("lighthouseResult");
		if (lh.isMissingNode() || !lh.path("runtimeError").isMissingNode()) {
			throw new AiProviderException("PSI_RUNTIME_ERROR");
		}
		JsonNode categories = lh.path("categories");
		Scores scores = new Scores(score(categories, "performance"), score(categories, "accessibility"),
				score(categories, "best-practices"), score(categories, "seo"));
		if (scores.performance() == null && scores.accessibility() == null && scores.bestPractices() == null
				&& scores.seo() == null) {
			throw new AiProviderException("PSI_NO_SCORES");
		}
		JsonNode audits = lh.path("audits");
		List<Metric> metrics = new ArrayList<>();
		for (String id : METRICS) {
			JsonNode audit = audits.path(id);
			if (audit.isMissingNode()) continue;
			metrics.add(new Metric(id, audit.path("title").asString(""), audit.path("displayValue").asString(""),
					audit.path("score").isNumber() ? (int) Math.round(audit.path("score").asDouble() * 100) : null));
		}
		List<Recommendation> recommendations = recommendations(categories, audits);
		String form = lh.path("configSettings").path("formFactor").asString("mobile");
		String encoded = URLEncoder.encode(url, StandardCharsets.UTF_8);
		return new Result(url, device, lh.path("fetchTime").asString(""), lh.path("lighthouseVersion").asString(""),
				form, lh.path("environment").path("networkUserAgent").asString(""), scores, metrics, recommendations,
				"https://pagespeed.web.dev/analysis?url=" + encoded + "&form_factor=" + form,
				"Google PageSpeed Insights (Lighthouse)", false, null);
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
