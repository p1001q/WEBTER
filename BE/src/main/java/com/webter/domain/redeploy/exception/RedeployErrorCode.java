package com.webter.domain.redeploy.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum RedeployErrorCode implements ErrorCode {

	OWN_SERVICE(HttpStatus.FORBIDDEN, "REDEPLOY_403_01", "내 서비스나 소속 팀의 서비스에는 다시 쓰고 싶다는 요청을 보낼 수 없습니다."),
	RESTRICTED(HttpStatus.FORBIDDEN, "REDEPLOY_403_02", "지금은 다시 쓰고 싶다는 요청을 보낼 수 없는 계정입니다."),
	SERVICE_NOT_FOUND(HttpStatus.NOT_FOUND, "REDEPLOY_404_01", "서비스를 찾을 수 없습니다."),
	NOT_STOPPED(HttpStatus.CONFLICT, "REDEPLOY_409_01", "운영 중지 상태인 서비스에만 다시 쓰고 싶다는 요청을 보낼 수 있습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
