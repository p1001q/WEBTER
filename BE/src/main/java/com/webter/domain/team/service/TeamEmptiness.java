package com.webter.domain.team.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 빈 팀 정리 기준 시각 관리. 서비스·컬렉션(공개·비공개·운영 중지 포함)가 하나라도 있으면 정리 대상이 아니고,
 * 모두 사라지면 그 시점부터 새 30일이 시작한다.
 */
@Component
@RequiredArgsConstructor
public class TeamEmptiness {

	private final JdbcClient jdbc;

	/** 서비스·컬렉션을 만들거나 지운 뒤 호출한다. 같은 트랜잭션에서 부른다. */
	public void refresh(Long teamId) {
		if (teamId == null) {
			return;
		}
		jdbc.sql("""
				UPDATE teams t SET
				  empty_since = CASE WHEN EXISTS (SELECT 1 FROM services s WHERE s.team_id = t.team_id)
				                          OR EXISTS (SELECT 1 FROM collections c WHERE c.owner_team_id = t.team_id)
				                     THEN NULL ELSE coalesce(t.empty_since, now()) END,
				  empty_warned_at = CASE WHEN EXISTS (SELECT 1 FROM services s WHERE s.team_id = t.team_id)
				                          OR EXISTS (SELECT 1 FROM collections c WHERE c.owner_team_id = t.team_id)
				                     THEN NULL ELSE t.empty_warned_at END
				WHERE t.team_id = :t""")
			.param("t", teamId)
			.update();
	}

}
