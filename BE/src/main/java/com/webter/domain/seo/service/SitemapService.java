package com.webter.domain.seo.service;

import com.webter.domain.seo.dto.SitemapDtos.Counts;
import com.webter.domain.seo.dto.SitemapDtos.Entry;
import com.webter.domain.seo.dto.SitemapDtos.Page;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사이트맵용 공개 대상 경량 목록. 새 테이블 없이 기존 테이블을 읽으며, 요청마다 공개 상태를 다시 확인한다.
 * 추천·검색의 "공개 + 이용 가능" 조건과 달리 운영 중지 서비스도 공개 상태면 포함한다.
 * 비공개·임시 비공개·제재·삭제 대상은 제외하고, 수정 시각은 실제 행(과 하위 변경)의 시각이다.
 * 순회는 id 오름차순 커서(keyset)라 중간에 등록·삭제가 있어도 이미 받은 항목이 중복되지 않는다.
 */
@Service
@RequiredArgsConstructor
public class SitemapService {

	public static final int DEFAULT_SIZE = 1000;

	public static final int MAX_SIZE = 5000;

	private final JdbcClient jdbc;

	private static final String SERVICES = """
			SELECT s.service_id AS id,
			       GREATEST(s.updated_at, COALESCE((SELECT max(v.created_at) FROM service_versions v
			                                        WHERE v.service_id = s.service_id), s.updated_at)) AS modified
			FROM services s WHERE s.visibility_status = 'PUBLIC'""";

	private static final String COLLECTIONS = """
			SELECT c.collection_id AS id,
			       GREATEST(c.updated_at, COALESCE((SELECT max(i.added_at) FROM collection_items i
			                                        WHERE i.collection_id = c.collection_id), c.updated_at)) AS modified
			FROM collections c WHERE c.visibility = 'PUBLIC' AND c.moderation_status = 'NORMAL'""";

	private static final String TEAMS = """
			SELECT t.team_id AS id, t.updated_at AS modified
			FROM teams t WHERE t.visibility_status = 'PUBLIC'""";

	// 회원 검색과 같은 공개 기준: 공개 상태이고 정지되지 않은 회원
	private static final String USERS = """
			SELECT u.user_id AS id, u.updated_at AS modified
			FROM users u WHERE u.visibility_status = 'PUBLIC' AND u.account_status <> 'SUSPENDED'""";

	@Transactional(readOnly = true)
	public Counts counts() {
		return new Counts(count("services s WHERE s.visibility_status = 'PUBLIC'"),
				count("collections c WHERE c.visibility = 'PUBLIC' AND c.moderation_status = 'NORMAL'"),
				count("teams t WHERE t.visibility_status = 'PUBLIC'"),
				count("users u WHERE u.visibility_status = 'PUBLIC' AND u.account_status <> 'SUSPENDED'"));
	}

	private long count(String fromWhere) {
		return jdbc.sql("SELECT count(*) FROM " + fromWhere).query(Long.class).single();
	}

	@Transactional(readOnly = true)
	public Page services(String after, Integer size) {
		return page(SERVICES, "s.service_id", after, size, false);
	}

	@Transactional(readOnly = true)
	public Page collections(String after, Integer size) {
		return page(COLLECTIONS, "c.collection_id", after, size, false);
	}

	@Transactional(readOnly = true)
	public Page teams(String after, Integer size) {
		return page(TEAMS, "t.team_id", after, size, false);
	}

	@Transactional(readOnly = true)
	public Page users(String after, Integer size) {
		return page(USERS, "u.user_id", after, size, true);
	}

	private Page page(String base, String idColumn, String after, Integer size, boolean uuid) {
		int limit = size == null ? DEFAULT_SIZE : size;
		if (limit < 1 || limit > MAX_SIZE) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		Object cursor = null;
		if (after != null && !after.isEmpty()) {
			try {
				cursor = uuid ? UUID.fromString(after) : (Object) Long.parseLong(after);
			}
			catch (IllegalArgumentException e) {
				throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
			}
		}
		String sql = base + (cursor == null ? "" : " AND " + idColumn + " > :after") + " ORDER BY " + idColumn
				+ " LIMIT :limit";
		var query = jdbc.sql(sql).param("limit", limit + 1);
		if (cursor != null) {
			query = query.param("after", cursor);
		}
		List<Entry> rows = new ArrayList<>(query.query((rs, i) -> {
			Timestamp modified = rs.getTimestamp("modified");
			return new Entry(rs.getString("id"), modified.toInstant());
		}).list());
		String next = null;
		if (rows.size() > limit) {
			rows.remove(rows.size() - 1);
			next = rows.get(rows.size() - 1).id();
		}
		return new Page(rows, next);
	}

}
