package com.webter.domain.wallet.service;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 토스페이먼츠 API 호출(HTTP Basic: 시크릿 키 + ":"). 테스트 키(test_ 로 시작)일 때만 켜지고 실제 키는 쓰지 않는다.
 * 같은 요청의 재시도는 Idempotency-Key 헤더로 토스에서도 한 번만 처리된다. 시크릿 키는 로그·오류 문구에 남기지 않는다.
 */
@Component
public class HttpTossPaymentsClient implements TossPaymentsClient {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final RestClient http;

	private final boolean enabled;

	public HttpTossPaymentsClient(@Value("${app.toss.secret-key:}") String secretKey,
			@Value("${app.toss.base-url:https://api.tosspayments.com}") String baseUrl) {
		// 실제 현금 결제는 비활성: 테스트 키가 아니면 호출하지 않는다
		this.enabled = secretKey != null && secretKey.startsWith("test_");
		var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
		factory.setReadTimeout(Duration.ofSeconds(10));
		String basic = enabled ? Base64.getEncoder().encodeToString((secretKey + ":").getBytes(StandardCharsets.UTF_8)) : "";
		this.http = RestClient.builder()
			.baseUrl(baseUrl)
			.requestFactory(factory)
			.defaultHeader(HttpHeaders.AUTHORIZATION, "Basic " + basic)
			.build();
	}

	@Override
	public boolean enabled() {
		return enabled;
	}

	@Override
	public Payment confirm(String paymentKey, String orderId, long amount, String idempotencyKey) {
		return call(() -> http.post()
			.uri("/v1/payments/confirm")
			.contentType(MediaType.APPLICATION_JSON)
			.header("Idempotency-Key", idempotencyKey)
			.body(Map.of("paymentKey", paymentKey, "orderId", orderId, "amount", amount))
			.retrieve()
			.body(String.class));
	}

	@Override
	public Payment findByOrderId(String orderId) {
		return call(() -> http.get().uri("/v1/payments/orders/{orderId}", orderId).retrieve().body(String.class));
	}

	@Override
	public Payment cancel(String paymentKey, String reason, String idempotencyKey) {
		return call(() -> http.post()
			.uri("/v1/payments/{paymentKey}/cancel", paymentKey)
			.contentType(MediaType.APPLICATION_JSON)
			.header("Idempotency-Key", idempotencyKey)
			.body(Map.of("cancelReason", reason))
			.retrieve()
			.body(String.class));
	}

	private Payment call(java.util.function.Supplier<String> request) {
		if (!enabled) {
			throw new Rejected("DISABLED", "테스트 결제를 사용할 수 없습니다.");
		}
		try {
			JsonNode n = JSON.readTree(request.get());
			return new Payment(n.path("paymentKey").asString(""), n.path("orderId").asString(""), n.path("status").asString(""),
					n.path("totalAmount").asLong(-1));
		}
		catch (RestClientResponseException e) {
			if (e.getStatusCode().is5xxServerError()) {
				throw new Unavailable("토스 서버 오류 " + e.getStatusCode().value(), null);
			}
			String code = "UNKNOWN";
			String message = "결제가 거절되었습니다.";
			try {
				JsonNode n = JSON.readTree(e.getResponseBodyAsString());
				code = n.path("code").asString(code);
				message = n.path("message").asString(message);
			}
			catch (RuntimeException ignored) {
				// 본문을 해석하지 못하면 기본 값을 쓴다
			}
			throw new Rejected(code, message);
		}
		catch (ResourceAccessException e) {
			throw new Unavailable("토스 연결 실패", null);
		}
	}

}
