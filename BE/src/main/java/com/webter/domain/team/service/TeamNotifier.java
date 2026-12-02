package com.webter.domain.team.service;

import com.webter.domain.team.entity.TeamRole;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 팀 관련 알림 저장. 호출한 쪽의 트랜잭션 안에서 저장하므로 본 작업이 실패하면 알림도 남지 않는다. */
@Component
@RequiredArgsConstructor
public class TeamNotifier {

	private final JdbcClient jdbc;

	public void invitation(UUID recipient, UUID inviter, long teamId, String teamName, long invitationId) {
		insert(recipient, inviter, "TEAM_INVITATION", teamId, teamName, null, invitationId);
	}

	public void invitationResult(UUID recipient, UUID invitee, long teamId, String teamName, long invitationId,
			boolean accepted) {
		insert(recipient, invitee, accepted ? "TEAM_INVITATION_ACCEPTED" : "TEAM_INVITATION_DECLINED", teamId, teamName,
				null, invitationId);
	}

	public void roleChanged(UUID recipient, UUID actor, long teamId, String teamName, TeamRole role) {
		insert(recipient, actor, "TEAM_ROLE_CHANGED", teamId, teamName, role, null);
	}

	public void removed(UUID recipient, UUID actor, long teamId, String teamName) {
		insert(recipient, actor, "TEAM_REMOVED", teamId, teamName, null, null);
	}

	public void deleted(UUID recipient, UUID actor, long teamId, String teamName) {
		insert(recipient, actor, "TEAM_DELETED", teamId, teamName, null, null);
	}

	public void emptyWarning(UUID recipient, long teamId, String teamName) {
		insert(recipient, null, "TEAM_EMPTY_WARNING", teamId, teamName, null, null);
	}

	private void insert(UUID recipient, UUID actor, String type, long teamId, String teamName, TeamRole role,
			Long invitationId) {
		jdbc.sql("""
				INSERT INTO notifications (recipient_id, actor_id, notification_type, target_team_id, target_team_name,
				                           target_role, target_invitation_id, target_kind)
				VALUES (:recipient, :actor, :type, :team, :name, :role, :invitation, 'TEAM')""")
			.param("recipient", recipient)
			.param("actor", actor)
			.param("type", type)
			.param("team", teamId)
			.param("name", teamName)
			.param("role", role == null ? null : role.name())
			.param("invitation", invitationId)
			.update();
	}

}
