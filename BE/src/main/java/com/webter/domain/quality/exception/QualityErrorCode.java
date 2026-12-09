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
	MEASURE_UNREACHABLE(HttpStatus.UNPROCESSABLE_ENTITY, "QUALITY_422_01",
			"Google이 이 주소를 열어 측정하지 못했어요. 로그인이 필요하거나 외부에서 접근할 수 없는 주소, 또는 응답이 없는 주소일 수 있어요. 누구나 열 수 있는 배포 주소인지 확인해 주세요."),
	MEASURE_BUSY(HttpStatus.BAD_GATEWAY, "QUALITY_502_02",
			"측정 서비스(Google PageSpeed)가 지금 요청을 처리하지 못해요. 잠시 뒤에 다시 시도해 주세요."),
	MEASURE_FAILED(HttpStatus.BAD_GATEWAY, "QUALITY_502_01", "측정하지 못했어요. 점수는 표시하지 않아요. 잠시 뒤에 다시 시도해 주세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
