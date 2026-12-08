package com.webter.domain.webservice.repository;

import com.webter.domain.webservice.dto.ScorePeriod;
import com.webter.domain.webservice.dto.OwnerKind;
import com.webter.domain.webservice.dto.ServiceSearchCondition;
import com.webter.domain.webservice.dto.ServiceSort;
import com.webter.domain.webservice.service.SearchExpressions;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 공개 서비스 목록의 조건 검색·정렬과 서비스별 집계. 조건·정렬이 점수·검색어에 따라 달라 SQL로 직접 조회한다.
 * 집계는 목록의 서비스 id를 모아 한 번에 읽는다.
 */
@Repository
@RequiredArgsConstructor
public class ServiceQueryRepository {

	public static final int CLICK_WEIGHT = 1;

	public static final int RECOMMEND_WEIGHT = 3;

	public static final int SAVE_WEIGHT = 5;

	// 점수의 근거가 되는 이용하기·추천·저장 기록을 시각과 가중치로 모은다.
	static final String SCORE_EVENTS = """
			SELECT service_id, occurred_at AS ts, %d AS weight FROM service_events
			WHERE event_type = 'LAUNCH' AND is_counted
			UNION ALL
			SELECT service_id, archived_through AS ts, counted_total * %d AS weight FROM service_event_archive
			WHERE event_type = 'LAUNCH' AND counted_total > 0
			UNION ALL
			SELECT service_id, coalesce(recommended_at, created_at) AS ts, %d AS weight FROM reviews
			WHERE rating = 'RECOMMEND' AND visibility_status = 'PUBLIC' AND NOT is_creator_review
			UNION ALL
			SELECT service_id, created_at AS ts, %d AS weight FROM service_reactions WHERE reaction_type = 'SAVE'
			""".formatted(CLICK_WEIGHT, CLICK_WEIGHT, RECOMMEND_WEIGHT, SAVE_WEIGHT);

	private final NamedParameterJdbcTemplate jdbc;

	/**
	 * 한 페이지의 서비스 id. directTotal은 검색어와 직접 일치한 서비스 수이고, 정렬에서 이들이 표현으로만 연결된 서비스보다 앞선다.
	 * mappedCategories는 검색어의 표현으로 연결한 카테고리 코드다.
	 */
	public record IdPage(List<Long> ids, long total, long directTotal, List<String> mappedCategories) {
	}

	/** 검색어 어절 중 혼자서는 찾을 대상이 아닌 말. 다른 어절이 있을 때만 뺀다 */
	private static final Set<String> FILLER_WORDS = Set.of("같은", "비슷한", "관련", "추천", "도움", "좋은", "만한", "될만한",
			"쓸만한", "할만한");

