package com.webter.domain.webservice.repository;

import com.webter.domain.webservice.dto.ScorePeriod;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 탐색 기능의 조회: 태그 빈도 집계, 랜덤 발견, 유사 추천. 모두 공개 상태이며 사용 가능(운영 중)인 서비스만 대상으로 한다.
 * 결과는 서비스 id이고, 내용은 호출하는 쪽이 매번 읽는다.
 */
@Repository
@RequiredArgsConstructor
public class ServiceDiscoveryRepository {

	/** 공개이고 운영 중인 서비스 조건(별칭 s) */
	static final String ELIGIBLE = "s.visibility_status = 'PUBLIC' AND s.availability_status = 'AVAILABLE'";

	// 유사 추천 점수(초기값): 공통 태그당 3점, 현재 서비스의 대표 카테고리 일치 2점, 그 밖의 카테고리 일치 1점
	static final int TAG_POINTS = 3;

	static final int PRIMARY_CATEGORY_POINTS = 2;

	static final int CATEGORY_POINTS = 1;

	private static final String CATEGORY_FILTER = """
			 AND EXISTS (SELECT 1 FROM service_categories sc JOIN categories cat ON cat.category_id = sc.category_id
			             WHERE sc.service_id = s.service_id AND cat.is_active AND cat.code IN (:categories))""";

	private final NamedParameterJdbcTemplate jdbc;

	public record TagCount(String name, long services) {
	}

	/** 랜덤 선정 결과. candidates는 조건에 맞는 전체 서비스 수, reset은 제외 목록을 비우고 다시 뽑았는지다. */
	public record RandomPick(Long id, long candidates, boolean reset) {
	}

	/**
	 * 카테고리(비어 있으면 전체)에 속한 적격 서비스에 붙은 태그를 서로 다른 서비스 수 기준으로 센다.
	 * 같은 서비스는 여러 카테고리에 속해도 한 번만 센다. 서비스 수 내림차순, 같으면 이름순(코드 순서)이다.
	 */
	public List<TagCount> popularTags(Collection<String> categories, int minServices, int limit) {
		MapSqlParameterSource params = new MapSqlParameterSource("min", minServices).addValue("limit", limit);
		String category = "";
		if (!categories.isEmpty()) {
			category = CATEGORY_FILTER;
			params.addValue("categories", categories);
		}
		return jdbc.query("SELECT t.name, count(DISTINCT s.service_id) AS services FROM services s"
				+ " JOIN service_tags st ON st.service_id = s.service_id JOIN tags t ON t.tag_id = st.tag_id"
				+ " WHERE " + ELIGIBLE + category + " GROUP BY t.tag_id, t.name"
				+ " HAVING count(DISTINCT s.service_id) >= :min"
				+ " ORDER BY services DESC, t.normalized_name COLLATE \"C\" ASC LIMIT :limit", params,
				(rs, i) -> new TagCount(rs.getString("name"), rs.getLong("services")));
	}

	/**
	 * 적격 서비스 중 하나를 같은 확률로 뽑는다. excluded(최근 발견한 서비스, 최근 것부터)를 뺀 후보가 남아 있으면 그중에서,
	 * 남지 않았고 후보가 둘 이상이면 제외 목록을 비우되 가장 최근 것만 빼고, 후보가 하나뿐이면 그 서비스를 돌려준다.
	 * 후보가 없으면 id는 null이다.
	 */
	public RandomPick randomPick(Collection<String> categories, boolean mobileOnly, List<Long> excluded) {
		MapSqlParameterSource params = new MapSqlParameterSource();
		String where = ELIGIBLE;
		if (!categories.isEmpty()) {
			where += CATEGORY_FILTER;
			params.addValue("categories", categories);
		}
		if (mobileOnly) {
			where += " AND EXISTS (SELECT 1 FROM jsonb_array_elements_text(s.device_codes) d WHERE d = 'MOBILE')";
		}
		Long total = jdbc.queryForObject("SELECT count(*) FROM services s WHERE " + where, params, Long.class);
		long candidates = total == null ? 0 : total;
		if (candidates == 0) {
			return new RandomPick(null, 0, false);
		}
		Long fresh = pickOne(where, params, excluded);
		if (fresh != null) {
			return new RandomPick(fresh, candidates, false);
		}
		if (candidates == 1) {
			return new RandomPick(pickOne(where, params, List.of()), 1, true);
		}
		List<Long> latest = excluded.isEmpty() ? List.of() : List.of(excluded.getFirst());
		return new RandomPick(pickOne(where, params, latest), candidates, true);
	}

	private Long pickOne(String where, MapSqlParameterSource params, List<Long> excluded) {
		MapSqlParameterSource p = new MapSqlParameterSource(params.getValues());
		String sql = "SELECT s.service_id FROM services s WHERE " + where;
		if (!excluded.isEmpty()) {
			sql += " AND s.service_id NOT IN (:excluded)";
			p.addValue("excluded", excluded);
		}
		List<Long> ids = jdbc.queryForList(sql + " ORDER BY random() LIMIT 1", p, Long.class);
		return ids.isEmpty() ? null : ids.getFirst();
	}

	/**
	 * 한 서비스와 비슷한 적격 서비스 id. 공통 태그나 공통 카테고리가 있는 서비스만 후보로 하고, 공통 태그가 있는 서비스를
	 * 카테고리만 겹치는 서비스보다 앞에 둔다. 같은 단계 안에서는 점수, 같으면 최근 한 달 인기 점수, 같으면 최신순이다.
	 * 자기 자신은 뺀다. 같은 제작자의 다른 서비스는 포함한다. 후보가 부족하면 limit보다 적게 돌려준다.
	 */
	public List<Long> similarIds(long serviceId, int limit, Instant now) {
		MapSqlParameterSource params = new MapSqlParameterSource("id", serviceId).addValue("limit", limit)
			.addValue("since", Timestamp.from(ScorePeriod.MONTH.since(now)));
		return jdbc.queryForList("""
				SELECT c.service_id FROM (
				  SELECT s.service_id, s.created_at,
				    (SELECT count(*) FROM service_tags st
				      WHERE st.service_id = s.service_id
				        AND st.tag_id IN (SELECT ct.tag_id FROM service_tags ct WHERE ct.service_id = :id)) AS shared_tags,
				    (SELECT coalesce(sum(CASE WHEN mine.sort_order = 1 THEN %d ELSE %d END), 0)
				       FROM service_categories sc JOIN service_categories mine
				         ON mine.category_id = sc.category_id AND mine.service_id = :id
				      WHERE sc.service_id = s.service_id) AS category_points
				  FROM services s
				  WHERE %s AND s.service_id <> :id
				) c
				LEFT JOIN (SELECT service_id, sum(weight) AS score FROM (%s) x WHERE ts >= :since GROUP BY service_id) pop
				  ON pop.service_id = c.service_id
				WHERE c.shared_tags > 0 OR c.category_points > 0
				ORDER BY (c.shared_tags > 0) DESC, (c.shared_tags * %d + c.category_points) DESC,
				         coalesce(pop.score, 0) DESC, c.created_at DESC, c.service_id DESC
				LIMIT :limit""".formatted(PRIMARY_CATEGORY_POINTS, CATEGORY_POINTS, ELIGIBLE, ServiceQueryRepository.SCORE_EVENTS,
				TAG_POINTS), params, Long.class);
	}

}
