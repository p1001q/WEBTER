package com.webter.domain.team.dto;

import com.webter.domain.team.entity.TeamRole;

/** 팀 목록·검색·내 팀 항목. role은 조회한 회원의 역할이다(구성원이 아니면 null). */
public record TeamSummary(String id, String publicId, String name, String avatarUrl, boolean moderated,
		long memberCount, TeamRole role) {
}
