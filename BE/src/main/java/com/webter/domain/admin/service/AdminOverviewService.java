package com.webter.domain.admin.service;

import com.webter.domain.admin.dto.AdminView.CategoryCount;
import com.webter.domain.admin.dto.AdminView.Dashboard;
import com.webter.domain.admin.dto.AdminView.Pending;
import com.webter.domain.admin.dto.AdminView.AssetRef;
import com.webter.domain.admin.dto.AdminView.TagCount;
import com.webter.domain.admin.dto.AdminView.Taxonomy;
import com.webter.domain.admin.dto.AdminView.Totals;
import com.webter.domain.admin.dto.AdminView.TrendPoint;
import com.webter.domain.report.dto.ModerationView.Page;
import com.webter.domain.report.repository.ReportTargetStore;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영 대시보드와 카테고리·태그 현황(정책 Q284~289, Q328~332). 수치는 모두 WEBTER DB의 현재 상태다. GA4·Clarity·Search Console
 * 같은 외부 분석 도구의 수집 상태는 여기서 판단하지 않는다. 카테고리·태그는 조회만 하며 순위를 바꾸거나 카테고리를 만들고 지우거나
 * 태그를 합치는 기능은 없다.
 */
@Service
@RequiredArgsConstructor
public class AdminOverviewService {

	private static final Map<String, Integer> RANGE_DAYS = Map.of("today", 1, "7d", 7, "30d", 30, "90d", 90);

	private final AdminGuard guard;

	private final JdbcClient jdbc;

	@Transactional(readOnly = true)
	public Dashboard dashboard(UUID adminId, String range) {
		guard.require(adminId);
		String key = range == null || range.isBlank() ? "7d" : range;
		Integer days = RANGE_DAYS.get(key);
		if (days == null) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		var totals = new Totals(count("users"), count("services"), count("teams"), count("collections"),
				count("community_posts"));
		long openReports = jdbc.sql("SELECT count(*) FROM reports WHERE status = 'OPEN'").query(Long.class).single();
		long openTargets = jdbc.sql("SELECT count(*) FROM (SELECT 1 FROM reports WHERE status = 'OPEN' GROUP BY target_type, target_key) t")
			.query(Long.class)
			.single();
		long hidden = jdbc.sql("SELECT count(*) FROM (" + ReportTargetStore.temporarilyHiddenKeysSql() + ") t")
			.query(Long.class)
			.single();
		long inquiries = jdbc.sql("SELECT count(*) FROM inquiries WHERE status <> 'ANSWERED'").query(Long.class).single();
		long suggestions = jdbc
			.sql("SELECT count(*) FROM community_posts WHERE board = 'SUGGESTION' AND suggestion_status = 'RECEIVED'")
			.query(Long.class)
			.single();
		List<TrendPoint> trend = jdbc.sql("""
				SELECT d::date AS day,
				       (SELECT count(*) FROM users u WHERE (u.created_at AT TIME ZONE 'Asia/Seoul')::date = d::date),
				       (SELECT count(*) FROM services s WHERE (s.created_at AT TIME ZONE 'Asia/Seoul')::date = d::date)
				FROM generate_series((now() AT TIME ZONE 'Asia/Seoul')::date - (CAST(:n AS integer) - 1),
				                     (now() AT TIME ZONE 'Asia/Seoul')::date, interval '1 day') d
				ORDER BY d""")
			.param("n", days)
			.query((rs, i) -> new TrendPoint(rs.getString(1), rs.getLong(2), rs.getLong(3)))
			.list();
		return new Dashboard(key, totals, new Pending(openTargets, openReports, hidden, inquiries, suggestions), trend);
	}

	/** 카테고리별 등록 서비스 수. 전체(숨김 포함)와 공개 서비스 수를 나눠 보여 준다. */
	@Transactional(readOnly = true)
	public Taxonomy categories(UUID adminId) {
		guard.require(adminId);
		var rows = jdbc.sql("""
				SELECT c.category_id, c.code, c.name, c.is_active, count(s.service_id),
				       count(s.service_id) FILTER (WHERE s.visibility_status = 'PUBLIC')
				FROM categories c
				LEFT JOIN service_categories sc ON sc.category_id = c.category_id
				LEFT JOIN services s ON s.service_id = sc.service_id
				GROUP BY c.category_id, c.code, c.name, c.is_active, c.sort_order
				ORDER BY c.sort_order""")
			.query((rs, i) -> new CategoryCount(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4),
					rs.getLong(5), rs.getLong(6)))
			.list();
		return new Taxonomy(rows, count("services"));
	}

	/** 실제 등록된 태그와 사용 빈도(많은 순, 같으면 이름순). 순위를 수정하는 기능은 없다. */
	@Transactional(readOnly = true)
	public Page<TagCount> tags(UUID adminId, String query, int page) {
		guard.require(adminId);
		checkPage(page);
		var rows = jdbc.sql("""
				SELECT t.tag_id, t.name, count(s.service_id), count(s.service_id) FILTER (WHERE s.visibility_status = 'PUBLIC')
				FROM tags t
				JOIN service_tags st ON st.tag_id = t.tag_id
				JOIN services s ON s.service_id = st.service_id
				WHERE (CAST(:q AS varchar) IS NULL OR t.normalized_name LIKE :q ESCAPE '\\')
				GROUP BY t.tag_id, t.name
				ORDER BY count(s.service_id) FILTER (WHERE s.visibility_status = 'PUBLIC') DESC, count(s.service_id) DESC, t.name
				LIMIT :limit OFFSET :offset""")
			.param("q", AdminDirectoryService.like(query == null ? null : query.toLowerCase(java.util.Locale.ROOT)))
			.param("limit", AdminHistoryService.PAGE_SIZE + 1)
			.param("offset", (long) page * AdminHistoryService.PAGE_SIZE)
			.query((rs, i) -> new TagCount(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getLong(4)))
			.list();
		return AdminHistoryService.slice(rows, page);
	}

	/** 한 태그가 붙은 서비스(관련 서비스). */
	@Transactional(readOnly = true)
	public Page<AssetRef> tagServices(UUID adminId, long tagId, int page) {
		guard.require(adminId);
		checkPage(page);
		var rows = jdbc.sql("""
				SELECT s.service_id::text, s.name, s.visibility_status, s.availability_status
				FROM service_tags st JOIN services s ON s.service_id = st.service_id
				WHERE st.tag_id = :t
				ORDER BY s.created_at DESC, s.service_id DESC LIMIT :limit OFFSET :offset""")
			.param("t", tagId)
			.param("limit", AdminHistoryService.PAGE_SIZE + 1)
			.param("offset", (long) page * AdminHistoryService.PAGE_SIZE)
			.query((rs, i) -> new AssetRef(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
			.list();
		return AdminHistoryService.slice(rows, page);
	}

	private long count(String table) {
		// 표 이름은 이 클래스의 고정 값만 쓴다
		return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
	}

	private static void checkPage(int page) {
		if (page < 0 || page > 100_000) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
	}

}
