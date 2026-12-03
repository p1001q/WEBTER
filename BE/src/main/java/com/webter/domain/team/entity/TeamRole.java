package com.webter.domain.team.entity;

import io.swagger.v3.oas.annotations.media.Schema;

/** 팀 역할. 소유자·관리자·일반 팀원 3단계이고 소유자는 여럿일 수 있다. */
@Schema(description = "팀 역할: OWNER=팀 소유자, ADMIN=팀 관리자, MEMBER=팀원. 사이트 운영진 권한과 구분한다.")
public enum TeamRole {
	OWNER,
	ADMIN,
	MEMBER;

	/** 팀 일반 정보·구성원·초대·가입 코드·컬렉션을 관리할 수 있는 역할 */
	public boolean canManage() {
		return this != MEMBER;
	}
}
