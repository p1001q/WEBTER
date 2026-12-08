package com.webter.domain.collection.service;

import com.webter.domain.collection.dto.CollectionDtos.Summary;
import com.webter.domain.team.dto.TeamBrief;
import com.webter.domain.webservice.dto.ServiceResponse;
import java.sql.ResultSet;
import java.sql.SQLException;

/** 컬렉션 요약 목록이 함께 쓰는 SELECT 문과 행 변환. */
final class CollectionSql {

	private CollectionSql() {
	}

	/** 공식 저장 수 식: 소유 주체 쪽(개인 소유자·소속 팀 구성원)의 저장은 허용돼도 공식 수·인기 점수에서 뺀다. */
	static final String OFFICIAL_SAVES = """
			(SELECT count(*) FROM collection_saves sv WHERE sv.collection_id = c.collection_id
			   AND sv.user_id IS DISTINCT FROM c.owner_user_id AND NOT EXISTS (
			     SELECT 1 FROM team_members tm WHERE tm.team_id = c.owner_team_id AND tm.user_id = sv.user_id))""";

	static final String SUMMARY_SELECT = """
			SELECT c.collection_id, c.title, c.summary, c.cover_image_url, c.visibility, c.moderation_status,
			       c.created_at, c.updated_at,
			       (SELECT count(*) FROM collection_items i JOIN services s ON s.service_id = i.service_id
			        WHERE i.collection_id = c.collection_id AND s.visibility_status = 'PUBLIC') AS visible_count,
			       (SELECT count(*) FROM collection_items i WHERE i.collection_id = c.collection_id) AS total_count,
			       (SELECT count(*) FROM collection_likes l WHERE l.collection_id = c.collection_id) AS likes,
			       %SAVES% AS saves,
			       (c.owner_user_id = :viewer OR EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = c.owner_team_id
			          AND m.user_id = :viewer AND m.role IN ('OWNER', 'ADMIN'))) AS manager,
			       EXISTS (SELECT 1 FROM collection_likes lk WHERE lk.collection_id = c.collection_id
			          AND lk.user_id = :viewer) AS liked,
			       EXISTS (SELECT 1 FROM collection_saves sk WHERE sk.collection_id = c.collection_id
			          AND sk.user_id = :viewer) AS saved,
			       (CAST(:viewer AS uuid) IS NOT NULL) AS signed_in,
			       (c.owner_user_id = :viewer OR EXISTS (SELECT 1 FROM team_members tw WHERE tw.team_id = c.owner_team_id
			          AND tw.user_id = :viewer)) AS owner_side,
			       u.user_id AS u_id, u.username, u.nickname, u.visibility_status AS u_vis, u.avatar_url AS u_avatar,
			       t.team_id, t.public_id, t.name AS t_name, t.avatar_url, t.visibility_status AS t_vis
			FROM collections c LEFT JOIN users u ON u.user_id = c.owner_user_id
			LEFT JOIN teams t ON t.team_id = c.owner_team_id
			""".replace("%SAVES%", OFFICIAL_SAVES);

	static final String PUBLIC_ONLY = "c.visibility = 'PUBLIC' AND c.moderation_status = 'NORMAL'";

	static Summary summary(ResultSet rs, int i) throws SQLException {
		boolean manager = rs.getBoolean("manager");
		boolean signedIn = rs.getBoolean("signed_in");
		boolean open = "PUBLIC".equals(rs.getString("visibility")) && "NORMAL".equals(rs.getString("moderation_status"));
		boolean userPublic = "PUBLIC".equals(rs.getString("u_vis"));
		return new Summary(String.valueOf(rs.getLong("collection_id")), rs.getString("title"), rs.getString("summary"),
				rs.getString("cover_image_url"), rs.getString("visibility"), rs.getString("moderation_status"),
				owner(rs), team(rs), rs.getLong("visible_count"), manager ? rs.getLong("total_count") : null,
				rs.getLong("likes"), rs.getLong("saves"), CollectionAccess.instant(rs, 7), CollectionAccess.instant(rs, 8),
				userPublic ? rs.getString("u_avatar") : null, rs.getBoolean("liked"), rs.getBoolean("saved"),
				signedIn && open && !rs.getBoolean("owner_side"), signedIn && open && !manager);
	}

	static ServiceResponse.Owner owner(ResultSet rs) throws SQLException {
		String id = rs.getString("u_id");
		if (id == null) {
			return null;
		}
		boolean hidden = !"PUBLIC".equals(rs.getString("u_vis"));
		return new ServiceResponse.Owner(id, rs.getString("username"), hidden ? "비공개 닉네임" : rs.getString("nickname"));
	}

	static TeamBrief team(ResultSet rs) throws SQLException {
		long id = rs.getLong("team_id");
		if (rs.wasNull()) {
			return null;
		}
		return TeamBrief.of(id, rs.getString("public_id"), rs.getString("t_name"), rs.getString("avatar_url"),
				rs.getString("t_vis"));
	}

}
