package com.webter.domain.team.service;

import com.webter.domain.team.exception.TeamErrorCode;
import com.webter.global.exception.BusinessException;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 일반 팀원으로 가입시키는 공통 처리. 호출하는 쪽이 팀 행과 회원 행을 먼저 잠가야 한다.
 * 이미 구성원인지, 팀 정원 200명, 회원 소속 50개를 검사한 뒤 저장한다.
 */
final class TeamMembership {

	private TeamMembership() {
	}

	static void join(JdbcClient jdbc, TeamAccess access, long teamId, UUID userId) {
		if (access.role(teamId, userId).isPresent()) {
			throw new BusinessException(TeamErrorCode.ALREADY_MEMBER);
		}
		if (access.memberCount(teamId) >= TeamPolicy.MEMBER_LIMIT) {
			throw new BusinessException(TeamErrorCode.TEAM_FULL);
		}
		if (access.teamCountOf(userId) >= TeamPolicy.TEAMS_PER_USER) {
			throw new BusinessException(TeamErrorCode.MEMBERSHIP_LIMIT);
		}
		jdbc.sql("INSERT INTO team_members (team_id, user_id, role) VALUES (:t, :u, 'MEMBER')")
			.param("t", teamId)
			.param("u", userId)
			.update();
	}

}
