package com.webter.domain.quality.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum QualityErrorCode implements ErrorCode {

	NOT_MAKER(HttpStatus.FORBIDDEN, "QUALITY_403_01", "서비스를 만든 제작자만 품질 진단을 볼 수 있어요."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "QUALITY_404_01", "서비스를 찾을 수 없어요."),
	NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "QUALITY_503_01", "품질 진단이 아직 준비되지 않았어요. 운영진이 설정하면 사용할 수 있어요."),
	TOO_SOON(HttpStatus.TOO_MANY_REQUESTS, "QUALITY_429_01", "방금 측정했어요. 잠시 뒤에 다시 시도해 주세요."),
	SERVICE_LIMIT(HttpStatus.TOO_MANY_REQUESTS, "QUALITY_429_02", "이 서비스의 오늘 측정 횟수를 모두 썼어요. 내일 다시 측정할 수 있어요."),
	SYSTEM_LIMIT(HttpStatus.TOO_MANY_REQUESTS, "QUALITY_429_03", "지금은 측정 요청이 많아요. 잠시 뒤에 다시 시도해 주세요."),
	IN_PROGRESS(HttpStatus.CONFLICT, "QUALITY_409_01", "이미 측정하고 있어요. 끝날 때까지 기다려 주세요."),
	MEASURE_FAILED(HttpStatus.BAD_GATEWAY, "QUALITY_502_01", "측정하지 못했어요. 점수는 표시하지 않아요. 잠시 뒤에 다시 시도해 주세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
