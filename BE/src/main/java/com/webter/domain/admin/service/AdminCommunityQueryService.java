package com.webter.domain.admin.service;

import com.webter.domain.admin.dto.AdminView.CommunitySettings;
import com.webter.domain.admin.dto.AdminView.LaunchResult;
import com.webter.domain.admin.dto.AdminView.OpinionRow;
import com.webter.domain.admin.dto.AdminView.PostInsights;
import com.webter.domain.admin.dto.AdminView.PostRow;
import com.webter.domain.admin.dto.AdminView.VoteTally;
import com.webter.domain.community.exception.CommunityErrorCode;
import com.webter.domain.report.dto.ModerationView.Page;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 소통터 관리 조회(정책 Q318~322). 게시판별 글·의견 목록, 개발자 게시판의 투표 집계와 출시 알림 발송 결과를 읽기만 한다.
 * 득표 수를 고치거나 출시 알림을 대신 보내는 기능은 없다. 개인별 투표 선택과 알림 신청자 목록은 응답에 담지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AdminCommunityQueryService {

	private static final Set<String> BOARDS = Set.of("USER", "DEVELOPER", "SUGGESTION");

	private final AdminGuard guard;

	private final JdbcClient jdbc;

	private static final String POST_SELECT = """
			SELECT p.post_id, p.board, p.title, p.author_id, u.nickname, p.visibility_status, p.opinion_enabled,
			       p.opinion_force_disabled, p.suggestion_status, p.official_answer IS NOT NULL,
			       (SELECT count(*) FROM community_opinions o WHERE o.post_id = p.post_id),
			       (SELECT count(*) FROM reports r WHERE r.target_type = 'COMMUNITY_POST' AND r.target_key = p.post_id::text
			                                         AND r.status = 'OPEN'),
			       p.created_at
			FROM community_posts p LEFT JOIN users u ON u.user_id = p.author_id""";

	private static final org.springframework.jdbc.core.RowMapper<PostRow> POST_ROW = (rs, i) -> new PostRow(rs.getLong(1),
			rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6),
			rs.getBoolean(7), rs.getBoolean(8), rs.getString(9), rs.getBoolean(10), rs.getLong(11), rs.getLong(12),
			rs.getTimestamp(13).toInstant());

	/** 게시글 한 건(운영 관리 화면의 머리 정보). */
	@Transactional(readOnly = true)
	public PostRow post(UUID adminId, long postId) {
		guard.require(adminId);
		return jdbc.sql(POST_SELECT + " WHERE p.post_id = :p")
			.param("p", postId)
			.query(POST_ROW)
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.POST_NOT_FOUND));
	}

	@Transactional(readOnly = true)
	public Page<PostRow> posts(UUID adminId, String board, String q, String visibility, int page) {
		guard.require(adminId);
		checkPage(page);
		if (board != null && !board.isBlank() && !BOARDS.contains(board)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (visibility != null && !visibility.isBlank() && !Set.of("PUBLIC", "TEMP_HIDDEN", "HIDDEN").contains(visibility)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		var rows = jdbc.sql(POST_SELECT + "\n" + """
				WHERE (CAST(:board AS varchar) IS NULL OR p.board = :board)
				  AND (CAST(:visibility AS varchar) IS NULL OR p.visibility_status = :visibility)
				  AND (CAST(:q AS varchar) IS NULL OR lower(p.title) LIKE :q ESCAPE '\\' OR lower(u.nickname) LIKE :q ESCAPE '\\')
				ORDER BY p.created_at DESC, p.post_id DESC LIMIT :limit OFFSET :offset""")
			.param("board", blank(board))
			.param("visibility", blank(visibility))
			.param("q", AdminDirectoryService.like(q == null ? null : q.toLowerCase(java.util.Locale.ROOT)))
			.param("limit", AdminHistoryService.PAGE_SIZE + 1)
			.param("offset", (long) page * AdminHistoryService.PAGE_SIZE)
			.query(POST_ROW)
			.list();
		return AdminHistoryService.slice(rows, page);
	}

	/** 한 글의 의견(숨김 의견 포함). 운영진이 확인·숨김·삭제할 수 있도록 작성자 닉네임과 상태를 보인다. */
	@Transactional(readOnly = true)
	public Page<OpinionRow> opinions(UUID adminId, long postId, int page) {
		guard.require(adminId);
		checkPage(page);
		requirePost(postId);
		var rows = jdbc.sql("""
				SELECT o.opinion_id, o.author_id, u.nickname, o.content, o.visibility_status, o.hidden_reason, o.created_at
				FROM community_opinions o LEFT JOIN users u ON u.user_id = o.author_id
				WHERE o.post_id = :p ORDER BY o.created_at DESC, o.opinion_id DESC LIMIT :limit OFFSET :offset""")
			.param("p", postId)
			.param("limit", AdminHistoryService.PAGE_SIZE + 1)
			.param("offset", (long) page * AdminHistoryService.PAGE_SIZE)
			.query((rs, i) -> new OpinionRow(rs.getLong(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
					rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant()))
			.list();
		return AdminHistoryService.slice(rows, page);
	}

	/** 투표 집계(조회만)와 출시 알림 신청 수·발송 결과. */
	@Transactional(readOnly = true)
	public PostInsights insights(UUID adminId, long postId) {
		guard.require(adminId);
		String board = requirePost(postId);
		VoteTally votes = jdbc.sql("""
				SELECT count(*) FILTER (WHERE choice = 'YES'), count(*) FILTER (WHERE choice = 'CONDITIONAL'),
				       count(*) FILTER (WHERE choice = 'NO'), count(*) FROM community_votes WHERE post_id = :p""")
			.param("p", postId)
			.query((rs, i) -> new VoteTally(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)))
			.single();
		boolean closed = jdbc.sql("SELECT poll_closed_at IS NOT NULL FROM community_posts WHERE post_id = :p")
			.param("p", postId)
			.query(Boolean.class)
			.single();
		long subscribers = jdbc.sql("SELECT count(*) FROM community_launch_subscriptions WHERE post_id = :p")
			.param("p", postId)
			.query(Long.class)
			.single();
		LaunchResult launch = jdbc.sql(LAUNCH_SELECT + " WHERE l.post_id = :p")
			.param("p", postId)
			.query((rs, i) -> launch(rs))
			.optional()
			.orElse(null);
		return new PostInsights(postId, board, votes, closed, subscribers, launch);
	}

	private static final String LAUNCH_SELECT = """
			SELECT l.post_id, p.title, l.service_id, l.message, l.recipient_count, l.created_at, u.nickname,
			       (SELECT count(*) FROM community_launch_subscriptions s WHERE s.post_id = l.post_id)
			FROM community_launches l JOIN community_posts p ON p.post_id = l.post_id
			LEFT JOIN users u ON u.user_id = l.sent_by""";

	/** 출시 알림 발송 결과 목록(최신순). 발송 여부와 수신 인원만 보이고 운영진이 대신 보내는 기능은 없다. */
	@Transactional(readOnly = true)
	public Page<LaunchResult> launches(UUID adminId, int page) {
		guard.require(adminId);
		checkPage(page);
		var rows = jdbc.sql(LAUNCH_SELECT + " ORDER BY l.created_at DESC, l.post_id DESC LIMIT :limit OFFSET :offset")
			.param("limit", AdminHistoryService.PAGE_SIZE + 1)
			.param("offset", (long) page * AdminHistoryService.PAGE_SIZE)
			.query((rs, i) -> launch(rs))
			.list();
		return AdminHistoryService.slice(rows, page);
	}

	@Transactional(readOnly = true)
	public CommunitySettings settings(UUID adminId) {
		guard.require(adminId);
		return new CommunitySettings(
				jdbc.sql("SELECT opinions_disabled FROM community_settings WHERE settings_id = 1").query(Boolean.class).single());
	}

	private static LaunchResult launch(java.sql.ResultSet rs) throws java.sql.SQLException {
		return new LaunchResult(rs.getLong(1), rs.getString(2), (Long) rs.getObject(3), rs.getString(4), rs.getInt(5),
				rs.getLong(8), rs.getTimestamp(6).toInstant(), rs.getString(7));
	}

	private String requirePost(long postId) {
		return jdbc.sql("SELECT board FROM community_posts WHERE post_id = :p")
			.param("p", postId)
			.query(String.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.POST_NOT_FOUND));
	}

	private static String blank(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	private static void checkPage(int page) {
		if (page < 0 || page > 100_000) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
	}

}
