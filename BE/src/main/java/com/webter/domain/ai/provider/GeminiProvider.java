package com.webter.domain.ai.provider;

import com.webter.domain.ai.config.AiProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gemini Interactions API 구현. 생성 호출은 {@code store=false}로 공급자에 대화를 저장하지 않게 한다.
 * 키는 헤더로만 보내고 오류·로그에는 상태 코드 정도만 남긴다.
 */
@Component
public class GeminiProvider implements AiProvider {

	private static final String ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final AiProperties properties;
	private final RestClient client;

	public GeminiProvider(AiProperties properties) {
		this.properties = properties;
		HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
		factory.setReadTimeout(Duration.ofSeconds(properties.requestTimeoutSeconds()));
		this.client = RestClient.builder().requestFactory(factory).build();
	}

	@Override
	public boolean available() {
		return properties.geminiConfigured();
	}

	@Override
	public String model() {
		return properties.model();
	}

	@Override
	public AiResponse generateJson(AiRequest request) throws AiProviderException {
		if (!available()) throw new AiProviderException("NOT_CONFIGURED");
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", properties.model());
		body.put("input", AiPrompt.compose(request.publicMaterial(), request.userInput()));
		body.put("system_instruction", request.systemInstruction());
		body.put("store", false);
		body.put("generation_config", Map.of("temperature", 0.2, "max_output_tokens", request.maxOutputTokens()));
		body.put("response_format", Map.of("type", "text", "mime_type", "application/json", "schema",
				request.responseSchema()));
		String raw;
		try {
			raw = client.post()
				.uri(ENDPOINT)
				.header("x-goog-api-key", properties.geminiApiKey())
				.header("Api-Revision", "2026-05-20")
				.contentType(MediaType.APPLICATION_JSON)
				.body(JSON.writeValueAsString(body))
				.retrieve()
				.body(String.class);
		}
		catch (org.springframework.web.client.RestClientResponseException ex) {
			throw new AiProviderException("HTTP_" + ex.getStatusCode().value());
		}
		catch (RuntimeException ex) {
			throw new AiProviderException("CONNECTION");
		}
		return parse(raw);
	}

	static AiResponse parse(String raw) throws AiProviderException {
		JsonNode root;
		try {
			root = JSON.readTree(raw);
		}
		catch (RuntimeException ex) {
			throw new AiProviderException("BAD_RESPONSE");
		}
		JsonNode usage = root.path("usage");
		int in = usage.path("total_input_tokens").asInt(0);
		// 생각 토큰도 출력 단가로 청구된다
		int out = usage.path("total_output_tokens").asInt(0) + usage.path("total_thought_tokens").asInt(0);
		StringBuilder text = new StringBuilder();
		for (JsonNode step : root.path("steps")) {
			if (!"model_output".equals(step.path("type").asString(""))) continue;
			for (JsonNode part : step.path("content")) {
				if ("text".equals(part.path("type").asString(""))) text.append(part.path("text").asString(""));
			}
		}
		String status = root.path("status").asString("");
		if (text.isEmpty() || (!status.isEmpty() && !"completed".equals(status))) {
			throw new AiProviderException("EMPTY_OR_INCOMPLETE", in, out);
		}
		return new AiResponse(text.toString(), in, out);
	}


}
