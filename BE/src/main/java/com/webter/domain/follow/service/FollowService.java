package com.webter.domain.follow.service;

import com.webter.domain.follow.dto.FollowProfile;
import com.webter.domain.follow.dto.FollowSummary;
import com.webter.domain.follow.exception.FollowErrorCode;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.domain.reaction.dto.CursorPage;
import com.webter.domain.reaction.dto.CursorPage.Position;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 제작자 팔로우(정책 Q074~085). 개인 회원이 개인 제작자 또는 팀을 승인 없이 즉시 팔로우한다. 자기 자신과 소속 팀은 팔로우할 수
 * 없고 팀 명의 팔로우는 없다. 팔로워·팔로잉 목록과 인원은 공개다. 개인 제작자를 새로 팔로우하면 그 제작자에게 NEW_FOLLOWER 알림이 간다(팀 팔로우·해제는 알림이 없다).
 * 같은 대상을 다시 팔로우하거나 이미 해제한 대상을 해제해도 오류 없이 같은 상태가 된다.
 */
@Service
@RequiredArgsConstructor
public class FollowService {

	private static final Instant MAX_DATE = Instant.parse("9999-12-31T23:59:59Z");

	private final JdbcClient jdbc;

	private final NotificationDispatcher dispatcher;

	/** 개인 제작자를 팔로우한다. 공개 상태가 아닌 프로필에는 새로 팔로우할 수 없다. */
	@Transactional
	public void followUser(UUID me, UUID target) {
		requireFollower(me);
		if (me.equals(target)) {
			throw new BusinessException(FollowErrorCode.SELF_FOLLOW);
		}
		boolean visible = jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE user_id = :t AND visibility_status = 'PUBLIC')")
			.param("t", target)
			.query(Boolean.class)
			.single();
		if (!visible) {
			throw new BusinessException(FollowErrorCode.TARGET_NOT_FOUND);
		}
		int inserted = jdbc.sql("""
				INSERT INTO user_follows (follower_id, target_user_id) VALUES (:f, :t)
				ON CONFLICT (follower_id, target_user_id) WHERE target_user_id IS NOT NULL DO NOTHING""")
			.param("f", me)
			.param("t", target)
			.update();
		if (inserted > 0) {
			// 새로 팔로우했을 때만 알린다. 이벤트 키가 팔로워·대상 쌍이라 해제 후 다시 팔로우해도 중복되지 않는다.
			dispatcher.dispatch(Event.of(NotificationType.NEW_FOLLOWER, "follow:" + me + ":" + target).actor(me), target);
		}
	}

	/** 팀을 팔로우한다. 소속 팀은 불가이고, 팀 가입이 동시에 일어나도 어긋나지 않게 팀 행을 공유 잠금으로 읽는다. */
	@Transactional
	public void followTeam(UUID me, long teamId) {
		requireFollower(me);
		boolean visible = jdbc.sql("SELECT team_id FROM teams WHERE team_id = :t AND visibility_status = 'PUBLIC' FOR SHARE")
			.param("t", teamId)
			.query(Long.class)
			.optional()
			.isPresent();
		if (!visible) {
			throw new BusinessException(FollowErrorCode.TARGET_NOT_FOUND);
		}
		boolean member = jdbc.sql("SELECT EXISTS (SELECT 1 FROM team_members WHERE team_id = :t AND user_id = :u)")
			.param("t", teamId)
			.param("u", me)
			.query(Boolean.class)
			.single();
		if (member) {
			throw new BusinessException(FollowErrorCode.OWN_TEAM_FOLLOW);
		}
		jdbc.sql("""
				INSERT INTO user_follows (follower_id, target_team_id) VALUES (:f, :t)
				ON CONFLICT (follower_id, target_team_id) WHERE target_team_id IS NOT NULL DO NOTHING""")
			.param("f", me)
			.param("t", teamId)
			.update();
	}

	@Transactional
	public void unfollowUser(UUID me, UUID target) {
		jdbc.sql("DELETE FROM user_follows WHERE follower_id = :f AND target_user_id = :t")
			.param("f", me)
			.param("t", target)
			.update();
	}

	@Transactional
	public void unfollowTeam(UUID me, long teamId) {
		jdbc.sql("DELETE FROM user_follows WHERE follower_id = :f AND target_team_id = :t")
			.param("f", me)
			.param("t", teamId)
			.update();
	}

	@Transactional(readOnly = true)
	public FollowSummary userSummary(UUID target, UUID viewer) {
		requireUser(target);
		long followers = count("SELECT count(*) FROM user_follows WHERE target_user_id = :id", target);
		long following = count("SELECT count(*) FROM user_follows WHERE follower_id = :id", target);
		boolean viewerFollowing = viewer != null && jdbc.sql(
				"SELECT EXISTS (SELECT 1 FROM user_follows WHERE follower_id = :f AND target_user_id = :t)")
			.param("f", viewer)
			.param("t", target)
			.query(Boolean.class)
			.single();
		return new FollowSummary(followers, following, viewerFollowing);
	}

	@Transactional(readOnly = true)
	public FollowSummary teamSummary(long teamId, UUID viewer) {
		requireTeam(teamId);
		long followers = count("SELECT count(*) FROM user_follows WHERE target_team_id = :id", teamId);
		boolean viewerFollowing = viewer != null && jdbc.sql(
				"SELECT EXISTS (SELECT 1 FROM user_follows WHERE follower_id = :f AND target_team_id = :t)")
			.param("f", viewer)
			.param("t", teamId)
			.query(Boolean.class)
			.single();
		return new FollowSummary(followers, null, viewerFollowing);
	}

	/** 개인 제작자의 팔로워(최신순). */
	@Transactional(readOnly = true)
	public CursorPage<FollowProfile> userFollowers(UUID target, String cursor, int limit) {
		requireUser(target);
		return page("follow:user-followers:" + target, cursor, limit, """
				SELECT f.follow_id, f.created_at, 'USER' AS kind, CAST(u.user_id AS varchar) AS id, u.username AS handle,
				       u.nickname AS name, u.avatar_url AS avatar, u.visibility_status AS visibility
				FROM user_follows f JOIN users u ON u.user_id = f.follower_id
				WHERE f.target_user_id = :subject""", target);
	}

	/** 팀의 팔로워(최신순). */
	@Transactional(readOnly = true)
	public CursorPage<FollowProfile> teamFollowers(long teamId, String cursor, int limit) {
		requireTeam(teamId);
		return page("follow:team-followers:" + teamId, cursor, limit, """
				SELECT f.follow_id, f.created_at, 'USER' AS kind, CAST(u.user_id AS varchar) AS id, u.username AS handle,
				       u.nickname AS name, u.avatar_url AS avatar, u.visibility_status AS visibility
				FROM user_follows f JOIN users u ON u.user_id = f.follower_id
				WHERE f.target_team_id = :subject""", teamId);
	}

	/** 한 회원이 팔로우하는 개인 제작자와 팀(최신순). */
	@Transactional(readOnly = true)
	public CursorPage<FollowProfile> following(UUID user, String cursor, int limit) {
		requireUser(user);
		return page("follow:following:" + user, cursor, limit, """
				SELECT f.follow_id, f.created_at,
				       CASE WHEN f.target_user_id IS NOT NULL THEN 'USER' ELSE 'TEAM' END AS kind,
				       CASE WHEN f.target_user_id IS NOT NULL THEN CAST(u.user_id AS varchar) ELSE CAST(t.team_id AS varchar) END AS id,
				       CASE WHEN f.target_user_id IS NOT NULL THEN u.username ELSE t.public_id END AS handle,
				       CASE WHEN f.target_user_id IS NOT NULL THEN u.nickname ELSE t.name END AS name,
				       CASE WHEN f.target_user_id IS NOT NULL THEN u.avatar_url ELSE t.avatar_url END AS avatar,
				       CASE WHEN f.target_user_id IS NOT NULL THEN u.visibility_status ELSE t.visibility_status END AS visibility
				FROM user_follows f
				LEFT JOIN users u ON u.user_id = f.target_user_id
				LEFT JOIN teams t ON t.team_id = f.target_team_id
				WHERE f.follower_id = :subject""", user);
	}

	private CursorPage<FollowProfile> page(String scope, String cursor, int limit, String base, Object subject) {
		CursorPage.checkLimit(limit);
		Position after = Position.decode(cursor, scope);
		List<Row> rows = jdbc.sql("SELECT * FROM (" + base + """
				) q WHERE (q.created_at < :date OR (q.created_at = :date AND q.follow_id < :id))
				ORDER BY q.created_at DESC, q.follow_id DESC LIMIT :n""")
			.param("subject", subject)
			.param("date", java.sql.Timestamp.from(after == null ? MAX_DATE : after.date()))
			.param("id", after == null ? Long.MAX_VALUE : after.id())
			.param("n", limit + 1)
			.query((rs, i) -> {
				boolean moderated = !"PUBLIC".equals(rs.getString("visibility"));
				return new Row(rs.getLong("follow_id"), rs.getTimestamp("created_at").toInstant(),
						new FollowProfile(rs.getString("kind"), rs.getString("id"), moderated ? null : rs.getString("handle"),
								moderated ? "비공개 프로필" : rs.getString("name"),
								moderated ? null : rs.getString("avatar"), moderated));
			})
			.list();
		List<Row> shown = rows.subList(0, Math.min(rows.size(), limit));
		Row last = shown.isEmpty() ? null : shown.getLast();
		return new CursorPage<>(shown.stream().map(Row::profile).toList(),
				rows.size() > limit ? new Position(last.createdAt(), last.followId(), 0).encode(scope) : null);
	}

	private record Row(long followId, Instant createdAt, FollowProfile profile) {
	}

	private long count(String sql, Object id) {
		return jdbc.sql(sql).param("id", id).query(Long.class).single();
	}

	private void requireUser(UUID id) {
		boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE user_id = :u)")
			.param("u", id)
			.query(Boolean.class)
			.single();
		if (!exists) {
			throw new BusinessException(FollowErrorCode.TARGET_NOT_FOUND);
		}
	}

	private void requireTeam(long id) {
		boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM teams WHERE team_id = :t)")
			.param("t", id)
			.query(Boolean.class)
			.single();
		if (!exists) {
			throw new BusinessException(FollowErrorCode.TARGET_NOT_FOUND);
		}
	}

	/** 제재(정지) 계정은 새로 팔로우할 수 없다. */
	private void requireFollower(UUID me) {
		if (me == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		String status = jdbc.sql("SELECT account_status FROM users WHERE user_id = :u")
			.param("u", me)
			.query(String.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
		if ("SUSPENDED".equals(status)) {
			throw new BusinessException(FollowErrorCode.RESTRICTED);
		}
	}

}
