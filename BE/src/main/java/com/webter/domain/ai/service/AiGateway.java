package com.webter.domain.ai.service;

import com.webter.domain.ai.config.AiProperties;
import com.webter.domain.ai.exception.AiErrorCode;
import com.webter.domain.ai.provider.AiProvider;
import com.webter.domain.ai.provider.AiProviderException;
import com.webter.domain.ai.provider.AiRequest;
import com.webter.domain.ai.provider.AiResponse;
import com.webter.global.exception.BusinessException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI·진단 호출의 공통 진입점(다른 기능도 재사용한다). 순서는 다음과 같다.
 * 시스템 전체 동시 실행·분당 호출 제한 → 회원 일일 한도·월 예산 예약 → 실제 호출 → 비용 확정 또는 횟수 복원.
 * 입력·응답 원문은 저장하거나 기록하지 않고, 운영 로그에는 기능·결과·토큰·비용만 남긴다.
 */
@Slf4j
@Service
public class AiGateway {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final BigDecimal MILLION = new BigDecimal("1000000");

	private final AiUsageService usage;
	private final AiProvider provider;
	private final AiAccess access;
	private final AiProperties properties;
	private final Semaphore concurrency;
	private final Deque<Long> recentCalls = new ArrayDeque<>();
	private final java.util.function.LongSupplier nanoClock;

	@org.springframework.beans.factory.annotation.Autowired
	public AiGateway(AiUsageService usage, AiProvider provider, AiProperties properties, AiAccess access) {
		this(usage, provider, properties, access, System::nanoTime);
	}

	AiGateway(AiUsageService usage, AiProvider provider, AiProperties properties, AiAccess access,
			java.util.function.LongSupplier nanoClock) {
		this.access = access;
		this.usage = usage;
		this.provider = provider;
		this.properties = properties;
		this.concurrency = new Semaphore(properties.maxConcurrent());
		this.nanoClock = nanoClock;
	}

	/** 구조화 JSON 응답. 성공하면 파싱한 JSON을, 실패하면 {@link BusinessException}을 던진다(실패는 횟수 미차감). */
	public JsonNode generateJson(UUID userId, AiFeature feature, AiRequest request) {
		access.require(userId, feature);
		if (!provider.available()) {
			throw new BusinessException(AiErrorCode.UNAVAILABLE);
		}
		BigDecimal estimate = estimate(request);
		return execute(userId, feature, estimate, () -> {
			AiResponse response = provider.generateJson(request);
			JsonNode parsed;
			try {
				parsed = JSON.readTree(response.json());
			}
			catch (RuntimeException ex) {
				throw new AiProviderException("INVALID_JSON", response.inputTokens(), response.outputTokens());
			}
			if (parsed == null || !parsed.isObject()) {
				throw new AiProviderException("INVALID_JSON", response.inputTokens(), response.outputTokens());
			}
			return new Outcome<>(parsed, response.inputTokens(), response.outputTokens(), cost(response.inputTokens(), response.outputTokens()));
		});
	}

	/** 호출 결과와 사용량. 비용은 예산에 반영하는 기능에서만 쓰인다. */
	public record Outcome<T>(T value, int inputTokens, int outputTokens, BigDecimal cost) {
		public static <T> Outcome<T> free(T value) {
			return new Outcome<>(value, 0, 0, BigDecimal.ZERO);
		}
	}

	@FunctionalInterface
	public interface Call<T> {
		Outcome<T> run() throws AiProviderException;
	}

	/**
	 * 임의의 외부 호출(AI 생성, 진단 등)을 같은 한도·예산·원장 규칙으로 실행한다.
	 * 호출이 {@link AiProviderException}을 던지면 횟수를 돌려주고 {@link AiErrorCode#PROVIDER_FAILED}로 알린다.
	 */
	public <T> T execute(UUID userId, AiFeature feature, BigDecimal estimatedCost, Call<T> call) {
		return execute(userId, feature, estimatedCost, call, AiErrorCode.PROVIDER_FAILED);
	}

	public <T> T execute(UUID userId, AiFeature feature, BigDecimal estimatedCost, Call<T> call,
			AiErrorCode failure) {
		access.require(userId, feature);
		admit();
		try {
			AiUsageService.Reservation reservation;
			usage.sweepStale();
			try {
				reservation = usage.reserve(userId, feature, estimatedCost, provider.model());
			}
			catch (BusinessException ex) {
				log.info("ai blocked feature={} code={}", feature.key(), ex.getErrorCode().getCode());
				throw ex;
			}
			countCall();
			try {
				Outcome<T> outcome = call.run();
				usage.succeed(reservation, outcome.inputTokens(), outcome.outputTokens(), outcome.cost());
				log.info("ai ok feature={} in={} out={} costKrw={}", feature.key(), outcome.inputTokens(),
						outcome.outputTokens(), outcome.cost());
				return outcome.value();
			}
			catch (AiProviderException ex) {
				usage.fail(reservation, ex.reason(), ex.inputTokens(), ex.outputTokens(),
						cost(ex.inputTokens(), ex.outputTokens()));
				log.warn("ai failed feature={} reason={}", feature.key(), ex.reason());
				throw new BusinessException(failure);
			}
			catch (RuntimeException ex) {
				usage.fail(reservation, "INTERNAL", 0, 0, BigDecimal.ZERO);
				log.warn("ai failed feature={} reason=INTERNAL type={}", feature.key(), ex.getClass().getSimpleName());
				throw ex;
			}
		}
		finally {
			concurrency.release();
		}
	}

	/** 시스템 전체 동시 실행 수와 분당 호출 수를 제한한다. 통과하면 동시 실행 자리를 하나 잡는다(호출 끝에 반환). */
	private void admit() {
		synchronized (recentCalls) {
			long now = nanoClock.getAsLong();
			long window = 60_000_000_000L;
			while (!recentCalls.isEmpty() && now - recentCalls.peekFirst() > window) {
				recentCalls.pollFirst();
			}
			if (recentCalls.size() >= properties.maxCallsPerMinute() || !concurrency.tryAcquire()) {
				throw new BusinessException(AiErrorCode.SYSTEM_BUSY);
			}
		}
	}

	/** 한도·예산을 통과해 실제로 호출하는 요청만 분당 호출 수에 센다(막힌 요청이 시스템 여유를 줄이지 않게). */
	private void countCall() {
		synchronized (recentCalls) {
			recentCalls.addLast(nanoClock.getAsLong());
		}
	}

	/** 요청 크기에서 최악의 비용을 추정한다. 한글은 글자당 약 1토큰으로 넉넉히 잡아 실제보다 높게 예약한다. */
	BigDecimal estimate(AiRequest request) {
		int chars = len(request.systemInstruction()) + len(request.publicMaterial()) + len(request.userInput());
		return cost(chars + 200, request.maxOutputTokens());
	}

	BigDecimal cost(int inputTokens, int outputTokens) {
		return properties.inputPriceKrwPerMillion().multiply(BigDecimal.valueOf(inputTokens))
			.add(properties.outputPriceKrwPerMillion().multiply(BigDecimal.valueOf(outputTokens)))
			.divide(MILLION, 4, RoundingMode.UP);
	}

	private static int len(String s) {
		return s == null ? 0 : s.length();
	}

}
