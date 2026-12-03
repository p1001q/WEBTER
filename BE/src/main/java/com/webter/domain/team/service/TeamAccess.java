package com.webter.domain.team.service;

import com.webter.domain.team.entity.TeamRole;
import com.webter.domain.team.exception.TeamErrorCode;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 팀 소속·역할 조회와 권한 검사. 권한은 항상 team_members 기준이다. */
@Component
@RequiredArgsConstructor
public class TeamAccess {

	private final JdbcClient jdbc;

	public Optional<TeamRole> role(long teamId, UUID userId) {
		if (userId == null) {
			return Optional.empty();
		}
		return jdbc.sql("SELECT role FROM team_members WHERE team_id = :t AND user_id = :u")
			.param("t", teamId)
			.param("u", userId)
			.query((rs, i) -> TeamRole.valueOf(rs.getString(1)))
			.optional();
	}

	public boolean exists(long teamId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM teams WHERE team_id = :t)").param("t", teamId).query(Boolean.class).single();
	}

	/** 팀이 있는지 확인하고 행을 잠근다(구성원·한도·삭제 같은 변경을 직렬화한다). */
	public void lockTeam(long teamId) {
		boolean found = jdbc.sql("SELECT team_id FROM teams WHERE team_id = :t FOR UPDATE")
			.param("t", teamId)
			.query(Long.class)
			.optional()
			.isPresent();
		if (!found) {
			throw new BusinessException(TeamErrorCode.TEAM_NOT_FOUND);
		}
	}

	/** 회원 행을 잠그고 정지 상태가 아닌지 확인한다(소속 한도 판정을 직렬화한다). */
	public void lockActiveUser(UUID userId) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		String status = jdbc.sql("SELECT account_status FROM users WHERE user_id = :u FOR NO KEY UPDATE")
			.param("u", userId)
			.query(String.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
		if ("SUSPENDED".equals(status)) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
	}

	/** 회원 행을 잠그되 정지 여부는 보지 않는다(개인 식별 정보를 만들지 않는 본인 전용 기능의 한도 판정용). */
	public void lockUser(UUID userId) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		jdbc.sql("SELECT account_status FROM users WHERE user_id = :u FOR NO KEY UPDATE")
			.param("u", userId)
			.query(String.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
	}

	/** 소유자·관리자만 통과한다. 팀이 없으면 404, 구성원이 아니거나 일반 팀원이면 403이다. */
	public TeamRole requireManager(long teamId, UUID userId) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		if (!exists(teamId)) {
			throw new BusinessException(TeamErrorCode.TEAM_NOT_FOUND);
		}
		TeamRole role = role(teamId, userId).orElseThrow(() -> new BusinessException(TeamErrorCode.FORBIDDEN_ACTION));
		if (!role.canManage()) {
			throw new BusinessException(TeamErrorCode.FORBIDDEN_ACTION);
		}
		return role;
	}

	public TeamRole requireOwner(long teamId, UUID userId) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		if (!exists(teamId)) {
			throw new BusinessException(TeamErrorCode.TEAM_NOT_FOUND);
		}
		TeamRole role = role(teamId, userId).orElseThrow(() -> new BusinessException(TeamErrorCode.FORBIDDEN_ACTION));
		if (role != TeamRole.OWNER) {
			throw new BusinessException(TeamErrorCode.FORBIDDEN_ACTION);
		}
		return role;
	}

	public TeamRole requireMember(long teamId, UUID userId) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		if (!exists(teamId)) {
			throw new BusinessException(TeamErrorCode.TEAM_NOT_FOUND);
		}
		return role(teamId, userId).orElseThrow(() -> new BusinessException(TeamErrorCode.FORBIDDEN_ACTION));
	}

	public List<UUID> ownerIds(long teamId) {
		return jdbc.sql("SELECT user_id FROM team_members WHERE team_id = :t AND role = 'OWNER' ORDER BY joined_at, user_id")
			.param("t", teamId)
			.query((rs, i) -> rs.getObject(1, UUID.class))
			.list();
	}

	public List<UUID> memberIds(long teamId) {
		return jdbc.sql("SELECT user_id FROM team_members WHERE team_id = :t ORDER BY joined_at, user_id")
			.param("t", teamId)
			.query((rs, i) -> rs.getObject(1, UUID.class))
			.list();
	}

	public long memberCount(long teamId) {
		return jdbc.sql("SELECT count(*) FROM team_members WHERE team_id = :t").param("t", teamId).query(Long.class).single();
	}

	public long teamCountOf(UUID userId) {
		return jdbc.sql("SELECT count(*) FROM team_members WHERE user_id = :u").param("u", userId).query(Long.class).single();
	}

	/** 한 회원이 이 서비스의 소유 팀 구성원인지(역할 불문) */
	public boolean isServiceTeamMember(long serviceId, UUID userId) {
		return userId != null && jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM services s JOIN team_members m ON m.team_id = s.team_id
				               WHERE s.service_id = :s AND m.user_id = :u)""")
			.param("s", serviceId)
			.param("u", userId)
			.query(Boolean.class)
			.single();
	}

}
