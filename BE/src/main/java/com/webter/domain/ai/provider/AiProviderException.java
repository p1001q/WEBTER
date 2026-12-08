package com.webter.domain.ai.provider;

/** 공급자 호출 실패. 원문·키는 담지 않고 짧은 사유 코드만 담는다. 토큰이 이미 쓰였으면 사용량을 함께 알린다. */
public class AiProviderException extends Exception {

	private final String reason;
	private final int inputTokens;
	private final int outputTokens;

	public AiProviderException(String reason) {
		this(reason, 0, 0);
	}

	public AiProviderException(String reason, int inputTokens, int outputTokens) {
		super(reason);
		this.reason = reason;
		this.inputTokens = inputTokens;
		this.outputTokens = outputTokens;
	}

	public String reason() { return reason; }

	public int inputTokens() { return inputTokens; }

	public int outputTokens() { return outputTokens; }

}
