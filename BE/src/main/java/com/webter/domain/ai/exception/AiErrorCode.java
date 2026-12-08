package com.webter.domain.ai.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AiErrorCode implements ErrorCode {

	INVALID_INPUT(HttpStatus.BAD_REQUEST, "AI_400_01", "입력을 확인해 주세요."),
	UNREACHABLE_URL(HttpStatus.BAD_REQUEST, "AI_400_02", "배포 URL에 접속하거나 내용을 읽을 수 없어요. 주소를 확인해 주세요."),

	DAILY_LIMIT(HttpStatus.TOO_MANY_REQUESTS, "AI_429_01",
			"오늘 쓸 수 있는 횟수를 모두 사용했어요. 한국 시간 기준 매일 0시에 다시 채워져요."),
	BUDGET_EXHAUSTED(HttpStatus.TOO_MANY_REQUESTS, "AI_429_02",
			"이번 달 AI 사용량이 모두 소진되어 지금은 AI 분석을 할 수 없어요. 직접 입력해 계속 등록할 수 있어요."),
	SYSTEM_BUSY(HttpStatus.TOO_MANY_REQUESTS, "AI_429_03", "지금 요청이 많아요. 잠시 후 다시 시도해 주세요."),

	NOT_MANAGER(HttpStatus.NOT_FOUND, "AI_404_01", "서비스를 찾을 수 없어요."),

	PROVIDER_FAILED(HttpStatus.BAD_GATEWAY, "AI_502_01",
			"AI 분석에 실패했어요. 횟수는 차감되지 않았어요. 다시 시도하거나 직접 입력해 주세요."),
	CHECK_FAILED(HttpStatus.BAD_GATEWAY, "AI_502_02",
			"Launch Check를 실행하지 못했어요. 횟수는 차감되지 않았어요. 잠시 후 다시 시도해 주세요. 서비스 등록에는 영향이 없어요."),
	DISABLED(HttpStatus.SERVICE_UNAVAILABLE, "AI_503_02", "현재 사용할 수 없어요. 직접 입력해 계속 등록할 수 있어요."),
	UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "AI_503_01", "지금은 이 기능을 사용할 수 없어요. 직접 입력해 계속 등록할 수 있어요.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
