package com.webter.domain.team.service;

import com.webter.domain.team.dto.JoinCodeView;
import com.webter.domain.team.dto.TeamSummary;
import com.webter.domain.team.entity.TeamRole;
import com.webter.domain.team.exception.TeamErrorCode;
import com.webter.global.exception.BusinessException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 가입 코드(정책 3.4.1). 소유자·관리자가 팀당 활성 코드 1개를 발급하며 발급 후 10시간 유효하다. 재발급하면 이전 코드는
 * 즉시 무효이고 수동 비활성화도 된다. 유효한 코드를 입력하면 승인 없이 일반 팀원으로 가입한다.
 */
@Service
@RequiredArgsConstructor
public class TeamJoinService {

	private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

	private static final int CODE_LENGTH = 12;

	/** 회원당 10분에 10회, 같은 IP는 10분에 30회까지 코드를 입력해 볼 수 있다. */
	private static final int USER_ATTEMPTS = 10;

	private static final int IP_ATTEMPTS = 30;

	private static final SecureRandom RANDOM = new SecureRandom();

	private final JdbcClient jdbc;

	private final TeamAccess access;

	private final TeamInvitationService invitations;

	private final TeamReactionCleanup cleanup;

	@Transactional(readOnly = true)
	public JoinCodeView current(long teamId, UUID actorId) {
		access.requireManager(teamId, actorId);
		return jdbc.sql("""
				SELECT code, expires_at FROM team_join_codes WHERE team_id = :t AND active AND expires_at > now()""")
			.param("t", teamId)
			.query((rs, i) -> view(rs.getString(1), rs.getTimestamp(2).toInstant()))
			.optional()
			.orElse(JoinCodeView.none());
	}

	/** 발급·재발급. 이전 활성 코드는 즉시 무효가 된다. */
	@Transactional
	public JoinCodeView issue(long teamId, UUID actorId) {
		access.requireManager(teamId, actorId);
		access.lockTeam(teamId);
		jdbc.sql("UPDATE team_join_codes SET active = FALSE WHERE team_id = :t AND active").param("t", teamId).update();
		for (int attempt = 0; attempt < 5; attempt++) {
			String code = randomCode();
			try {
				Instant expires = jdbc.sql("""
						INSERT INTO team_join_codes (team_id, code, created_by, expires_at)
						VALUES (:t, :c, :u, now() + (:seconds * interval '1 second')) RETURNING expires_at""")
					.param("t", teamId)
					.param("c", code)
					.param("u", actorId)
					.param("seconds", TeamPolicy.JOIN_CODE_TTL.toSeconds())
					.query((rs, i) -> rs.getTimestamp(1).toInstant())
					.single();
				return view(code, expires);
			}
			catch (DataIntegrityViolationException e) {
				// 코드가 겹치는 드문 경우 새 코드로 다시 시도한다
			}
		}
		throw new IllegalStateException("가입 코드를 만들지 못했습니다.");
	}

	@Transactional
	public void deactivate(long teamId, UUID actorId) {
		access.requireManager(teamId, actorId);
		access.lockTeam(teamId);
		jdbc.sql("UPDATE team_join_codes SET active = FALSE WHERE team_id = :t AND active").param("t", teamId).update();
	}

	/** 코드로 가입한다. 없음·만료·비활성화·교체된 코드는 모두 같은 오류로 답한다. */
	@Transactional(noRollbackFor = BusinessException.class)
	public TeamSummary join(UUID userId, String rawCode, String ipKey) {
		if (userId == null) {
			throw new BusinessException(com.webter.global.exception.CommonErrorCode.UNAUTHORIZED);
		}
		checkAttempts("u:" + userId, USER_ATTEMPTS);
		if (ipKey != null) {
			checkAttempts("ip:" + ipKey, IP_ATTEMPTS);
		}
		String code = rawCode == null ? "" : rawCode.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
		Long teamId = code.length() == CODE_LENGTH
				? jdbc.sql("SELECT team_id FROM team_join_codes WHERE code = :c AND active AND expires_at > now()")
					.param("c", code)
					.query(Long.class)
					.optional()
					.orElse(null)
				: null;
		if (teamId == null) {
			throw new BusinessException(TeamErrorCode.JOIN_CODE_INVALID);
		}
		access.lockTeam(teamId);
		access.lockActiveUser(userId);
		// 팀을 잠그는 동안 재발급·비활성화됐을 수 있으므로 다시 확인한다
		boolean stillValid = jdbc.sql("SELECT EXISTS (SELECT 1 FROM team_join_codes WHERE team_id = :t AND code = :c AND active AND expires_at > now())")
			.param("t", teamId)
			.param("c", code)
			.query(Boolean.class)
			.single();
		if (!stillValid) {
			throw new BusinessException(TeamErrorCode.JOIN_CODE_INVALID);
		}
		TeamMembership.join(jdbc, access, teamId, userId);
		invitations.cancelPendingFor(teamId, userId);
		cleanup.apply(teamId, userId);
		return jdbc.sql("""
				SELECT t.team_id, t.public_id, t.name, t.avatar_url, t.visibility_status,
				       (SELECT count(*) FROM team_members x WHERE x.team_id = t.team_id) AS members
				FROM teams t WHERE t.team_id = :t""")
			.param("t", teamId)
			.query((rs, i) -> {
				boolean moderated = !"PUBLIC".equals(rs.getString("visibility_status"));
				return new TeamSummary(String.valueOf(rs.getLong(1)), rs.getString(2), rs.getString(3), rs.getString(4),
						moderated, rs.getLong("members"), TeamRole.MEMBER);
			})
			.single();
	}

	private void checkAttempts(String subject, int limit) {
		int recent = jdbc.sql("SELECT count(*) FROM team_join_attempts WHERE subject = :s AND attempted_at > now() - interval '10 minutes'")
			.param("s", subject)
			.query(Integer.class)
			.single();
		if (recent >= limit) {
			throw new BusinessException(TeamErrorCode.JOIN_ATTEMPTS);
		}
		jdbc.sql("INSERT INTO team_join_attempts (subject) VALUES (:s)").param("s", subject).update();
	}

	private static String randomCode() {
		StringBuilder sb = new StringBuilder(CODE_LENGTH);
		for (int i = 0; i < CODE_LENGTH; i++) {
			sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		}
		return sb.toString();
	}

	/** 읽기 쉽게 4자씩 끊어 보여 준다. 입력할 때는 하이픈·공백을 무시한다. */
	private static JoinCodeView view(String code, Instant expires) {
		String shown = code.substring(0, 4) + "-" + code.substring(4, 8) + "-" + code.substring(8);
		long left = Math.max(0, expires.getEpochSecond() - Instant.now().getEpochSecond());
		return new JoinCodeView(true, shown, expires, left);
	}

}
