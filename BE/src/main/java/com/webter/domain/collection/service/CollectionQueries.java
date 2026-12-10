package com.webter.domain.collection.service;

import com.webter.domain.collection.dto.CollectionDtos.Mine;
import com.webter.domain.collection.dto.CollectionDtos.Summary;
import com.webter.domain.team.entity.TeamRole;
import com.webter.domain.team.exception.TeamErrorCode;
import com.webter.domain.team.service.TeamAccess;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.PageResult;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 컬렉션 요약 목록 조회(탐색·검색·내 컬렉션·회원·팀·서비스별). 읽기 전용이다. */
@Service
@RequiredArgsConstructor
class CollectionQueries {

	private final JdbcClient jdbc;

	private final com.webter.global.cache.ListCache listCache;

	private final TeamAccess teams;

	private PageResult<Summary> page(String where, String order, Map<String, Object> params, UUID viewer, int page,
			int size) {
		if (page < 0 || size < 1 || size > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		var count = jdbc.sql("SELECT count(*) FROM collections c LEFT JOIN users u ON u.user_id = c.owner_user_id "
				+ "LEFT JOIN teams t ON t.team_id = c.owner_team_id WHERE " + where);
		var list = jdbc.sql(CollectionSql.SUMMARY_SELECT + " WHERE " + where + " ORDER BY " + order + " LIMIT :size OFFSET :offset");
		for (var e : params.entrySet()) {
			count = count.param(e.getKey(), e.getValue());
			list = list.param(e.getKey(), e.getValue());
		}
		long total = count.query(Long.class).single();
		List<Summary> items = list.param("viewer", viewer)
			.param("size", size)
			.param("offset", (long) page * size)
			.query(CollectionSql::summary)
			.list();
		return new PageResult<>(items, page, size, total);
	}

	/** 탐색·검색: 공개이고 운영진 제재가 없는 컬렉션. q는 제목·소개·소유자 이름과 공개 아이디를 본다. */
	@Transactional(readOnly = true)
	public PageResult<Summary> explore(String sort, String query, String owner, int page, int size, UUID viewer) {
		boolean popular = "POPULAR".equalsIgnoreCase(sort);
		boolean oldest = "OLDEST".equalsIgnoreCase(sort);
		if (sort != null && !sort.isBlank() && !popular && !oldest && !"LATEST".equalsIgnoreCase(sort)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		// owner: USER(개인이 만든 컬렉션)·TEAM(팀이 만든 컬렉션). 비우면 모두
		boolean userOnly = "USER".equalsIgnoreCase(owner);
		boolean teamOnly = "TEAM".equalsIgnoreCase(owner);
		if (owner != null && !owner.isBlank() && !userOnly && !teamOnly) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		String q = query == null ? "" : query.strip();
		if (q.length() > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (q.startsWith("@")) {
			q = q.substring(1).strip();
		}
		Map<String, Object> params = new HashMap<>();
		String where = CollectionSql.PUBLIC_ONLY + (userOnly ? " AND c.owner_team_id IS NULL" : teamOnly ? " AND c.owner_team_id IS NOT NULL" : "");
		if (!q.isEmpty()) {
			where += """
					 AND (position(lower(:q) in lower(c.title)) > 0 OR position(lower(:q) in lower(c.summary)) > 0
					   OR position(lower(:q) in lower(u.username)) > 0 OR position(lower(:q) in lower(u.nickname)) > 0
					   OR (t.visibility_status = 'PUBLIC' AND (position(lower(:q) in t.public_id) > 0
					       OR position(lower(:q) in lower(t.name)) > 0)))""";
			params.put("q", q);
		}
		String order = popular
				? "(c.service_click_count + 3 * (SELECT count(*) FROM collection_likes l WHERE l.collection_id = c.collection_id)"
						+ " + 5 * " + CollectionSql.OFFICIAL_SAVES + ") DESC, c.created_at DESC, c.collection_id DESC"
				: oldest ? "c.created_at ASC, c.collection_id ASC" : "c.created_at DESC, c.collection_id DESC";
		if (q.isEmpty() && listCache.enabled()) {
			return cachedPage("collections:explore:" + (popular ? "pop" : oldest ? "old" : "new") + ":" + (userOnly ? "u" : teamOnly ? "t" : "a") + ":" + page + ":" + size, where, order, params,
					viewer, page, size);
		}
		return page(where, order, params, viewer, page, size);
	}

	/**
	 * 공개 탐색 목록의 정렬 결과(ID 순서·전체 수)를 캐시하고, 보여 줄 내용은 매번 DB에서 읽는다.
	 * 읽을 때 현재 공개·정상 상태를 다시 확인하므로 비공개·제재 전환은 캐시 시간과 상관없이 바로 반영된다.
	 */
	private PageResult<Summary> cachedPage(String key, String where, String order, Map<String, Object> params, UUID viewer,
			int page, int size) {
		if (page < 0 || size < 1 || size > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		var hit = listCache.get(key);
		com.webter.global.cache.ListCache.Ids entry;
		if (hit.isPresent()) {
			entry = hit.get();
		}
		else {
			var count = jdbc.sql("SELECT count(*) FROM collections c LEFT JOIN users u ON u.user_id = c.owner_user_id "
					+ "LEFT JOIN teams t ON t.team_id = c.owner_team_id WHERE " + where);
			var ids = jdbc.sql("SELECT c.collection_id FROM collections c LEFT JOIN users u ON u.user_id = c.owner_user_id "
					+ "LEFT JOIN teams t ON t.team_id = c.owner_team_id WHERE " + where + " ORDER BY " + order
					+ " LIMIT :size OFFSET :offset");
			for (var e : params.entrySet()) {
				count = count.param(e.getKey(), e.getValue());
				ids = ids.param(e.getKey(), e.getValue());
			}
			long total = count.query(Long.class).single();
			List<Long> found = ids.param("size", size).param("offset", (long) page * size).query(Long.class).list();
			entry = new com.webter.global.cache.ListCache.Ids(found, total);
			listCache.put(key, entry);
		}
		if (entry.ids().isEmpty()) {
			return new PageResult<>(List.of(), page, size, entry.total());
		}
		Map<Long, Summary> byId = new HashMap<>();
		jdbc.sql(CollectionSql.SUMMARY_SELECT + " WHERE " + CollectionSql.PUBLIC_ONLY + " AND c.collection_id IN (:ids)")
			.param("ids", entry.ids())
			.param("viewer", viewer)
			.query(CollectionSql::summary)
			.list()
			.forEach(s -> byId.put(Long.parseLong(s.id()), s));
		List<Summary> items = entry.ids().stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
		return new PageResult<>(items, page, size, entry.total());
	}

	@Transactional(readOnly = true)
	public Mine mine(UUID userId) {
		var list = jdbc.sql(CollectionSql.SUMMARY_SELECT + """
				WHERE c.owner_user_id = :viewer OR c.owner_team_id IN
				  (SELECT m.team_id FROM team_members m WHERE m.user_id = :viewer AND m.role IN ('OWNER', 'ADMIN'))
				ORDER BY c.created_at DESC, c.collection_id DESC""")
			.param("viewer", userId)
			.query(CollectionSql::summary)
			.list();
		// 보유 개수 제한은 없고 하루에 만들 수 있는 수만 제한한다(한도 필드는 오늘 기준으로 채운다)
		long today = jdbc.sql("SELECT count(*) FROM collections WHERE created_by = :u AND created_at >= date_trunc('day', now() AT TIME ZONE 'Asia/Seoul') AT TIME ZONE 'Asia/Seoul'")
			.param("u", userId)
			.query(Long.class)
			.single();
		return new Mine(list, CollectionService.DAILY_CREATE_LIMIT, today, CollectionService.DAILY_CREATE_LIMIT);
	}

	/** 한 회원의 공개 개인 컬렉션과 그 회원이 소유자·관리자인 팀의 공개 컬렉션. */
	@Transactional(readOnly = true)
	public PageResult<Summary> ofUser(UUID userId, String relation, int page, int size, UUID viewer) {
		boolean included = "included".equalsIgnoreCase(relation);
		if (relation != null && !relation.isBlank() && !included && !"made".equalsIgnoreCase(relation)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		String made = """
				(COALESCE(c.owner_user_id = :user, FALSE) OR COALESCE(c.owner_team_id IN
				   (SELECT m.team_id FROM team_members m WHERE m.user_id = :user AND m.role IN ('OWNER', 'ADMIN')), FALSE))""";
		// 개인·팀 소유 컬럼 중 하나는 항상 NULL 이라 각 비교를 FALSE 로 고정해야 NOT 이 NULL 이 되어 행이 빠지지 않는다.
		// included: 그 회원의 공개 서비스가 담겼지만 그 회원(또는 회원이 관리하는 팀)이 만들지 않은 공개 컬렉션
		String where = included
				? CollectionSql.PUBLIC_ONLY + " AND NOT " + made + """
						 AND c.collection_id IN (SELECT i.collection_id FROM collection_items i
						   JOIN services s ON s.service_id = i.service_id
						  WHERE s.owner_id = :user AND s.visibility_status = 'PUBLIC')"""
				: CollectionSql.PUBLIC_ONLY + " AND " + made;
		return page(where, "c.created_at DESC, c.collection_id DESC", Map.of("user", userId), viewer, page, size);
	}

	/** 한 팀의 컬렉션. 소유자·관리자가 보면 비공개·제재 컬렉션도 포함한다. */
	@Transactional(readOnly = true)
	public PageResult<Summary> ofTeam(long teamId, int page, int size, UUID viewer) {
		if (!teams.exists(teamId)) {
			throw new BusinessException(TeamErrorCode.TEAM_NOT_FOUND);
		}
		boolean manager = teams.role(teamId, viewer).map(TeamRole::canManage).orElse(false);
		return page("c.owner_team_id = :team" + (manager ? "" : " AND " + CollectionSql.PUBLIC_ONLY),
				"c.created_at DESC, c.collection_id DESC", Map.of("team", teamId), viewer, page, size);
	}

	/** 한 공개 서비스를 담은 공개 컬렉션. */
	@Transactional(readOnly = true)
	public PageResult<Summary> ofService(long serviceId, int page, int size, UUID viewer) {
		boolean publicService = jdbc.sql("SELECT EXISTS (SELECT 1 FROM services WHERE service_id = :s AND visibility_status = 'PUBLIC')")
			.param("s", serviceId)
			.query(Boolean.class)
			.single();
		if (!publicService) {
			return new PageResult<>(List.of(), page, size, 0);
		}
		return page(CollectionSql.PUBLIC_ONLY + " AND c.collection_id IN (SELECT i.collection_id FROM collection_items i WHERE i.service_id = :svc)",
				"c.created_at DESC, c.collection_id DESC", Map.of("svc", serviceId), viewer, page, size);
	}

}
