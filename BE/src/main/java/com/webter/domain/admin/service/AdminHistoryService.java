package com.webter.domain.admin.service;

import com.webter.domain.report.dto.ModerationView.Action;
import com.webter.domain.report.dto.ModerationView.ActionTarget;
import com.webter.domain.report.dto.ModerationView.Page;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 운영진 조치 이력 조회(정책 Q347~349). 읽기 전용이다. 수정·삭제 API는 없다. */
@Service
@RequiredArgsConstructor
public class AdminHistoryService {

	static final int PAGE_SIZE = 20;

	private static final String SELECT = """
			SELECT m.moderation_action_id, m.target_type, m.target_key, m.action_type, m.reason, m.actor_id,
			       m.is_automatic, m.created_at, m.before_state, m.after_state, u.nickname
			FROM moderation_actions m LEFT JOIN users u ON u.user_id = m.actor_id""";

	private static final RowMapper<Action> MAPPER = (rs, i) -> new Action(String.valueOf(rs.getLong(1)),
			new ActionTarget(rs.getString(2), rs.getString(3)), rs.getString(4), rs.getString(5),
			rs.getObject(6, UUID.class), rs.getBoolean(7), rs.getTimestamp(8).toInstant(), rs.getString(9),
			rs.getString(10), rs.getString(11));

	private final AdminGuard guard;

	private final JdbcClient jdbc;

	/** 최신순 이력. 대상 종류·조치 종류·처리 운영진으로 좁힐 수 있다. */
	@Transactional(readOnly = true)
	public Page<Action> page(UUID adminId, String targetType, String actionType, UUID actorId, int page) {
		guard.require(adminId);
		if (page < 0 || page > 100_000) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		var rows = jdbc.sql(SELECT + "\n" + """
				 WHERE (CAST(:tt AS varchar) IS NULL OR m.target_type = :tt)
				   AND (CAST(:at AS varchar) IS NULL OR m.action_type = :at)
				   AND (CAST(:actor AS uuid) IS NULL OR m.actor_id = :actor)
				 ORDER BY m.created_at DESC, m.moderation_action_id DESC LIMIT :limit OFFSET :offset""")
			.param("tt", blank(targetType))
			.param("at", blank(actionType))
			.param("actor", actorId)
			.param("limit", PAGE_SIZE + 1)
			.param("offset", (long) page * PAGE_SIZE)
			.query(MAPPER)
			.list();
		return slice(rows, page);
	}

	/** 한 대상에 대한 조치 이력(신고 상세에 붙인다). */
	public List<Action> targetHistory(String targetType, String targetKey) {
		return jdbc.sql(SELECT + "\n" + """
				 WHERE m.target_type = :t AND m.target_key = :k
				 ORDER BY m.created_at DESC, m.moderation_action_id DESC LIMIT 30""")
			.param("t", targetType)
			.param("k", targetKey)
			.query(MAPPER)
			.list();
	}

	static <T> Page<T> slice(List<T> rows, int page) {
		boolean more = rows.size() > PAGE_SIZE;
		return new Page<>(more ? rows.subList(0, PAGE_SIZE) : rows, page, more);
	}

	private static String blank(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

}
