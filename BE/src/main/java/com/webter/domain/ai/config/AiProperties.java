package com.webter.domain.ai.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AI·진단 설정(app.ai). 키는 환경변수로만 받고 서버 밖으로 내보내지 않는다.
 * 단가(원/100만 토큰)는 비용 예약·누적 계산에 쓰는 설정값이며 공급자 가격표가 바뀌면 환경변수로 조정한다.
 */
@ConfigurationProperties("app.ai")
public record AiProperties(String geminiApiKey, String model, BigDecimal inputPriceKrwPerMillion,
		BigDecimal outputPriceKrwPerMillion, BigDecimal monthlyBudgetKrw, int maxConcurrent, int maxCallsPerMinute,
		int requestTimeoutSeconds, String pagespeedApiKey, int cacheHours) {

	public AiProperties {
		if (model == null || model.isBlank()) model = "gemini-3.1-flash-lite";
		if (inputPriceKrwPerMillion == null) inputPriceKrwPerMillion = new BigDecimal("450");
		if (outputPriceKrwPerMillion == null) outputPriceKrwPerMillion = new BigDecimal("2700");
		if (monthlyBudgetKrw == null) monthlyBudgetKrw = new BigDecimal("20000");
		if (maxConcurrent <= 0) maxConcurrent = 4;
		if (maxCallsPerMinute <= 0) maxCallsPerMinute = 30;
		if (requestTimeoutSeconds <= 0) requestTimeoutSeconds = 40;
		if (cacheHours <= 0) cacheHours = 24;
	}

	public boolean geminiConfigured() {
		return geminiApiKey != null && !geminiApiKey.isBlank();
	}

	public boolean pagespeedConfigured() {
		return pagespeedApiKey != null && !pagespeedApiKey.isBlank();
	}

}
