package com.webter.domain.team.entity;

/** 팀 역할. 소유자·관리자·일반 팀원 3단계이고 소유자는 여럿일 수 있다. */
public enum TeamRole {
	OWNER,
	ADMIN,
	MEMBER;

	/** 팀 일반 정보·구성원·초대·가입 코드·모음터를 관리할 수 있는 역할 */
	public boolean canManage() {
		return this != MEMBER;
	}
}
