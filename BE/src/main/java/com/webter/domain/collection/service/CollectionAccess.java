package com.webter.domain.collection.service;

import com.webter.domain.collection.exception.CollectionErrorCode;
import com.webter.domain.team.entity.TeamRole;
import com.webter.domain.team.service.TeamAccess;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 컬렉션 한 건의 읽기·잠금과 권한 판단(관리 권한·소유 주체 쪽·볼 수 있는지). 컬렉션 서비스들이 함께 쓴다. */
@Component
@RequiredArgsConstructor
class CollectionAccess {

	private final JdbcClient jdbc;

	private final TeamAccess teams;

	CollectionRow row(long id) {
		return jdbc.sql("""
				SELECT collection_id, owner_user_id, owner_team_id, title, summary, description, cover_image_url, visibility,
				       moderation_status, first_published_at, created_at, updated_at
				FROM collections WHERE collection_id = :id""")
			.param("id", id)
			.query((rs, i) -> new CollectionRow(rs.getLong(1), rs.getObject(2, UUID.class), (Long) rs.getObject(3), rs.getString(4),
					rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
					instant(rs, 10), instant(rs, 11), instant(rs, 12)))
			.optional()
			.orElseThrow(() -> new BusinessException(CollectionErrorCode.NOT_FOUND));
	}

	CollectionRow lockedRow(long id) {
		jdbc.sql("SELECT collection_id FROM collections WHERE collection_id = :id FOR UPDATE")
			.param("id", id)
			.query(Long.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CollectionErrorCode.NOT_FOUND));
		return row(id);
	}

	static Instant instant(ResultSet rs, int col) throws SQLException {
		var ts = rs.getTimestamp(col);
		return ts == null ? null : ts.toInstant();
	}

	boolean canManage(CollectionRow c, UUID viewerId) {
		if (viewerId == null) {
			return false;
		}
		if (c.ownerUserId() != null) {
			return c.ownerUserId().equals(viewerId);
		}
		return teams.role(c.ownerTeamId(), viewerId).map(TeamRole::canManage).orElse(false);
	}

	/** 보는 사람이 소유 주체 쪽 사람인지(개인 소유자 또는 팀 구성원). 좋아요 제한에 쓴다. */
	boolean isOwnerSide(CollectionRow c, UUID viewerId) {
		if (viewerId == null) {
			return false;
		}
		return c.ownerUserId() != null ? c.ownerUserId().equals(viewerId)
				: teams.role(c.ownerTeamId(), viewerId).isPresent();
	}

	CollectionRow viewable(long id, UUID viewerId, boolean admin) {
		CollectionRow c = row(id);
		if (!c.publiclyVisible() && !canManage(c, viewerId) && !admin) {
			throw new BusinessException(CollectionErrorCode.NOT_FOUND);
		}
		return c;
	}

	CollectionRow manageable(long id, UUID viewerId) {
		if (viewerId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		CollectionRow c = lockedRow(id);
		if (!canManage(c, viewerId)) {
			// 볼 수 없는 컬렉션은 있는지 여부를 알리지 않는다
			if (!c.publiclyVisible()) {
				throw new BusinessException(CollectionErrorCode.NOT_FOUND);
			}
			throw new BusinessException(CollectionErrorCode.FORBIDDEN_ACTION);
		}
		return c;
	}

	void touch(long id) {
		jdbc.sql("UPDATE collections SET updated_at = now() WHERE collection_id = :id").param("id", id).update();
	}

}
