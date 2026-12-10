package com.webter.domain.servicenews.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ServiceNewsErrorCode implements ErrorCode {

	OWN_SERVICE(HttpStatus.FORBIDDEN, "SERVICE_NEWS_403_01", "내 서비스나 소속 팀의 서비스는 새소식 알림을 받을 수 없습니다."),
	RESTRICTED(HttpStatus.FORBIDDEN, "SERVICE_NEWS_403_02", "지금은 새소식 알림을 설정할 수 없는 계정입니다."),
	SERVICE_NOT_FOUND(HttpStatus.NOT_FOUND, "SERVICE_NEWS_404_01", "서비스를 찾을 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
