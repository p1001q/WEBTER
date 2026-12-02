package com.webter.domain.team.dto;

import com.webter.domain.team.entity.TeamRole;
import java.time.Instant;

/** 팀 구성원(공개 프로필 정보만). */
public record TeamMemberView(User user, TeamRole role, Instant joinedAt) {

	public record User(String id, String username, String nickname, String avatarUrl) {
	}

}
