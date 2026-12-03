package com.webter.domain.follow.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum FollowErrorCode implements ErrorCode {

	TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "FOLLOW_404_01", "팔로우할 제작자를 찾을 수 없습니다."),
	SELF_FOLLOW(HttpStatus.CONFLICT, "FOLLOW_409_01", "자기 자신은 팔로우할 수 없습니다."),
	OWN_TEAM_FOLLOW(HttpStatus.CONFLICT, "FOLLOW_409_02", "소속 팀은 팔로우할 수 없습니다."),
	RESTRICTED(HttpStatus.FORBIDDEN, "FOLLOW_403_01", "지금은 팔로우할 수 없는 계정입니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
