package com.webter.domain.team.service;

import com.webter.domain.team.dto.CandidateView;
import com.webter.domain.team.dto.InvitationList;
import com.webter.domain.team.dto.InvitationResponse;
import com.webter.domain.team.dto.InvitationView;
import com.webter.domain.team.dto.TeamDetail;
import com.webter.domain.team.entity.InvitationStatus;
import com.webter.domain.team.exception.TeamErrorCode;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 팀 직접 초대(정책 3.4). 초대는 공개 아이디로 보내고 7일 안에 수락하면 일반 팀원이 된다. 직접 초대는 팀별 최근 24시간
 * 50회까지이고 재전송도 1회로 센다. 취소·거절해도 횟수는 복구되지 않는다. 대기 초대는 구성원 수에 포함하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class TeamInvitationService {

	private static final int CANDIDATE_LIMIT = 10;

	private final JdbcClient jdbc;

	private final TeamAccess access;

	private final TeamNotifier notifier;

	private final TeamReactionCleanup cleanup;

	private record Row(long id, long teamId, UUID inviterId, UUID inviteeId, String status, Instant createdAt,
			Instant expiresAt, int resendCount) {

		InvitationStatus effective(Instant now) {
			InvitationStatus s = InvitationStatus.valueOf(status);
			return s == InvitationStatus.PENDING && !expiresAt.isAfter(now) ? InvitationStatus.EXPIRED : s;
		}

	}

	@Transactional
	public InvitationView invite(long teamId, UUID actorId, String username) {
		access.requireManager(teamId, actorId);
		access.lockTeam(teamId);
		String handle = username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
		if (handle.startsWith("@")) {
			handle = handle.substring(1);
		}
		if (handle.isEmpty()) {
			throw new BusinessException(TeamErrorCode.INVALID_INVITEE);
		}
		UUID invitee = jdbc.sql("SELECT user_id FROM users WHERE lower(username) = :u AND account_status <> 'SUSPENDED'")
			.param("u", handle)
			.query((rs, i) -> rs.getObject(1, UUID.class))
			.optional()
			.orElseThrow(() -> new BusinessException(TeamErrorCode.INVITEE_NOT_FOUND));
		if (invitee.equals(actorId)) {
			throw new BusinessException(TeamErrorCode.SELF_INVITE);
		}
		if (access.role(teamId, invitee).isPresent()) {
			throw new BusinessException(TeamErrorCode.ALREADY_MEMBER);
		}
		jdbc.sql("""
				UPDATE team_invitations SET status = 'EXPIRED'
				WHERE team_id = :t AND invitee_id = :u AND status = 'PENDING' AND expires_at <= now()""")
			.param("t", teamId)
			.param("u", invitee)
			.update();
		boolean pending = jdbc.sql("SELECT EXISTS (SELECT 1 FROM team_invitations WHERE team_id = :t AND invitee_id = :u AND status = 'PENDING')")
			.param("t", teamId)
			.param("u", invitee)
			.query(Boolean.class)
			.single();
		if (pending) {
			throw new BusinessException(TeamErrorCode.INVITATION_HANDLED);
		}
		requireQuota(teamId);
		long id = jdbc.sql("""
				INSERT INTO team_invitations (team_id, inviter_id, invitee_id, expires_at)
				VALUES (:t, :inviter, :invitee, now() + (:seconds * interval '1 second')) RETURNING invitation_id""")
			.param("t", teamId)
			.param("inviter", actorId)
			.param("invitee", invitee)
			.param("seconds", TeamPolicy.INVITATION_TTL.toSeconds())
			.query(Long.class)
			.single();
		logInvite(teamId);
		notifier.invitation(invitee, actorId, teamId, teamName(teamId), id);
		return view(id);
	}

	/** 만료된 초대를 다시 보낸다. 기간을 7일로 되돌리고 한도를 1회 더 쓴다. */
	@Transactional
	public InvitationView resend(long teamId, long invitationId, UUID actorId) {
		access.requireManager(teamId, actorId);
		access.lockTeam(teamId);
		Row row = lockedRow(invitationId, teamId);
		InvitationStatus status = row.effective(Instant.now());
		if (status == InvitationStatus.PENDING) {
			throw new BusinessException(TeamErrorCode.NOT_EXPIRED);
		}
		if (status != InvitationStatus.EXPIRED) {
			throw new BusinessException(TeamErrorCode.INVITATION_HANDLED);
		}
		if (access.role(teamId, row.inviteeId()).isPresent()) {
			throw new BusinessException(TeamErrorCode.ALREADY_MEMBER);
		}
		boolean other = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM team_invitations WHERE team_id = :t AND invitee_id = :u AND status = 'PENDING'
				               AND invitation_id <> :id)""")
			.param("t", teamId)
			.param("u", row.inviteeId())
			.param("id", invitationId)
			.query(Boolean.class)
			.single();
		if (other) {
			throw new BusinessException(TeamErrorCode.INVITATION_HANDLED);
		}
		requireQuota(teamId);
		jdbc.sql("""
				UPDATE team_invitations SET status = 'PENDING', expires_at = now() + (:seconds * interval '1 second'),
				       resend_count = resend_count + 1, inviter_id = :actor
				WHERE invitation_id = :id""")
			.param("seconds", TeamPolicy.INVITATION_TTL.toSeconds())
			.param("actor", actorId)
			.param("id", invitationId)
			.update();
		logInvite(teamId);
		jdbc.sql("DELETE FROM notifications WHERE target_invitation_id = :id AND notification_type = 'TEAM_INVITATION'")
			.param("id", invitationId)
			.update();
		notifier.invitation(row.inviteeId(), actorId, teamId, teamName(teamId), invitationId);
		return view(invitationId);
	}

	/** 대기·만료 초대를 취소한다. 한도는 복구되지 않는다. */
	@Transactional
	public void cancel(long teamId, long invitationId, UUID actorId) {
		access.requireManager(teamId, actorId);
		access.lockTeam(teamId);
		Row row = lockedRow(invitationId, teamId);
		InvitationStatus status = row.effective(Instant.now());
		if (status != InvitationStatus.PENDING && status != InvitationStatus.EXPIRED) {
			throw new BusinessException(TeamErrorCode.INVITATION_HANDLED);
		}
		jdbc.sql("UPDATE team_invitations SET status = 'CANCELED', responded_at = now() WHERE invitation_id = :id")
			.param("id", invitationId)
			.update();
		markRead(invitationId, row.inviteeId());
	}

	@Transactional
	public InvitationList list(long teamId, UUID actorId) {
		access.requireManager(teamId, actorId);
		List<InvitationView> items = jdbc.sql("""
				SELECT invitation_id FROM team_invitations
				WHERE team_id = :t AND status IN ('PENDING', 'EXPIRED') ORDER BY created_at DESC, invitation_id DESC""")
			.param("t", teamId)
			.query(Long.class)
			.list()
			.stream()
			.map(this::view)
			.toList();
		return new InvitationList(items, new TeamDetail.InviteQuota(used(teamId), TeamPolicy.INVITES_PER_DAY));
	}

	/** 초대할 회원 찾기. 공개 아이디가 입력값으로 시작하는 회원 중 구성원·대기 초대 대상은 제외한다. */
	@Transactional(readOnly = true)
	public List<CandidateView> candidates(long teamId, UUID actorId, String query) {
		access.requireManager(teamId, actorId);
		String text = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
		if (text.startsWith("@")) {
			text = text.substring(1);
		}
		if (text.length() < 2 || text.length() > 30) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		String pattern = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		return jdbc.sql("""
				SELECT u.user_id, u.username, u.nickname FROM users u
				WHERE lower(u.username) LIKE :p ESCAPE '\\' AND u.account_status <> 'SUSPENDED'
				  AND u.visibility_status = 'PUBLIC'
				  AND NOT EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = :t AND m.user_id = u.user_id)
				  AND NOT EXISTS (SELECT 1 FROM team_invitations i WHERE i.team_id = :t AND i.invitee_id = u.user_id
				                  AND i.status = 'PENDING' AND i.expires_at > now())
				ORDER BY u.username LIMIT :limit""")
			.param("p", pattern)
			.param("t", teamId)
			.param("limit", CANDIDATE_LIMIT)
			.query((rs, i) -> new CandidateView(rs.getString(1), rs.getString(2), rs.getString(3)))
			.list();
	}

	@Transactional
	public InvitationResponse accept(long invitationId, UUID userId) {
		Row first = own(invitationId, userId);
		access.lockTeam(first.teamId());
		access.lockActiveUser(userId);
		Row row = lockedRow(invitationId, first.teamId());
		InvitationStatus status = row.effective(Instant.now());
		if (status == InvitationStatus.EXPIRED) {
			jdbc.sql("UPDATE team_invitations SET status = 'EXPIRED' WHERE invitation_id = :id AND status = 'PENDING'")
				.param("id", invitationId)
				.update();
			throw new BusinessException(TeamErrorCode.INVITATION_EXPIRED);
		}
		if (status != InvitationStatus.PENDING) {
			throw new BusinessException(TeamErrorCode.INVITATION_HANDLED);
		}
		TeamMembership.join(jdbc, access, row.teamId(), userId);
		jdbc.sql("UPDATE team_invitations SET status = 'ACCEPTED', responded_at = now() WHERE invitation_id = :id")
			.param("id", invitationId)
			.update();
		cleanup.apply(row.teamId(), userId);
		markRead(invitationId, userId);
		if (row.inviterId() != null) {
			notifier.invitationResult(row.inviterId(), userId, row.teamId(), teamName(row.teamId()), invitationId, true);
		}
		return new InvitationResponse(String.valueOf(invitationId), String.valueOf(row.teamId()), InvitationStatus.ACCEPTED);
	}

	@Transactional
	public InvitationResponse decline(long invitationId, UUID userId) {
		Row first = own(invitationId, userId);
		access.lockTeam(first.teamId());
		Row row = lockedRow(invitationId, first.teamId());
		InvitationStatus status = row.effective(Instant.now());
		if (status == InvitationStatus.EXPIRED) {
			throw new BusinessException(TeamErrorCode.INVITATION_EXPIRED);
		}
		if (status != InvitationStatus.PENDING) {
			throw new BusinessException(TeamErrorCode.INVITATION_HANDLED);
		}
		jdbc.sql("UPDATE team_invitations SET status = 'DECLINED', responded_at = now() WHERE invitation_id = :id")
			.param("id", invitationId)
			.update();
		markRead(invitationId, userId);
		if (row.inviterId() != null) {
			notifier.invitationResult(row.inviterId(), userId, row.teamId(), teamName(row.teamId()), invitationId, false);
		}
		return new InvitationResponse(String.valueOf(invitationId), String.valueOf(row.teamId()), InvitationStatus.DECLINED);
	}

	/** 코드 가입 등으로 소속이 생긴 회원의 그 팀 대기 초대를 무효로 만든다. */
	public void cancelPendingFor(long teamId, UUID userId) {
		List<Long> ids = jdbc.sql("SELECT invitation_id FROM team_invitations WHERE team_id = :t AND invitee_id = :u AND status = 'PENDING'")
			.param("t", teamId)
			.param("u", userId)
			.query(Long.class)
			.list();
		for (Long id : ids) {
			jdbc.sql("UPDATE team_invitations SET status = 'CANCELED', responded_at = now() WHERE invitation_id = :id")
				.param("id", id)
				.update();
			markRead(id, userId);
		}
	}

	// ---------- 내부 ----------

	private Row own(long invitationId, UUID userId) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		Row row = jdbc.sql("""
				SELECT invitation_id, team_id, inviter_id, invitee_id, status, created_at, expires_at, resend_count
				FROM team_invitations WHERE invitation_id = :id""")
			.param("id", invitationId)
			.query(TeamInvitationService::map)
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		if (!row.inviteeId().equals(userId)) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		return row;
	}

	private Row lockedRow(long invitationId, long teamId) {
		return jdbc.sql("""
				SELECT invitation_id, team_id, inviter_id, invitee_id, status, created_at, expires_at, resend_count
				FROM team_invitations WHERE invitation_id = :id AND team_id = :t FOR UPDATE""")
			.param("id", invitationId)
			.param("t", teamId)
			.query(TeamInvitationService::map)
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
	}

	private static Row map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
		return new Row(rs.getLong(1), rs.getLong(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class),
				rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getTimestamp(7).toInstant(), rs.getInt(8));
	}

	private InvitationView view(long invitationId) {
		return jdbc.sql("""
				SELECT i.invitation_id, i.team_id, i.status, i.created_at, i.expires_at, i.resend_count,
				       iv.user_id AS invitee_id, iv.username AS invitee_username, iv.nickname AS invitee_nickname,
				       ir.user_id AS inviter_id, ir.username AS inviter_username, ir.nickname AS inviter_nickname
				FROM team_invitations i JOIN users iv ON iv.user_id = i.invitee_id
				LEFT JOIN users ir ON ir.user_id = i.inviter_id WHERE i.invitation_id = :id""")
			.param("id", invitationId)
			.query((rs, n) -> {
				Instant expires = rs.getTimestamp("expires_at").toInstant();
				InvitationStatus status = InvitationStatus.valueOf(rs.getString("status"));
				if (status == InvitationStatus.PENDING && !expires.isAfter(Instant.now())) {
					status = InvitationStatus.EXPIRED;
				}
				String inviter = rs.getString("inviter_id");
				return new InvitationView(String.valueOf(rs.getLong("invitation_id")), String.valueOf(rs.getLong("team_id")),
						new InvitationView.Person(rs.getString("invitee_id"), rs.getString("invitee_username"),
								rs.getString("invitee_nickname")),
						inviter == null ? null : new InvitationView.Person(inviter, rs.getString("inviter_username"),
								rs.getString("inviter_nickname")),
						status, rs.getTimestamp("created_at").toInstant(), expires, rs.getInt("resend_count"));
			})
			.single();
	}

	private void requireQuota(long teamId) {
		if (used(teamId) >= TeamPolicy.INVITES_PER_DAY) {
			throw new BusinessException(TeamErrorCode.INVITE_QUOTA);
		}
	}

	private int used(long teamId) {
		return jdbc.sql("SELECT count(*) FROM team_invite_log WHERE team_id = :t AND created_at > now() - interval '24 hours'")
			.param("t", teamId)
			.query(Integer.class)
			.single();
	}

	private void logInvite(long teamId) {
		jdbc.sql("INSERT INTO team_invite_log (team_id) VALUES (:t)").param("t", teamId).update();
	}

	private String teamName(long teamId) {
		return jdbc.sql("SELECT name FROM teams WHERE team_id = :t").param("t", teamId).query(String.class).single();
	}

	private void markRead(long invitationId, UUID recipient) {
		jdbc.sql("""
				UPDATE notifications SET read_at = now()
				WHERE target_invitation_id = :id AND recipient_id = :u AND read_at IS NULL""")
			.param("id", invitationId)
			.param("u", recipient)
			.update();
	}


}
