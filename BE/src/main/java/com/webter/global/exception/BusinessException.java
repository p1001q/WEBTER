package com.webter.global.exception;

import lombok.Getter;

/** 업무 규칙 위반을 알리는 예외. GlobalExceptionHandler가 ErrorCode에 맞는 오류 응답으로 바꾼다. */
@Getter
public class BusinessException extends RuntimeException {

	private final ErrorCode errorCode;

	public BusinessException(ErrorCode errorCode) {
		super(errorCode.getMessage());
		this.errorCode = errorCode;
	}

	/** 오류 코드의 기본 문구 대신 상황에 맞는 안내(예: 다시 시도할 수 있는 시점)를 응답에 담을 때 쓴다. */
	public BusinessException(ErrorCode errorCode, String message) {
		super(message);
		this.errorCode = errorCode;
	}

}
