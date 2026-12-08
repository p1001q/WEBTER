package com.webter.domain.comment.repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 댓글 추천 저장소. 회원당 댓글 하나는 기본키가 보장하므로 동시에 눌러도 한 건만 남는다. */
@Repository
@RequiredArgsConstructor
public class CommentReactionRepository {

	private final JdbcClient jdbc;

	/** 이미 추천했으면 그대로 둔다(여러 번 보내도 결과가 같다). */
	public void add(long commentId, UUID userId) {
		jdbc.sql("INSERT INTO comment_reactions (comment_id, user_id) VALUES (:c, :u) ON CONFLICT DO NOTHING")
			.param("c", commentId).param("u", userId).update();
	}

	public void remove(long commentId, UUID userId) {
		jdbc.sql("DELETE FROM comment_reactions WHERE comment_id = :c AND user_id = :u")
			.param("c", commentId).param("u", userId).update();
	}

	public long count(long commentId) {
		return jdbc.sql("SELECT count(*) FROM comment_reactions WHERE comment_id = :c").param("c", commentId)
			.query(Long.class).single();
	}

	public boolean exists(long commentId, UUID userId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM comment_reactions WHERE comment_id = :c AND user_id = :u)")
			.param("c", commentId).param("u", userId).query(Boolean.class).single();
	}

	public Map<Long, Long> counts(Collection<Long> commentIds) {
		Map<Long, Long> result = new HashMap<>();
		if (commentIds.isEmpty()) {
			return result;
		}
		jdbc.sql("SELECT comment_id, count(*) AS total FROM comment_reactions WHERE comment_id IN (:ids) GROUP BY comment_id")
			.param("ids", commentIds)
			.query((rs, i) -> result.put(rs.getLong("comment_id"), rs.getLong("total"))).list();
		return result;
	}

	public Set<Long> reactedBy(UUID userId, Collection<Long> commentIds) {
		Set<Long> result = new HashSet<>();
		if (userId == null || commentIds.isEmpty()) {
			return result;
		}
		jdbc.sql("SELECT comment_id FROM comment_reactions WHERE user_id = :u AND comment_id IN (:ids)")
			.param("u", userId).param("ids", commentIds)
			.query((rs, i) -> result.add(rs.getLong("comment_id"))).list();
		return result;
	}

}