	public record Counts(long views, long clicks, long likes, long saves, long up, long down, long none,
			long score3, long scoreWeek, long scoreMonth, long scoreDay) {

		public static final Counts EMPTY = new Counts(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

	}

	/** 운영 중인 공개 서비스의 전체 수와 카테고리별 수(서비스 하나가 여러 카테고리에 속하면 각각에 센다). */
	public CategoryCounts categoryCounts() {
		Long total = jdbc.queryForObject(
				"SELECT count(*) FROM services s WHERE s.visibility_status = 'PUBLIC' AND s.availability_status = 'AVAILABLE'",
				new MapSqlParameterSource(), Long.class);
		java.util.Map<String, Long> byCategory = new java.util.LinkedHashMap<>();
		jdbc.query("""
				SELECT cat.code, count(DISTINCT s.service_id) AS total FROM services s
				JOIN service_categories sc ON sc.service_id = s.service_id
				JOIN categories cat ON cat.category_id = sc.category_id
				WHERE s.visibility_status = 'PUBLIC' AND s.availability_status = 'AVAILABLE'
				GROUP BY cat.code ORDER BY cat.code """.strip(), new MapSqlParameterSource(),
				rs -> {
					byCategory.put(rs.getString("code"), rs.getLong("total"));
				});
		return new CategoryCounts(total == null ? 0 : total, byCategory);
	}

	public record CategoryCounts(long total, java.util.Map<String, Long> byCategory) {

	}

	/** 조건에 맞는 공개 서비스의 id를 정렬 순서대로 한 페이지 돌려준다. */
	public IdPage findPublicIds(ServiceSearchCondition c, Instant now) {
		MapSqlParameterSource params = new MapSqlParameterSource();
		List<String> where = new ArrayList<>();
		where.add("s.visibility_status = 'PUBLIC'");
		if (!c.categories().isEmpty()) {
			where.add("""
					EXISTS (SELECT 1 FROM service_categories sc JOIN categories cat ON cat.category_id = sc.category_id
					        WHERE sc.service_id = s.service_id AND cat.code IN (:categories))""");
			params.addValue("categories", c.categories());
		}
		if (!c.tag().isEmpty()) {
			// 정확히 일치하는 태그 하나. 검색어의 부분 일치와 별개이며 카테고리·다른 필터와 AND다
			where.add("""
					EXISTS (SELECT 1 FROM service_tags tst JOIN tags tt ON tt.tag_id = tst.tag_id
					        WHERE tst.service_id = s.service_id AND tt.normalized_name = :tag)""");
			params.addValue("tag", c.tag());
		}
		if (!c.projectTypes().isEmpty()) {
			where.add("s.project_type IN (:projectTypes)");
			params.addValue("projectTypes", names(c.projectTypes()));
		}
		if (!c.prices().isEmpty()) {
			where.add("s.price_type IN (:prices)");
			params.addValue("prices", names(c.prices()));
		}
		if (c.teamId() != null) {
			where.add("s.team_id = :teamId");
			params.addValue("teamId", c.teamId());
		}
		if (c.ownerUserId() != null) {
			where.add("s.team_id IS NULL AND s.owner_id = :ownerUser");
			params.addValue("ownerUser", c.ownerUserId());
		}
		if (c.ownerKind() != null) {
			where.add(c.ownerKind() == OwnerKind.TEAM ? "s.team_id IS NOT NULL" : "s.team_id IS NULL");
		}
		if (!c.availabilities().isEmpty()) {
			where.add("s.availability_status IN (:availabilities)");
			params.addValue("availabilities", names(c.availabilities()));
		}
		if (!c.devices().isEmpty()) {
			where.add("EXISTS (SELECT 1 FROM jsonb_array_elements_text(s.device_codes) d WHERE d IN (:devices))");
			params.addValue("devices", names(c.devices()));
		}
		if (!c.languages().isEmpty()) {
			where.add("EXISTS (SELECT 1 FROM jsonb_array_elements_text(s.language_codes) l WHERE l IN (:languages))");
			params.addValue("languages", names(c.languages()));
		}

		// 검색: 이름·소개·설명·태그·카테고리 이름과 직접 일치하거나, 검색어의 표현과 연결된 카테고리의 서비스
		String relevance = relevance(c.query(), params);
		List<String> mapped = SearchExpressions.categoriesFor(c.query());
		String direct = relevance == null ? null : "(" + relevance + ") > 0";
		String groupOrder = "";
		if (direct != null) {
			if (mapped.isEmpty()) {
				where.add(direct);
			}
			else {
				params.addValue("mapped", mapped);
				where.add("(" + direct + " OR EXISTS (SELECT 1 FROM service_categories msc"
						+ " JOIN categories mc ON mc.category_id = msc.category_id"
						+ " WHERE msc.service_id = s.service_id AND mc.is_active AND mc.code IN (:mapped)))");
				// 직접 일치한 서비스를 표현으로만 연결된 서비스보다 항상 앞에 둔다
				groupOrder = "CASE WHEN " + direct + " THEN 0 ELSE 1 END, ";
			}
		}

		String join = "";
		String order = "s.created_at DESC, s.service_id DESC";
		if (c.sort() == ServiceSort.TRENDING || c.sort() == ServiceSort.POPULAR) {
			ScorePeriod period = c.sort() == ServiceSort.TRENDING ? ScorePeriod.THREE_DAYS : c.period();
			params.addValue("since", Timestamp.from(period.since(now)));
			join = " LEFT JOIN (SELECT service_id, sum(weight) AS score FROM (" + SCORE_EVENTS
					+ ") x WHERE ts >= :since GROUP BY service_id) sc ON sc.service_id = s.service_id";
			order = "coalesce(sc.score, 0) DESC, " + order;
		}
		else if (c.sort() == ServiceSort.RELEVANCE && relevance != null) {
			order = "(" + relevance + ") DESC, " + order;
		}
		if (c.reverse()) {
			order = order.replace(" DESC", " ASC");
		}
		if (!c.preferCategories().isEmpty()) {
			// 관심 카테고리를 먼저(뒤집으면 나중에). 정렬 안에서 서로의 순서는 그대로다
			params.addValue("prefer", c.preferCategories());
			order = "CASE WHEN EXISTS (SELECT 1 FROM service_categories psc JOIN categories pc ON pc.category_id = psc.category_id"
					+ " WHERE psc.service_id = s.service_id AND pc.code IN (:prefer)) THEN " + (c.reverse() ? "1 ELSE 0" : "0 ELSE 1")
					+ " END, " + order;
		}
		order = groupOrder + order;

		String from = " FROM services s" + join + " WHERE " + String.join(" AND ", where);
		Long total = jdbc.queryForObject("SELECT count(*)" + from, params, Long.class);
		Long directTotal = groupOrder.isEmpty() ? total
				: jdbc.queryForObject("SELECT count(*)" + from + " AND " + direct, params, Long.class);
		params.addValue("limit", c.size());
		params.addValue("offset", (long) c.page() * c.size());
		List<Long> ids = jdbc.queryForList("SELECT s.service_id" + from + " ORDER BY " + order
				+ " LIMIT :limit OFFSET :offset", params, Long.class);
		return new IdPage(ids, total == null ? 0 : total, directTotal == null ? 0 : directTotal,
				direct == null ? List.of() : mapped);
	}

	/** 한 회원의 개인 서비스와 소속 팀의 서비스 id(공개 여부와 무관, 최신순). */
	public List<Long> findOwnedIds(java.util.UUID ownerId) {
		return jdbc.queryForList("SELECT s.service_id FROM services s WHERE (s.team_id IS NULL AND s.owner_id = :owner) "
				+ "OR s.team_id IN (SELECT m.team_id FROM team_members m WHERE m.user_id = :owner) "
				+ "ORDER BY s.created_at DESC, s.service_id DESC", new MapSqlParameterSource("owner", ownerId), Long.class);
	}

	/**
	 * 프로필 서비스 탭용 공개 서비스 id. scope: personal(개인 서비스), team(소속 팀의 서비스), all(둘 다). 최신순.
	 */
	public IdPage findUserPublicIds(java.util.UUID userId, String scope, int page, int size) {
		String owner = switch (scope) {
			case "personal" -> "(s.team_id IS NULL AND s.owner_id = :user)";
			case "team" -> "s.team_id IN (SELECT m.team_id FROM team_members m WHERE m.user_id = :user)";
			default -> "((s.team_id IS NULL AND s.owner_id = :user) OR s.team_id IN "
					+ "(SELECT m.team_id FROM team_members m WHERE m.user_id = :user))";
		};
		String from = " FROM services s WHERE s.visibility_status = 'PUBLIC' AND " + owner;
		MapSqlParameterSource params = new MapSqlParameterSource("user", userId);
		Long total = jdbc.queryForObject("SELECT count(*)" + from, params, Long.class);
		params.addValue("limit", size).addValue("offset", (long) page * size);
		List<Long> ids = jdbc.queryForList("SELECT s.service_id" + from
				+ " ORDER BY s.created_at DESC, s.service_id DESC LIMIT :limit OFFSET :offset", params, Long.class);
		long t = total == null ? 0 : total;
		return new IdPage(ids, t, t, List.of());
	}

	/** 한 팀의 공개 서비스 id(최신순). */
	public IdPage findTeamPublicIds(long teamId, int page, int size) {
		String from = " FROM services s WHERE s.visibility_status = 'PUBLIC' AND s.team_id = :team";
		MapSqlParameterSource params = new MapSqlParameterSource("team", teamId);
		Long total = jdbc.queryForObject("SELECT count(*)" + from, params, Long.class);
		params.addValue("limit", size).addValue("offset", (long) page * size);
		List<Long> ids = jdbc.queryForList("SELECT s.service_id" + from
				+ " ORDER BY s.created_at DESC, s.service_id DESC LIMIT :limit OFFSET :offset", params, Long.class);
		long t = total == null ? 0 : total;
		return new IdPage(ids, t, t, List.of());
	}

	// 검색어의 어절마다 이름 3점, 태그 2점, 한 줄 소개·설명·카테고리 이름 1점을 더한다(어절 중 하나라도 맞으면 결과에 든다)
	private String relevance(String query, MapSqlParameterSource params) {
		if (query.isEmpty()) {
			return null;
		}
		List<String> terms = new ArrayList<>();
		int i = 0;
		for (String word : searchWords(query)) {
			String name = "w" + i++;
			params.addValue(name, "%" + escapeLike(word) + "%");
			terms.add("(CASE WHEN lower(s.name) LIKE :" + name + " ESCAPE '\\' THEN 3 ELSE 0 END"
					+ " + CASE WHEN EXISTS (SELECT 1 FROM service_tags st JOIN tags t ON t.tag_id = st.tag_id"
					+ " WHERE st.service_id = s.service_id AND lower(t.name) LIKE :" + name + " ESCAPE '\\') THEN 2 ELSE 0 END"
					+ " + CASE WHEN lower(s.tagline || ' ' || coalesce(s.description_markdown, '')) LIKE :" + name
					+ " ESCAPE '\\' THEN 1 ELSE 0 END"
					+ " + CASE WHEN EXISTS (SELECT 1 FROM service_categories rsc JOIN categories rc ON rc.category_id = rsc.category_id"
					+ " WHERE rsc.service_id = s.service_id AND rc.is_active AND lower(rc.name) LIKE :" + name
					+ " ESCAPE '\\') THEN 1 ELSE 0 END)");
		}
		return terms.isEmpty() ? null : String.join(" + ", terms);
	}

	/**
	 * 검색어를 어절로 나눈다. 다른 어절이 있으면 한 글자 어절(예: "것")과 꾸밈말(예: "같은")은 빼서
	 * "엑셀 같은 것"이 "것"이 들어간 무관한 서비스와 직접 일치하지 않게 한다.
	 */
	static List<String> searchWords(String query) {
		List<String> words = java.util.Arrays.stream(query.toLowerCase().split("\\s+")).filter(w -> !w.isBlank()).toList();
		List<String> meaningful = words.stream()
			.filter(w -> w.codePointCount(0, w.length()) > 1 && !FILLER_WORDS.contains(w))
			.toList();
		return meaningful.isEmpty() ? words : meaningful;
	}

	private static String escapeLike(String word) {
		return word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	private static <E extends Enum<E>> List<String> names(Collection<E> values) {
		return values.stream().map(Enum::name).toList();
	}

	/** 서비스별 조회·실행·좋아요·저장·평가 수와 기간별 점수. 기록이 없는 서비스는 모두 0이다. */
	public Map<Long, Counts> counts(Collection<Long> ids, Instant now) {
		Map<Long, Counts> result = new HashMap<>();
		if (ids.isEmpty()) {
			return result;
		}
		MapSqlParameterSource params = new MapSqlParameterSource("ids", ids)
			.addValue("d3", Timestamp.from(ScorePeriod.THREE_DAYS.since(now)))
			.addValue("w", Timestamp.from(ScorePeriod.WEEK.since(now)))
			.addValue("m", Timestamp.from(ScorePeriod.MONTH.since(now)))
			.addValue("day", Timestamp.from(ScorePeriod.DAY.since(now)));
		Map<Long, long[]> raw = new HashMap<>();
		jdbc.query("""
				SELECT service_id,
				       count(*) FILTER (WHERE event_type = 'VIEW') AS views,
				       count(*) FILTER (WHERE event_type = 'LAUNCH') AS clicks
				FROM service_events WHERE is_counted AND service_id IN (:ids) GROUP BY service_id""", params, rs -> {
			long[] v = raw.computeIfAbsent(rs.getLong("service_id"), k -> new long[11]);
			v[0] = rs.getLong("views");
			v[1] = rs.getLong("clicks");
		});
		// 파기되어 누적 표로 옮겨진 공식 조회·이용하기 수를 더한다(원본 COUNT에만 의존하지 않는다)
		jdbc.query("""
				SELECT service_id,
				       coalesce(sum(counted_total) FILTER (WHERE event_type = 'VIEW'), 0) AS views,
				       coalesce(sum(counted_total) FILTER (WHERE event_type = 'LAUNCH'), 0) AS clicks
				FROM service_event_archive WHERE service_id IN (:ids) GROUP BY service_id""", params, rs -> {
			long[] v = raw.computeIfAbsent(rs.getLong("service_id"), k -> new long[11]);
			v[0] += rs.getLong("views");
			v[1] += rs.getLong("clicks");
		});
		jdbc.query("""
				SELECT service_id,
				       count(*) FILTER (WHERE reaction_type = 'LIKE') AS likes,
				       count(*) FILTER (WHERE reaction_type = 'SAVE') AS saves
				FROM service_reactions WHERE service_id IN (:ids) GROUP BY service_id""", params, rs -> {
			long[] v = raw.computeIfAbsent(rs.getLong("service_id"), k -> new long[11]);
			v[2] = rs.getLong("likes");
			v[3] = rs.getLong("saves");
		});
		// 평가: 제작자 리뷰와 숨겨진 리뷰는 제외한다. 미설정은 글이 있는 리뷰만 센다
		jdbc.query("""
				SELECT service_id,
				       count(*) FILTER (WHERE rating = 'RECOMMEND') AS up,
				       count(*) FILTER (WHERE rating = 'NOT_RECOMMEND') AS down,
				       count(*) FILTER (WHERE rating = 'NONE' AND btrim(content) <> '') AS none
				FROM reviews WHERE visibility_status = 'PUBLIC' AND NOT is_creator_review AND service_id IN (:ids)
				GROUP BY service_id""", params, rs -> {
			long[] v = raw.computeIfAbsent(rs.getLong("service_id"), k -> new long[11]);
			v[4] = rs.getLong("up");
			v[5] = rs.getLong("down");
			v[6] = rs.getLong("none");
		});
		jdbc.query("SELECT service_id,"
				+ " coalesce(sum(CASE WHEN ts >= :d3 THEN weight END), 0) AS s3,"
				+ " coalesce(sum(CASE WHEN ts >= :w THEN weight END), 0) AS sw,"
				+ " coalesce(sum(CASE WHEN ts >= :m THEN weight END), 0) AS sm,"
				+ " coalesce(sum(CASE WHEN ts >= :day THEN weight END), 0) AS sd"
				+ " FROM (" + SCORE_EVENTS + ") x WHERE service_id IN (:ids) GROUP BY service_id", params, rs -> {
			long[] v = raw.computeIfAbsent(rs.getLong("service_id"), k -> new long[11]);
			v[7] = rs.getLong("s3");
			v[8] = rs.getLong("sw");
			v[9] = rs.getLong("sm");
			v[10] = rs.getLong("sd");
		});
		raw.forEach((id, v) -> result.put(id, new Counts(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10])));
		return result;
	}

	/** 주어진 서비스 중 지금 공개 상태인 것만, 받은 순서를 유지해 돌려준다. */
	public List<Long> publicAmong(List<Long> ids) {
		if (ids.isEmpty()) {
			return List.of();
		}
		Set<Long> visible = new java.util.HashSet<>(jdbc.queryForList(
				"SELECT service_id FROM services WHERE service_id IN (:ids) AND visibility_status = 'PUBLIC'",
				new MapSqlParameterSource("ids", ids), Long.class));
		return ids.stream().filter(visible::contains).toList();
	}

	/** 서비스별 카테고리 코드(선택 순서). */
	public Map<Long, List<String>> categoryCodes(Collection<Long> ids) {
		return strings(ids, """
				SELECT sc.service_id, c.code AS value FROM service_categories sc
				JOIN categories c ON c.category_id = sc.category_id
				WHERE sc.service_id IN (:ids) ORDER BY sc.service_id, sc.sort_order""");
	}

	/** 서비스별 태그 이름. */
	public Map<Long, List<String>> tagNames(Collection<Long> ids) {
		return strings(ids, """
				SELECT st.service_id, t.name AS value FROM service_tags st
				JOIN tags t ON t.tag_id = st.tag_id
				WHERE st.service_id IN (:ids) ORDER BY st.service_id, t.name""");
	}

	private Map<Long, List<String>> strings(Collection<Long> ids, String sql) {
		Map<Long, List<String>> result = new HashMap<>();
		if (ids.isEmpty()) {
			return result;
		}
		jdbc.query(sql, new MapSqlParameterSource("ids", ids), rs -> {
			result.computeIfAbsent(rs.getLong("service_id"), k -> new ArrayList<>()).add(rs.getString("value"));
		});
		return result;
	}

}
