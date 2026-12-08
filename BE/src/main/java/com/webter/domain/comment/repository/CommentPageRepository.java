package com.webter.domain.comment.repository;

import com.webter.domain.comment.dto.CommentSort;
import com.webter.domain.reaction.dto.CursorPage.Position;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * 댓글·답글 한 페이지의 순서와 위치(작성 시각·ID·추천 수). 정렬은 서비스의 전체 댓글에 적용되고 커서는 정렬 위치를 담는다.
 * 추천순은 추천 수 내림차순, 같으면 최신 작성순(시각·ID 내림차순)이다.
 */
@Repository
@RequiredArgsConstructor
public class CommentPageRepository {

	private final JdbcClient jdbc;

	public List<Position> findPage(long serviceId, Long parentId, CommentSort sort, Position after, int size) {
		boolean ranked = sort == CommentSort.RECOMMENDED;
		boolean oldest = sort == CommentSort.OLDEST;
		// 삭제 표시(자리만 남은) 댓글은 추천 수에 넣지 않는다
		String sql = """
				select c.comment_id, c.created_at, %s as rank
				from service_comments c
				%s
				where c.service_id = :serviceId and c.visibility_status = 'PUBLIC'
				  and %s
				  and (c.deleted_at is null or exists (
					select 1 from service_comments reply where reply.parent_comment_id = c.comment_id
					  and reply.visibility_status = 'PUBLIC' and reply.deleted_at is null))
				""".formatted(ranked ? "rx.total" : "0", ranked ? """
				cross join lateral (
					select count(*) as total from comment_reactions r
					where r.comment_id = c.comment_id and c.deleted_at is null
				) rx
				""" : "", parentId == null ? "c.parent_comment_id is null" : "c.parent_comment_id = :parentId");
		if (after != null) {
			sql += ranked ? " and (rx.total, c.created_at, c.comment_id) < (:rank, :date, :id)"
				: oldest ? " and (c.created_at, c.comment_id) > (:date, :id)"
				: " and (c.created_at, c.comment_id) < (:date, :id)";
		}
		sql += " order by " + (ranked ? "rank desc, " : "")
				+ (oldest ? "c.created_at asc, c.comment_id asc" : "c.created_at desc, c.comment_id desc") + " limit :size";
		var query = jdbc.sql(sql).param("serviceId", serviceId).param("size", size);
		if (parentId != null) {
			query.param("parentId", parentId);
		}
		if (after != null) {
			query.param("date", after.date().atOffset(ZoneOffset.UTC)).param("id", after.id());
			if (ranked) {
				query.param("rank", after.rank());
			}
		}
		return query.query((rs, i) -> new Position(rs.getObject("created_at", OffsetDateTime.class).toInstant(),
			rs.getLong("comment_id"), rs.getLong("rank"))).list();
	}

}
