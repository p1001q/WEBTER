package com.webter.domain.nubi.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 누비 대화 오류. 공통 AI 계층의 오류를 누비 화면에 맞는 안내로 바꾼다(등록 자동 채우기용 문구를 쓰지 않는다). */
@Getter
@RequiredArgsConstructor
public enum NubiErrorCode implements ErrorCode {

	INVALID_INPUT(HttpStatus.BAD_REQUEST, "NUBI_400_01", "질문을 확인해 주세요. 한 번에 200자까지 보낼 수 있어요."),
	IN_PROGRESS(HttpStatus.CONFLICT, "NUBI_409_01", "이전 질문에 답하는 중이에요. 잠시만 기다려 주세요."),
	DAILY_LIMIT(HttpStatus.TOO_MANY_REQUESTS, "NUBI_429_01",
			"오늘 나눌 수 있는 대화를 모두 사용했어요. 한국 시간 기준 매일 0시에 다시 채워져요."),
	AI_PAUSED(HttpStatus.TOO_MANY_REQUESTS, "NUBI_429_02", "지금은 누비가 말로 답해 드릴 수 없어요. 서비스는 그대로 이용하실 수 있어요."),
	BUSY(HttpStatus.TOO_MANY_REQUESTS, "NUBI_429_03", "지금 대화 요청이 많아요. 잠시 후 다시 시도해 주세요."),
	PROVIDER_FAILED(HttpStatus.BAD_GATEWAY, "NUBI_502_01", "답을 가져오지 못했어요. 횟수는 차감되지 않았어요. 다시 시도해 주세요."),
	UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "NUBI_503_01", "지금은 대화할 수 없어요.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
