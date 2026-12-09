package com.webter.domain.webservice.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ServiceErrorCode implements ErrorCode {

	SERVICE_NOT_FOUND(HttpStatus.NOT_FOUND, "SERVICE_404_01", "서비스를 찾을 수 없습니다."),
	INVALID_SORT(HttpStatus.BAD_REQUEST, "SERVICE_400_01", "정렬 조건이 올바르지 않습니다. 관련도순은 검색어가 필요합니다."),
	INVALID_SERVICE_URL(HttpStatus.BAD_REQUEST, "SERVICE_400_02", "서비스 주소가 올바르지 않습니다. https 주소만 등록할 수 있습니다."),
	SOURCE_HOST_URL(HttpStatus.BAD_REQUEST, "SERVICE_400_03", "배포된 주소를 입력해 주세요. 소스 저장소 주소는 GitHub 링크 칸에 입력할 수 있습니다."),
	INVALID_GITHUB_URL(HttpStatus.BAD_REQUEST, "SERVICE_400_04", "GitHub 저장소 주소만 입력할 수 있습니다."),
	INVALID_CATEGORY(HttpStatus.BAD_REQUEST, "SERVICE_400_05", "선택할 수 없는 서비스 용도가 포함되어 있습니다."),
	INVALID_IMAGE_URL(HttpStatus.BAD_REQUEST, "SERVICE_400_06", "이미지 주소가 올바르지 않습니다."),
	INVALID_TAG(HttpStatus.BAD_REQUEST, "SERVICE_400_07", "태그는 최대 10개이며 한 개당 30자까지 입력할 수 있습니다."),
	STOP_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "SERVICE_400_08", "운영 중지 사유를 입력해 주세요."),
	REGISTRATION_AGREEMENT_REQUIRED(HttpStatus.BAD_REQUEST, "SERVICE_400_09", "등록 확인에 동의해 주세요."),
	INVALID_VERSION(HttpStatus.BAD_REQUEST, "SERVICE_400_10", "버전 기록의 버전·제목·내용을 모두 입력해 주세요."),
	URL_UNREACHABLE(HttpStatus.BAD_REQUEST, "SERVICE_400_11", "웹터 서버에서 이 주소에 연결하지 못했습니다. 브라우저에서 열리는 주소인지 확인하고 다시 검사해 주세요. 계속 실패하면 문의해 주세요."),
	URL_CHECK_TIMEOUT(HttpStatus.BAD_REQUEST, "SERVICE_400_13", "사이트 응답이 늦어 검사를 완료하지 못했습니다. 잠시 후 다시 검사해 주세요. 절전 중인 무료 서버는 먼저 사이트를 열어 둔 뒤 재시도해 주세요."),
	URL_DNS_FAILED(HttpStatus.BAD_REQUEST, "SERVICE_400_14", "도메인의 공개 접속 주소를 확인하지 못했습니다. 주소 오타나 도메인 연결 상태를 확인해 주세요. 새 도메인은 반영에 시간이 걸릴 수 있습니다."),
	URL_TLS_FAILED(HttpStatus.BAD_REQUEST, "SERVICE_400_15", "HTTPS 인증서를 확인하지 못했습니다. 인증서 만료·도메인 일치·중간 인증서 설정을 확인해 주세요. 브라우저에서 정상 접속된다면 문의해 주세요."),
	URL_NOT_FOUND(HttpStatus.BAD_REQUEST, "SERVICE_400_16", "사이트가 페이지 없음(404·410)으로 응답했습니다. 실제 서비스가 열리는 주소를 입력해 주세요."),
	URL_SERVER_ERROR(HttpStatus.BAD_REQUEST, "SERVICE_400_17", "사이트가 일시적인 서버 오류(5xx)로 응답했습니다. 사이트를 먼저 열어 본 뒤 잠시 후 다시 검사해 주세요."),
	URL_REDIRECT_FAILED(HttpStatus.BAD_REQUEST, "SERVICE_400_18", "사이트의 이동 경로 또는 응답을 확인하지 못했습니다. 브라우저에서 이동이 끝난 최종 HTTPS 주소로 다시 검사해 주세요."),
	URL_CHECK_BUSY(HttpStatus.BAD_REQUEST, "SERVICE_400_19", "현재 주소 검사 요청이 많습니다. 잠시 후 다시 검사해 주세요."),
	FAMOUS_HOST_URL(HttpStatus.BAD_REQUEST, "SERVICE_400_20", "네이버·구글·유튜브처럼 널리 알려진 대형 서비스의 대표 주소는 등록할 수 없습니다. 직접 만든 서비스의 주소를 입력해 주세요."),
	UNSAFE_URL(HttpStatus.BAD_REQUEST, "SERVICE_400_12", "위험한 사이트로 확인된 주소는 등록할 수 없습니다."),
	URL_CHECK_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_503_01", "주소 보안 검사를 완료하지 못했습니다. 잠시 후 다시 시도해 주세요."),
	NOT_SERVICE_MANAGER(HttpStatus.FORBIDDEN, "SERVICE_403_01", "이 서비스를 관리할 권한이 없습니다."),
	REGISTRATION_RESTRICTED(HttpStatus.FORBIDDEN, "SERVICE_403_02", "서비스를 등록할 수 없는 계정입니다."),
	URL_DUPLICATED(HttpStatus.CONFLICT, "SERVICE_409_01", "이미 등록된 주소입니다. 같은 주소는 중복 등록할 수 없습니다."),
	DAILY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "SERVICE_429_01", "하루에 등록할 수 있는 서비스는 5개까지입니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
