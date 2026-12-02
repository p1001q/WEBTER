package com.webter.domain.team.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum TeamErrorCode implements ErrorCode {

	INVALID_PROFILE(HttpStatus.BAD_REQUEST, "TEAM_400_01", "팀 이름·소개·공개 아이디 형식이 올바르지 않습니다."),
	DELETE_CONFIRM_MISMATCH(HttpStatus.BAD_REQUEST, "TEAM_400_02", "팀 공개 아이디를 정확히 입력해 주세요."),
	HANDLE_CHANGE_LIMIT(HttpStatus.BAD_REQUEST, "TEAM_400_03", "팀 공개 아이디는 14일 안에 2번까지 바꿀 수 있습니다."),
	INVALID_INVITEE(HttpStatus.BAD_REQUEST, "TEAM_400_04", "초대할 회원 아이디를 확인해 주세요."),
	FORBIDDEN_ACTION(HttpStatus.FORBIDDEN, "TEAM_403_01", "이 팀에서 할 수 없는 작업입니다."),
	TEAM_NOT_FOUND(HttpStatus.NOT_FOUND, "TEAM_404_01", "팀을 찾을 수 없습니다."),
	INVITEE_NOT_FOUND(HttpStatus.NOT_FOUND, "TEAM_404_02", "초대할 회원을 찾을 수 없습니다."),
	JOIN_CODE_INVALID(HttpStatus.NOT_FOUND, "TEAM_404_03", "유효하지 않은 가입 코드입니다."),
	HANDLE_DUPLICATED(HttpStatus.CONFLICT, "TEAM_409_01", "이미 사용 중인 공개 아이디입니다."),
	ALREADY_MEMBER(HttpStatus.CONFLICT, "TEAM_409_02", "이미 이 팀의 구성원입니다."),
	TEAM_FULL(HttpStatus.CONFLICT, "TEAM_409_03", "팀 구성원은 최대 200명입니다."),
	MEMBERSHIP_LIMIT(HttpStatus.CONFLICT, "TEAM_409_04", "소속 팀은 최대 50개입니다."),
	DAILY_CREATE_LIMIT(HttpStatus.CONFLICT, "TEAM_409_05", "팀은 하루에 5개까지 만들 수 있습니다."),
	INVITATION_HANDLED(HttpStatus.CONFLICT, "TEAM_409_06", "이미 처리된 초대이거나 이미 초대한 회원입니다."),
	LAST_OWNER(HttpStatus.CONFLICT, "TEAM_409_07", "마지막 소유자는 제거·강등·탈퇴할 수 없습니다. 다른 소유자를 지정하거나 팀을 삭제해 주세요."),
	INVITE_QUOTA(HttpStatus.CONFLICT, "TEAM_409_08", "팀 초대는 24시간에 50번까지 보낼 수 있습니다."),
	SELF_INVITE(HttpStatus.CONFLICT, "TEAM_409_09", "자기 자신은 초대할 수 없습니다."),
	NOT_EXPIRED(HttpStatus.CONFLICT, "TEAM_409_10", "만료되지 않은 초대는 다시 보낼 수 없습니다."),
	INVITATION_EXPIRED(HttpStatus.GONE, "TEAM_410_01", "만료된 초대입니다."),
	JOIN_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "TEAM_429_01", "가입 코드를 너무 많이 입력했습니다. 잠시 후 다시 시도해 주세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
