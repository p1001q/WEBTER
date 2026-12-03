package com.webter.domain.admin.service;

import com.webter.domain.admin.dto.AdminView.AssetRef;
import com.webter.domain.admin.dto.AdminView.CollectionDetail;
import com.webter.domain.admin.dto.AdminView.CollectionRow;
import com.webter.domain.admin.dto.AdminView.MemberDetail;
import com.webter.domain.admin.dto.AdminView.MemberRow;
import com.webter.domain.admin.dto.AdminView.Owner;
import com.webter.domain.admin.dto.AdminView.SanctionRecord;
import com.webter.domain.admin.dto.AdminView.ServiceRow;
import com.webter.domain.admin.dto.AdminView.TeamDetail;
import com.webter.domain.admin.dto.AdminView.TeamMember;
import com.webter.domain.admin.dto.AdminView.TeamRef;
import com.webter.domain.admin.dto.AdminView.TeamRow;
import com.webter.domain.report.dto.ModerationView.Page;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원·서비스·팀·컬렉션 관리 목록(정책 Q290~307). 검색·필터·정렬은 모두 읽기 전용이다. 조치(숨김·복구·삭제·제재)는 기존
 * 통합 신고 조치 API를 그대로 쓰므로 여기에는 쓰기가 없다. 운영진이 서비스 일반 정보를 수정하는 API도 없다.
 *
 * <p>
 * 개인이 저장한 폴더, 비공개 행동 이력(좋아요·저장·평가·열람·클릭), 로그인 세션은 어떤 응답에도 넣지 않는다.
 * 이메일은 가려서(마스킹) 보여 주고 검색은 정확히 일치할 때만 한다. 탈퇴한 회원은 행이 지워지므로 조회 대상이 아니다.
 */
@Service
@RequiredArgsConstructor
public class AdminDirectoryService {

	private static final Set<String> ACCOUNT_STATUSES = Set.of("ACTIVE", "REGISTRATION_RESTRICTED", "SUSPENDED");

	private static final Set<String> VISIBILITIES = Set.of("PUBLIC", "TEMP_HIDDEN", "HIDDEN");

	private final AdminGuard guard;

	private final JdbcClient jdbc;

	// ---- 회원 ----

