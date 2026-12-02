package com.webter.domain.team.service;

import java.time.Duration;
import java.time.ZoneId;

/** 팀 수치 정책(정책 3.2·3.4·3.5). */
public final class TeamPolicy {

	public static final int MEMBER_LIMIT = 200;

	public static final int TEAMS_PER_USER = 50;

	public static final int CREATE_PER_DAY = 5;

	public static final int INVITES_PER_DAY = 50;

	public static final Duration INVITATION_TTL = Duration.ofDays(7);

	public static final Duration JOIN_CODE_TTL = Duration.ofHours(10);

	public static final Duration EMPTY_WARN_AFTER = Duration.ofDays(23);

	public static final Duration EMPTY_DELETE_AFTER = Duration.ofDays(30);

	/** 하루 팀 생성 한도는 한국 시간 자정에 초기화한다. */
	public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

	public static final int NAME_MAX = 30;

	public static final int BIO_MAX = 80;

	private TeamPolicy() {
	}

}
