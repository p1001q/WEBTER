package com.webter.domain.user.service;

import com.webter.domain.user.dto.UserSearchResponse;
import com.webter.domain.user.dto.UserSearchResponse.Item;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserSearchService {

	private final JdbcClient jdbc;

	// POSITION으로 검색어를 문자 그대로 비교한다. %, _도 검색 범위를 넓히지 않는다.
	private static final String MATCH = """
			FROM users
			WHERE visibility_status = 'PUBLIC' AND account_status <> 'SUSPENDED'
			  AND (position(lower(:q) in lower(username)) > 0
			    OR position(lower(:q) in lower(nickname)) > 0)
			""";

	/**
	 * 서비스 검색에서 서비스 묶음을 먼저 보여 줄 회원 한 명을 고른다. 없으면 null.
	 * 1) 공개 아이디 완전 일치(아이디는 전체에서 유일) 2) 닉네임 완전 일치: 같은 닉네임이 여럿이면 임의로 고르지 않고 없음
	 * 3) 부분 일치: 검색어가 아이디·닉네임에서 차지하는 비율이 가장 높은 한 명, 최고 비율이 같은 회원이 여럿이면 없음.
	 * 아이디 완전 일치는 닉네임 중복과 무관하게 항상 먼저 적용한다.
	 */
	@Transactional(readOnly = true)
	public Item bestServiceOwner(String query) {
		String q = query == null ? "" : query.strip();
		if (q.length() > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (q.startsWith("@")) {
			q = q.substring(1).strip();
		}
		if (q.isEmpty()) {
			return null;
		}
		String base = """
				SELECT user_id, username, nickname, avatar_url, coalesce(bio, '') AS bio FROM users
				WHERE visibility_status = 'PUBLIC' AND account_status <> 'SUSPENDED'
				""";
		var byId = jdbc.sql(base + " AND lower(username) = lower(:q)").param("q", q).query(this::item).list();
		if (byId.size() == 1) {
			return byId.get(0);
		}
		var byNick = jdbc.sql(base + " AND lower(nickname) = lower(:q) ORDER BY user_id LIMIT 2").param("q", q)
			.query(this::item).list();
		if (byNick.size() == 1) {
			return byNick.get(0);
		}
		if (byNick.size() > 1) {
			return null;
		}
		var partial = jdbc.sql("""
				SELECT user_id, username, nickname, avatar_url, coalesce(bio, '') AS bio,
				  greatest(
				    CASE WHEN position(lower(:q) in lower(username)) > 0
				      THEN char_length(:q)::float8 / char_length(username) ELSE 0 END,
				    CASE WHEN position(lower(:q) in lower(nickname)) > 0
				      THEN char_length(:q)::float8 / char_length(nickname) ELSE 0 END) AS ratio
				FROM users
				WHERE visibility_status = 'PUBLIC' AND account_status <> 'SUSPENDED'
				  AND (position(lower(:q) in lower(username)) > 0 OR position(lower(:q) in lower(nickname)) > 0)
				ORDER BY ratio DESC, user_id LIMIT 2
				""").param("q", q).query((rs, i) -> new Object[] { item(rs, i), rs.getDouble("ratio") }).list();
		if (partial.isEmpty()) {
			return null;
		}
		if (partial.size() > 1 && Double.compare((Double) partial.get(0)[1], (Double) partial.get(1)[1]) == 0) {
			return null;
		}
		return (Item) partial.get(0)[0];
	}

	private Item item(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
		return new Item(rs.getObject("user_id", UUID.class), rs.getString("username"), rs.getString("nickname"),
				rs.getString("avatar_url"), rs.getString("bio"));
	}

	@Transactional(readOnly = true)
	public UserSearchResponse search(String query, int page, int size) {
		String q = query == null ? "" : query.strip();
		if (q.length() > 100 || page < 0 || size < 1 || size > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (q.startsWith("@")) {
			q = q.substring(1).strip();
		}
		if (q.isEmpty()) {
			return new UserSearchResponse(List.of(), page, size, 0);
		}
		long total = jdbc.sql("SELECT count(*) " + MATCH).param("q", q).query(Long.class).single();
		List<Item> items = jdbc.sql("""
				SELECT user_id, username, nickname, avatar_url, coalesce(bio, '') AS bio
				""" + MATCH + """
				ORDER BY CASE
				  WHEN lower(username) = lower(:q) THEN 0
				  WHEN lower(nickname) = lower(:q) THEN 1
				  WHEN position(lower(:q) in lower(username)) = 1 THEN 2
				  WHEN position(lower(:q) in lower(nickname)) = 1 THEN 3
				  ELSE 4 END, lower(username), user_id
				LIMIT :size OFFSET :offset
				""")
			.param("q", q)
			.param("size", size)
			.param("offset", (long) page * size)
			.query((rs, i) -> new Item(rs.getObject("user_id", UUID.class), rs.getString("username"),
					rs.getString("nickname"), rs.getString("avatar_url"), rs.getString("bio")))
			.list();
		return new UserSearchResponse(items, page, size, total);
	}

}