	@Transactional(readOnly = true)
	public Page<MemberRow> members(UUID adminId, String q, String status, LocalDate from, LocalDate to, int page) {
		guard.require(adminId);
		checkPage(page);
		check(status, ACCOUNT_STATUSES);
		var rows = jdbc.sql("""
				SELECT u.user_id, u.username, u.nickname, u.role, u.account_status, u.restriction_reason, u.created_at,
				       (SELECT count(*) FROM services s WHERE s.owner_id = u.user_id AND s.team_id IS NULL),
				       (SELECT count(*) FROM reports r WHERE r.target_type = 'PROFILE' AND r.target_key = u.user_id::text
				                                         AND r.status = 'OPEN')
				FROM users u
				WHERE (CAST(:q AS varchar) IS NULL OR lower(u.nickname) LIKE :q ESCAPE '\\' OR lower(u.username) LIKE :q ESCAPE '\\'
				       OR lower(u.email) = :email)
				  AND (CAST(:status AS varchar) IS NULL OR u.account_status = :status)
				  AND (CAST(:from AS date) IS NULL OR (u.created_at AT TIME ZONE 'Asia/Seoul')::date >= :from)
				  AND (CAST(:to AS date) IS NULL OR (u.created_at AT TIME ZONE 'Asia/Seoul')::date <= :to)
				ORDER BY u.created_at DESC, u.user_id LIMIT :limit OFFSET :offset""")
			.param("q", like(lower(q)))
			.param("email", lower(q) == null ? "" : lower(q))
			.param("status", blank(status))
			.param("from", from)
			.param("to", to)
			.param("limit", AdminHistoryService.PAGE_SIZE + 1)
			.param("offset", offset(page))
			.query((rs, i) -> new MemberRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
					rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant(), rs.getLong(8),
					rs.getLong(9)))
			.list();
		return AdminHistoryService.slice(rows, page);
	}

	@Transactional(readOnly = true)
	public MemberDetail member(UUID adminId, UUID id) {
		guard.require(adminId);
		var base = jdbc.sql("""
				SELECT username, nickname, bio, role, account_status, restriction_reason, visibility_status, email, created_at
				FROM users WHERE user_id = :u""")
			.param("u", id)
			.query((rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
					rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getTimestamp(9).toInstant() })
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		List<TeamRef> teams = jdbc.sql("""
				SELECT t.team_id, t.public_id, t.name, m.role FROM team_members m JOIN teams t ON t.team_id = m.team_id
				WHERE m.user_id = :u ORDER BY m.joined_at LIMIT 50""")
			.param("u", id)
			.query((rs, i) -> new TeamRef(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)))
			.list();
		List<AssetRef> services = jdbc.sql("""
				SELECT service_id::text, name, visibility_status, availability_status FROM services
				WHERE owner_id = :u AND team_id IS NULL ORDER BY created_at DESC, service_id DESC LIMIT 50""")
			.param("u", id)
			.query((rs, i) -> new AssetRef(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
			.list();
		List<AssetRef> collections = jdbc.sql("""
				SELECT collection_id::text, title, CASE moderation_status WHEN 'NORMAL' THEN 'PUBLIC' ELSE moderation_status END,
				       visibility
				FROM collections WHERE owner_user_id = :u ORDER BY created_at DESC, collection_id DESC LIMIT 50""")
			.param("u", id)
			.query((rs, i) -> new AssetRef(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
			.list();
		long posts = jdbc.sql("SELECT count(*) FROM community_posts WHERE author_id = :u")
			.param("u", id)
			.query(Long.class)
			.single();
		long open = jdbc.sql("""
				SELECT count(*) FROM reports WHERE target_type = 'PROFILE' AND target_key = :k AND status = 'OPEN'""")
			.param("k", id.toString())
			.query(Long.class)
			.single();
		long total = jdbc.sql("SELECT count(*) FROM reports WHERE target_type = 'PROFILE' AND target_key = :k")
			.param("k", id.toString())
			.query(Long.class)
			.single();
		List<SanctionRecord> sanctions = jdbc.sql("""
				SELECT action_type, reason, created_at FROM moderation_actions
				WHERE target_type = 'PROFILE' AND target_key = :k ORDER BY created_at DESC, moderation_action_id DESC LIMIT 30""")
			.param("k", id.toString())
			.query((rs, i) -> new SanctionRecord(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()))
			.list();
		return new MemberDetail(id, (String) base[0], (String) base[1], (String) base[2], (String) base[3],
				(String) base[4], (String) base[5], (String) base[6], maskEmail((String) base[7]),
				(java.time.Instant) base[8], teams, services, collections, posts, open, total, sanctions);
	}

	// ---- 서비스 ----

	@Transactional(readOnly = true)
	public Page<ServiceRow> services(UUID adminId, String q, String visibility, String availability, Long categoryId,
			LocalDate from, LocalDate to, int page) {
		guard.require(adminId);
		checkPage(page);
		check(visibility, VISIBILITIES);
		check(availability, Set.of("AVAILABLE", "UNAVAILABLE"));
		var rows = jdbc.sql("""
				SELECT s.service_id, s.name, s.team_id, t.name, s.owner_id, u.nickname, s.visibility_status, s.hidden_reason,
				       s.availability_status, s.unavailable_reason, s.created_at,
				       (SELECT coalesce(string_agg(c.name, ',' ORDER BY sc.sort_order), '') FROM service_categories sc
				          JOIN categories c ON c.category_id = sc.category_id WHERE sc.service_id = s.service_id),
				       (SELECT count(*) FROM reports r WHERE r.target_type = 'SERVICE' AND r.target_key = s.service_id::text
				                                         AND r.status = 'OPEN'),
				       (SELECT count(*) FROM reports r WHERE r.target_type = 'SERVICE' AND r.target_key = s.service_id::text)
				FROM services s LEFT JOIN teams t ON t.team_id = s.team_id LEFT JOIN users u ON u.user_id = s.owner_id
				WHERE (CAST(:q AS varchar) IS NULL OR lower(s.name) LIKE :q ESCAPE '\\' OR lower(u.nickname) LIKE :q ESCAPE '\\'
				       OR lower(u.username) LIKE :q ESCAPE '\\' OR lower(t.name) LIKE :q ESCAPE '\\' OR t.public_id LIKE :q ESCAPE '\\')
				  AND (CAST(:visibility AS varchar) IS NULL OR s.visibility_status = :visibility)
				  AND (CAST(:availability AS varchar) IS NULL OR s.availability_status = :availability)
				  AND (CAST(:category AS bigint) IS NULL OR EXISTS (SELECT 1 FROM service_categories sc
				         WHERE sc.service_id = s.service_id AND sc.category_id = :category))
				  AND (CAST(:from AS date) IS NULL OR (s.created_at AT TIME ZONE 'Asia/Seoul')::date >= :from)
				  AND (CAST(:to AS date) IS NULL OR (s.created_at AT TIME ZONE 'Asia/Seoul')::date <= :to)
				ORDER BY s.created_at DESC, s.service_id DESC LIMIT :limit OFFSET :offset""")
			.param("q", like(lower(q)))
			.param("visibility", blank(visibility))
			.param("availability", blank(availability))
			.param("category", categoryId)
			.param("from", from)
			.param("to", to)
			.param("limit", AdminHistoryService.PAGE_SIZE + 1)
			.param("offset", offset(page))
			.query((rs, i) -> {
				Long teamId = (Long) rs.getObject(3);
				Owner owner = teamId != null ? new Owner("TEAM", teamId.toString(), rs.getString(4))
						: new Owner("USER", String.valueOf(rs.getObject(5)), rs.getString(6));
				String names = rs.getString(12);
				return new ServiceRow(rs.getLong(1), rs.getString(2), owner,
						names == null || names.isEmpty() ? List.of() : List.of(names.split(",")), rs.getString(7),
						rs.getString(8), rs.getString(9), rs.getString(10), rs.getTimestamp(11).toInstant(),
						rs.getLong(13), rs.getLong(14));
			})
			.list();
		return AdminHistoryService.slice(rows, page);
	}

	// ---- 팀 ----

	private static final String TEAM_SELECT = """
			SELECT t.team_id, t.public_id, t.name, t.visibility_status, t.hidden_reason,
			       (SELECT count(*) FROM team_members m WHERE m.team_id = t.team_id),
			       (SELECT count(*) FROM services s WHERE s.team_id = t.team_id),
			       (SELECT count(*) FROM collections c WHERE c.owner_team_id = t.team_id),
			       t.created_at,
			       (SELECT count(*) FROM reports r WHERE r.target_type = 'TEAM' AND r.target_key = t.team_id::text
			                                         AND r.status = 'OPEN')
			FROM teams t""";

	@Transactional(readOnly = true)
	public Page<TeamRow> teams(UUID adminId, String q, String visibility, LocalDate from, LocalDate to, int page) {
		guard.require(adminId);
		checkPage(page);
		check(visibility, VISIBILITIES);
		var rows = jdbc.sql(TEAM_SELECT + "\n" + """
				 WHERE (CAST(:q AS varchar) IS NULL OR lower(t.name) LIKE :q ESCAPE '\\' OR t.public_id LIKE :q ESCAPE '\\'
				        OR EXISTS (SELECT 1 FROM team_members m JOIN users u ON u.user_id = m.user_id
				                   WHERE m.team_id = t.team_id AND m.role = 'OWNER'
				                     AND (lower(u.nickname) LIKE :q ESCAPE '\\' OR lower(u.username) LIKE :q ESCAPE '\\')))
				   AND (CAST(:visibility AS varchar) IS NULL OR t.visibility_status = :visibility)
				   AND (CAST(:from AS date) IS NULL OR (t.created_at AT TIME ZONE 'Asia/Seoul')::date >= :from)
				   AND (CAST(:to AS date) IS NULL OR (t.created_at AT TIME ZONE 'Asia/Seoul')::date <= :to)
				 ORDER BY t.created_at DESC, t.team_id DESC LIMIT :limit OFFSET :offset""")
			.param("q", like(lower(q)))
			.param("visibility", blank(visibility))
			.param("from", from)
			.param("to", to)
			.param("limit", AdminHistoryService.PAGE_SIZE + 1)
			.param("offset", offset(page))
			.query((rs, i) -> teamRow(rs))
			.list();
		return AdminHistoryService.slice(rows, page);
	}

	/** 팀 구성원·소유 서비스·컬렉션. 팀 프로필 제재 상태와 소유 자산의 상태는 따로 보인다(제재는 서로 전파되지 않는다). */
	@Transactional(readOnly = true)
	public TeamDetail team(UUID adminId, long id) {
		guard.require(adminId);
		TeamRow team = jdbc.sql(TEAM_SELECT + " WHERE t.team_id = :t")
			.param("t", id)
			.query((rs, i) -> teamRow(rs))
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		List<TeamMember> members = jdbc.sql("""
				SELECT u.user_id, u.username, u.nickname, m.role FROM team_members m JOIN users u ON u.user_id = m.user_id
				WHERE m.team_id = :t ORDER BY CASE m.role WHEN 'OWNER' THEN 0 WHEN 'ADMIN' THEN 1 ELSE 2 END, m.joined_at LIMIT 100""")
			.param("t", id)
			.query((rs, i) -> new TeamMember(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)))
			.list();
		List<AssetRef> services = jdbc.sql("""
				SELECT service_id::text, name, visibility_status, availability_status FROM services
				WHERE team_id = :t ORDER BY created_at DESC, service_id DESC LIMIT 50""")
			.param("t", id)
			.query((rs, i) -> new AssetRef(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
			.list();
		List<AssetRef> collections = jdbc.sql("""
				SELECT collection_id::text, title, CASE moderation_status WHEN 'NORMAL' THEN 'PUBLIC' ELSE moderation_status END,
				       visibility
				FROM collections WHERE owner_team_id = :t ORDER BY created_at DESC, collection_id DESC LIMIT 50""")
			.param("t", id)
			.query((rs, i) -> new AssetRef(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
			.list();
		return new TeamDetail(team, members, services, collections);
	}

	private static TeamRow teamRow(java.sql.ResultSet rs) throws java.sql.SQLException {
		return new TeamRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
				rs.getLong(6), rs.getLong(7), rs.getLong(8), rs.getTimestamp(9).toInstant(), rs.getLong(10));
	}

	// ---- 컬렉션 ----

	private static final String COLLECTION_SELECT = """
			SELECT c.collection_id, c.title, c.owner_user_id, u.nickname, c.owner_team_id, t.name, c.visibility,
			       c.moderation_status, c.hidden_reason,
			       (SELECT count(*) FROM collection_items i WHERE i.collection_id = c.collection_id), c.created_at,
			       (SELECT count(*) FROM reports r WHERE r.target_type = 'COLLECTION' AND r.target_key = c.collection_id::text
			                                         AND r.status = 'OPEN')
			FROM collections c LEFT JOIN users u ON u.user_id = c.owner_user_id LEFT JOIN teams t ON t.team_id = c.owner_team_id""";

	@Transactional(readOnly = true)
	public Page<CollectionRow> collections(UUID adminId, String q, String visibility, String moderation, LocalDate from,
			LocalDate to, int page) {
		guard.require(adminId);
		checkPage(page);
		check(visibility, Set.of("PUBLIC", "PRIVATE"));
		check(moderation, Set.of("NORMAL", "TEMP_HIDDEN", "HIDDEN"));
		var rows = jdbc.sql(COLLECTION_SELECT + "\n" + """
				 WHERE (CAST(:q AS varchar) IS NULL OR lower(c.title) LIKE :q ESCAPE '\\' OR lower(u.nickname) LIKE :q ESCAPE '\\'
				        OR lower(u.username) LIKE :q ESCAPE '\\' OR lower(t.name) LIKE :q ESCAPE '\\' OR t.public_id LIKE :q ESCAPE '\\')
				   AND (CAST(:visibility AS varchar) IS NULL OR c.visibility = :visibility)
				   AND (CAST(:moderation AS varchar) IS NULL OR c.moderation_status = :moderation)
				   AND (CAST(:from AS date) IS NULL OR (c.created_at AT TIME ZONE 'Asia/Seoul')::date >= :from)
				   AND (CAST(:to AS date) IS NULL OR (c.created_at AT TIME ZONE 'Asia/Seoul')::date <= :to)
				 ORDER BY c.created_at DESC, c.collection_id DESC LIMIT :limit OFFSET :offset""")
			.param("q", like(lower(q)))
			.param("visibility", blank(visibility))
			.param("moderation", blank(moderation))
			.param("from", from)
			.param("to", to)
			.param("limit", AdminHistoryService.PAGE_SIZE + 1)
			.param("offset", offset(page))
			.query((rs, i) -> collectionRow(rs))
			.list();
		return AdminHistoryService.slice(rows, page);
	}

	@Transactional(readOnly = true)
	public CollectionDetail collection(UUID adminId, long id) {
		guard.require(adminId);
		CollectionRow row = jdbc.sql(COLLECTION_SELECT + " WHERE c.collection_id = :c")
			.param("c", id)
			.query((rs, i) -> collectionRow(rs))
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		List<AssetRef> services = jdbc.sql("""
				SELECT s.service_id::text, s.name, s.visibility_status, s.availability_status
				FROM collection_items i JOIN services s ON s.service_id = i.service_id
				WHERE i.collection_id = :c ORDER BY i.item_id LIMIT 100""")
			.param("c", id)
			.query((rs, i) -> new AssetRef(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
			.list();
		return new CollectionDetail(row, services);
	}

	private static CollectionRow collectionRow(java.sql.ResultSet rs) throws java.sql.SQLException {
		Long teamId = (Long) rs.getObject(5);
		Owner owner = teamId != null ? new Owner("TEAM", teamId.toString(), rs.getString(6))
				: new Owner("USER", String.valueOf(rs.getObject(3)), rs.getString(4));
		return new CollectionRow(rs.getLong(1), rs.getString(2), owner, rs.getString(7), rs.getString(8),
				rs.getString(9), rs.getLong(10), rs.getTimestamp(11).toInstant(), rs.getLong(12));
	}

	// ---- 공통 ----

	/** LIKE 패턴(부분 일치). 사용자가 넣은 %·_·\ 는 글자 그대로 찾도록 막는다. */
	static String like(String text) {
		if (text == null || text.isBlank()) {
			return null;
		}
		return "%" + text.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
	}

	private static String lower(String text) {
		return text == null || text.isBlank() ? null : text.strip().toLowerCase(java.util.Locale.ROOT);
	}

	private static String blank(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	private static void check(String value, Set<String> allowed) {
		if (value != null && !value.isBlank() && !allowed.contains(value.strip())) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
	}

	private static void checkPage(int page) {
		if (page < 0 || page > 100_000) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
	}

	private static long offset(int page) {
		return (long) page * AdminHistoryService.PAGE_SIZE;
	}

	/** 이메일은 앞 한 글자와 도메인만 보여 준다(운영 목적에 필요한 최소 정보). */
	static String maskEmail(String email) {
		if (email == null || email.isBlank()) {
			return null;
		}
		int at = email.indexOf('@');
		return at <= 0 ? "***" : email.charAt(0) + "***" + email.substring(at);
	}

}
