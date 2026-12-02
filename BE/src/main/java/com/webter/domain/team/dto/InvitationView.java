package com.webter.domain.team.dto;

import com.webter.domain.team.entity.InvitationStatus;
import java.time.Instant;

/** 팀 초대. 만료는 조회 시점의 서버 시간 기준으로 EXPIRED로 내려온다. */
public record InvitationView(String id, String teamId, Person invitee, Person inviter, InvitationStatus status,
		Instant createdAt, Instant expiresAt, int resendCount) {

	public record Person(String id, String username, String nickname) {
	}

}
