package com.webter.domain.team.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 빈 팀 자동 정리(정책 3.5). 서비스·모음터가 모두 없는 팀은 기준 시각부터 23일째 소유자 전원에게 삭제 예정을 알리고
 * 30일째 삭제한다. 구성원이 있어도 대상이다. 기간 판단은 서버 시간이며 {@link #run(Instant)}를 직접 호출해 확인할 수 있다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TeamCleanupJob {

	private final JdbcClient jdbc;

	private final TeamAccess access;

	private final TeamNotifier notifier;

	private final TeamEmptiness emptiness;

	private final TransactionTemplate tx;

	@Scheduled(fixedDelayString = "${app.team.cleanup-delay-ms:3600000}", initialDelayString = "${app.team.cleanup-delay-ms:3600000}")
	public void scheduled() {
		run(Instant.now());
	}

	/** 기준 시각 now에서 정리 대상을 처리한다. 처리한 팀 수(알림+삭제)를 돌려준다. */
	public int run(Instant now) {
		int handled = 0;
		// 자산 여부와 기준 시각이 어긋난 팀을 먼저 바로잡는다(동시 등록·삭제 보정)
		for (Long teamId : jdbc.sql("SELECT team_id FROM teams").query(Long.class).list()) {
			tx.executeWithoutResult(status -> emptiness.refresh(teamId));
		}
		record Candidate(long id, String name, Instant since, Instant warned) {
		}
		List<Candidate> candidates = jdbc.sql("SELECT team_id, name, empty_since, empty_warned_at FROM teams WHERE empty_since IS NOT NULL")
			.query((rs, i) -> new Candidate(rs.getLong(1), rs.getString(2), rs.getTimestamp(3).toInstant(),
					rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()))
			.list();
		for (Candidate c : candidates) {
			if (!now.isBefore(c.since().plus(TeamPolicy.EMPTY_DELETE_AFTER))) {
				tx.executeWithoutResult(status -> {
					access.lockTeam(c.id());
					jdbc.sql("DELETE FROM teams WHERE team_id = :t").param("t", c.id()).update();
				});
				log.info("빈 팀 삭제: teamId={}", c.id());
				handled++;
			}
			else if (c.warned() == null && !now.isBefore(c.since().plus(TeamPolicy.EMPTY_WARN_AFTER))) {
				tx.executeWithoutResult(status -> {
					for (UUID owner : access.ownerIds(c.id())) {
						notifier.emptyWarning(owner, c.id(), c.name());
					}
					jdbc.sql("UPDATE teams SET empty_warned_at = :now WHERE team_id = :t")
						.param("now", Timestamp.from(now))
						.param("t", c.id())
						.update();
				});
				handled++;
			}
		}
		return handled;
	}

}
