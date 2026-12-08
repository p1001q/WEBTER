package com.webter.domain.collection.service;

import com.webter.domain.collection.dto.CollectionDtos.LikeResult;
import com.webter.domain.collection.dto.CollectionDtos.SaveResult;
import com.webter.domain.collection.dto.CollectionDtos.SavedCollection;
import com.webter.domain.collection.dto.CollectionDtos.Summary;
import com.webter.domain.collection.exception.CollectionErrorCode;
import com.webter.domain.team.service.TeamAccess;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 컬렉션 좋아요·저장과 내가 저장한 컬렉션 목록. */
@Service
@RequiredArgsConstructor
class CollectionReactions {

	private final JdbcClient jdbc;

	private final TeamAccess teams;

	private final CollectionAccess access;

	@Transactional
	public LikeResult like(long id, UUID userId, boolean on) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		teams.lockUser(userId);
		CollectionRow c = access.row(id);
		if (!c.publiclyVisible() && !access.canManage(c, userId)) {
			throw new BusinessException(CollectionErrorCode.NOT_FOUND);
		}
		if (on) {
			if (!c.publiclyVisible() || access.isOwnerSide(c, userId)) {
				throw new BusinessException(CollectionErrorCode.CANNOT_LIKE);
			}
			jdbc.sql("INSERT INTO collection_likes (collection_id, user_id) VALUES (:c, :u) ON CONFLICT DO NOTHING")
				.param("c", id)
				.param("u", userId)
				.update();
		}
		else {
			jdbc.sql("DELETE FROM collection_likes WHERE collection_id = :c AND user_id = :u").param("c", id).param("u", userId).update();
		}
		long count = jdbc.sql("SELECT count(*) FROM collection_likes WHERE collection_id = :c").param("c", id).query(Long.class).single();
		return new LikeResult(on, count);
	}

	// ---------- 저장(정책 Q061~073) ----------

	/**
	 * 컬렉션 저장·해제. 신규 저장은 공개·정상 컬렉션만 되고, 개인 소유자와 팀 소유자·관리자는 할 수 없다(일반 팀원은 재방문
	 * 편의로 허용하지만 공식 저장 수·인기 점수에는 넣지 않는다). 해제는 비공개 전환된 컬렉션에서도 할 수 있다.
	 */
	@Transactional
	public SaveResult save(long id, UUID userId, boolean on) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		teams.lockUser(userId);
		CollectionRow c = access.row(id);
		boolean alreadySaved = jdbc.sql("SELECT EXISTS (SELECT 1 FROM collection_saves WHERE collection_id = :c AND user_id = :u)")
			.param("c", id)
			.param("u", userId)
			.query(Boolean.class)
			.single();
		if (!c.publiclyVisible() && !access.canManage(c, userId) && !(alreadySaved && !on)) {
			throw new BusinessException(CollectionErrorCode.NOT_FOUND);
		}
		if (on) {
			if (!c.publiclyVisible() || access.canManage(c, userId)) {
				throw new BusinessException(CollectionErrorCode.CANNOT_SAVE);
			}
			jdbc.sql("INSERT INTO collection_saves (collection_id, user_id) VALUES (:c, :u) ON CONFLICT DO NOTHING")
				.param("c", id)
				.param("u", userId)
				.update();
		}
		else {
			jdbc.sql("DELETE FROM collection_saves WHERE collection_id = :c AND user_id = :u").param("c", id).param("u", userId).update();
		}
		long count = jdbc.sql("SELECT " + CollectionSql.OFFICIAL_SAVES + " FROM collections c WHERE c.collection_id = :c")
			.param("c", id)
			.query(Long.class)
			.single();
		return new SaveResult(on, count);
	}

	/** 내가 저장한 컬렉션(저장 시각 최신순). 접근할 수 없는 컬렉션은 summary 없이 자리표시자로만 준다. */
	@Transactional(readOnly = true)
	public List<SavedCollection> savedBy(UUID userId) {
		record Saved(long id, Instant at) {
		}
		List<Saved> saved = jdbc.sql("SELECT collection_id, created_at FROM collection_saves WHERE user_id = :u ORDER BY created_at DESC, collection_id DESC")
			.param("u", userId)
			.query((rs, i) -> new Saved(rs.getLong(1), CollectionAccess.instant(rs, 2)))
			.list();
		if (saved.isEmpty()) {
			return List.of();
		}
		Map<Long, Summary> visible = new HashMap<>();
		jdbc.sql(CollectionSql.SUMMARY_SELECT + " WHERE " + CollectionSql.PUBLIC_ONLY + " AND c.collection_id IN (:ids)")
			.param("ids", saved.stream().map(Saved::id).toList())
			.param("viewer", userId)
			.query(CollectionSql::summary)
			.list()
			.forEach(s -> visible.put(Long.parseLong(s.id()), s));
		return saved.stream()
			.map(s -> new SavedCollection(String.valueOf(s.id()), s.at(), visible.containsKey(s.id()), visible.get(s.id())))
			.toList();
	}

}
