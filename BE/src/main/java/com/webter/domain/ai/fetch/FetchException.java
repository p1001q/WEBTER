package com.webter.domain.ai.fetch;

/** 안전하게 가져오지 못한 경우. 사유는 코드로만 알린다(대상 내용·주소는 담지 않는다). */
public class FetchException extends Exception {

	public enum Reason {
		INVALID_URL, BLOCKED_ADDRESS, BLOCKED_HOST, TOO_MANY_REDIRECTS, BAD_STATUS, UNSUPPORTED_TYPE, TOO_LARGE,
		TIMEOUT, NETWORK, BUSY
	}

	private final Reason reason;

	public FetchException(Reason reason) {
		super(reason.name());
		this.reason = reason;
	}

	public Reason reason() { return reason; }

}
