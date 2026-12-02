package com.webter.domain.user.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum UserErrorCode implements ErrorCode {

	CONSENT_REQUIRED(HttpStatus.BAD_REQUEST, "USER_400_01", "필수 약관에 모두 동의해 주세요."),
	INVALID_CATEGORY(HttpStatus.BAD_REQUEST, "USER_400_02", "선택할 수 없는 카테고리가 포함되어 있습니다."),
	INVALID_LINK(HttpStatus.BAD_REQUEST, "USER_400_03", "외부 링크 주소 또는 종류가 올바르지 않습니다."),
	INVALID_NICKNAME(HttpStatus.BAD_REQUEST, "USER_400_04", "닉네임은 공백 포함 1~9글자의 한글·영문·숫자와 중간 단일 공백만 사용할 수 있습니다."),
	INVALID_CONTACT_EMAIL(HttpStatus.BAD_REQUEST, "USER_400_05", "연락 이메일 형식이 올바르지 않습니다. 예: name@example.com"),
	USERNAME_CHANGE_LIMIT(HttpStatus.BAD_REQUEST, "USER_400_06", "아이디는 14일 안에 2번까지 바꿀 수 있습니다."),
	USER_NOT_FOUND(HttpStatus.NOT_FOUND, "USER_404_01", "사용자를 찾을 수 없습니다."),
	USERNAME_DUPLICATED(HttpStatus.CONFLICT, "USER_409_01", "이미 사용 중인 아이디입니다."),
	ALREADY_REGISTERED(HttpStatus.CONFLICT, "USER_409_02", "이미 가입된 계정입니다."),
	LAST_OWNER_TEAMS(HttpStatus.CONFLICT, "USER_409_04",
			"마지막 소유자인 팀이 있습니다. 다른 소유자를 지정하거나 팀을 삭제한 뒤 탈퇴해 주세요."),
	POLICY_VERSION_CHANGED(HttpStatus.CONFLICT, "USER_409_03", "약관이 변경되었습니다. 최신 내용을 확인한 뒤 다시 동의해 주세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
