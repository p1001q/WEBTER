package com.webter.domain.analytics.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AnalyticsEventErrorCode implements ErrorCode {

	INVALID_EVENT(HttpStatus.BAD_REQUEST, "ANALYTICS_EVENT_400_01", "이벤트 제목은 1~60자, 설명은 500자 이내로 입력해 주세요."),
	INVALID_DATE(HttpStatus.BAD_REQUEST, "ANALYTICS_EVENT_400_02", "이벤트 날짜는 2000-01-01부터 오늘(KST)까지만 선택할 수 있습니다."),
	INVALID_COMPARE(HttpStatus.BAD_REQUEST, "ANALYTICS_EVENT_400_03", "비교할 이벤트를 다시 선택해 주세요. 서로 다른 날짜의 이벤트 두 개가 필요합니다."),
	EVENT_NOT_FOUND(HttpStatus.NOT_FOUND, "ANALYTICS_EVENT_404_01", "이벤트를 찾을 수 없습니다."),
	EVENT_LIMIT(HttpStatus.CONFLICT, "ANALYTICS_EVENT_409_01", "이벤트는 서비스당 최대 100개까지 등록할 수 있습니다."),
	COMPARE_NOT_AVAILABLE(HttpStatus.CONFLICT, "ANALYTICS_EVENT_409_02", "비교 기간의 실제 데이터가 부족해 이 이벤트로는 비교하거나 리포트를 만들 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
