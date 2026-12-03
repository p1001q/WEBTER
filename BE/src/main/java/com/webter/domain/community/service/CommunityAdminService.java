package com.webter.domain.community.service;

import com.webter.domain.admin.service.AdminAudit;
import com.webter.domain.community.dto.CommunityInput.SuggestionStatus;
import com.webter.domain.community.exception.CommunityErrorCode;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.global.exception.BusinessException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 소통터 운영 처리의 서버 로직(정책 Q319~323). 화면은 이후 단계다. 의견 숨김·글별/전체 의견 강제 비활성화·공개 건의 상태 변경과
 * 공식 답변을 다루며, 모든 요청은 서버의 현재 운영진 권한으로 검사하고 조치 이력을 남긴다. 득표 수 수정과 대리 출시 발송은 없다.
 */
@Service
@RequiredArgsConstructor
public class CommunityAdminService {

	private final JdbcClient jdbc;

	private final CommunityMembers members;

	private final NotificationDispatcher dispatcher;

	private final AdminAudit auditLog;

	/** 글별 의견 강제 비활성화. 작성자 설정과 무관하게 새 의견·수정을 막는다(기존 의견은 열람·본인 삭제 가능). */
	@Transactional
	public void setPostOpinionsDisabled(UUID adminId, long postId, boolean disabled) {
		members.requireAdmin(adminId);
		Boolean was = jdbc.sql("SELECT opinion_force_disabled FROM community_posts WHERE post_id = :p FOR UPDATE")
			.param("p", postId)
			.query(Boolean.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.POST_NOT_FOUND));
		jdbc.sql("UPDATE community_posts SET opinion_force_disabled = :d WHERE post_id = :p")
			.param("d", disabled)
			.param("p", postId)
			.update();
		audit(adminId, "COMMUNITY_POST", String.valueOf(postId), disabled ? "OPINIONS_DISABLE" : "OPINIONS_ENABLE",
				disabled ? "의견 받기를 운영 사유로 중지했어요." : "의견 받기 운영 중지를 풀었어요.",
				AdminAudit.state("opinionForceDisabled", was), AdminAudit.state("opinionForceDisabled", disabled));
	}

	/** 소통터 전체 의견 차단. */
	@Transactional
	public void setGlobalOpinionsDisabled(UUID adminId, boolean disabled) {
		members.requireAdmin(adminId);
		Boolean was = jdbc.sql("SELECT opinions_disabled FROM community_settings WHERE settings_id = 1 FOR UPDATE")
			.query(Boolean.class)
			.single();
		jdbc.sql("UPDATE community_settings SET opinions_disabled = :d, updated_at = now() WHERE settings_id = 1")
			.param("d", disabled)
			.update();
		audit(adminId, "COMMUNITY_POST", "ALL", disabled ? "GLOBAL_OPINIONS_DISABLE" : "GLOBAL_OPINIONS_ENABLE",
				disabled ? "소통터 전체 의견을 중지했어요." : "소통터 전체 의견 중지를 풀었어요.",
				AdminAudit.state("opinionsDisabled", was), AdminAudit.state("opinionsDisabled", disabled));
	}

	/** 의견을 숨기거나 되돌린다. 숨긴 의견은 목록과 개수에서 빠진다. */
	@Transactional
	public void setOpinionHidden(UUID adminId, long opinionId, boolean hidden, String reason) {
		members.requireAdmin(adminId);
		var row = jdbc.sql("SELECT visibility_status, author_id FROM community_opinions WHERE opinion_id = :o FOR UPDATE")
			.param("o", opinionId)
			.query((rs, i) -> new Object[] { rs.getString(1), rs.getObject(2, UUID.class) })
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.OPINION_NOT_FOUND));
		jdbc.sql("""
				UPDATE community_opinions SET visibility_status = :v, hidden_reason = :r WHERE opinion_id = :o""")
			.param("v", hidden ? "HIDDEN" : "PUBLIC")
			.param("r", hidden ? reason.strip() : null)
			.param("o", opinionId)
			.update();
		audit(adminId, "COMMUNITY_OPINION", String.valueOf(opinionId), hidden ? "HIDE" : "RESTORE", reason.strip(),
				AdminAudit.state("visibility", row[0]), AdminAudit.state("visibility", hidden ? "HIDDEN" : "PUBLIC"));
		if (hidden && !"HIDDEN".equals(row[0])) {
			notifyAuthor((UUID) row[1], "내 의견이 운영 검토로 비공개되었어요.", reason.strip(), "op-hide:" + opinionId + ":" + System.nanoTime());
		}
	}

	/** 의견 삭제(운영진). 의견만 지우며 글은 그대로다. 되돌릴 수 없어 사유를 필수로 받고 전후 상태를 남긴다. */
	@Transactional
	public void deleteOpinion(UUID adminId, long opinionId, String reason) {
		members.requireAdmin(adminId);
		var row = jdbc.sql("SELECT visibility_status, author_id FROM community_opinions WHERE opinion_id = :o FOR UPDATE")
			.param("o", opinionId)
			.query((rs, i) -> new Object[] { rs.getString(1), rs.getObject(2, UUID.class) })
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.OPINION_NOT_FOUND));
		// 신고가 걸린 의견이면 신고의 대상 참조는 DB가 비운다(신고와 조치 이력은 남는다)
		jdbc.sql("DELETE FROM community_opinions WHERE opinion_id = :o").param("o", opinionId).update();
		audit(adminId, "COMMUNITY_OPINION", String.valueOf(opinionId), "DELETE", reason.strip(),
				AdminAudit.state("visibility", row[0]), AdminAudit.state("deleted", true));
		notifyAuthor((UUID) row[1], "내 의견이 운영 검토로 삭제되었어요.", reason.strip(), "op-del:" + opinionId);
	}

	// 신고 및 제재 안내는 수신 설정으로 끌 수 없는 필수 운영 안내다(정책 Q355). 처리한 운영진은 알리지 않는다.
	private void notifyAuthor(UUID author, String subject, String reason, String key) {
		if (author != null) {
			dispatcher.dispatch(Event.of(NotificationType.OPERATION_NOTICE, key).target("OPERATION", null, subject).reason(reason),
					author);
		}
	}

	/** 공개 건의 처리 상태 변경. 바뀌면 작성자에게 건의 상태 알림(선택형)을 보낸다. */
	@Transactional
	public void setSuggestionStatus(UUID adminId, long postId, SuggestionStatus status) {
		members.requireAdmin(adminId);
		var row = jdbc.sql("""
				SELECT suggestion_status, author_id, title, status_version FROM community_posts
				WHERE post_id = :p AND board = 'SUGGESTION' FOR UPDATE""")
			.param("p", postId)
			.query((rs, i) -> new Object[] { rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4) })
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.POST_NOT_FOUND));
		if (status.name().equals(row[0])) {
			return;
		}
		String previous = (String) row[0];
		int version = (int) row[3] + 1;
		jdbc.sql("UPDATE community_posts SET suggestion_status = :s, status_version = :v WHERE post_id = :p")
			.param("s", status.name())
			.param("v", version)
			.param("p", postId)
			.update();
		audit(adminId, "COMMUNITY_POST", String.valueOf(postId), "SUGGESTION_" + status.name(),
				"건의 처리 상태를 " + status.name() + "(으)로 바꿨어요.", AdminAudit.state("suggestionStatus", previous),
				AdminAudit.state("suggestionStatus", status.name()));
		dispatcher.dispatch(Event.of(NotificationType.SUGGESTION_STATUS, "suggestion:" + postId + ":v" + version)
			.actor(adminId)
			.target("SUGGESTION", postId, (String) row[2]), (UUID) row[1]);
	}

	/** 공식 답변. 의견 받기가 꺼져 있어도 달 수 있고, 다시 쓰면 고쳐진다. */
	@Transactional
	public void answerSuggestion(UUID adminId, long postId, String content) {
		members.requireAdmin(adminId);
		Boolean answered = jdbc.sql("SELECT official_answer IS NOT NULL FROM community_posts WHERE post_id = :p AND board = 'SUGGESTION' FOR UPDATE")
			.param("p", postId)
			.query(Boolean.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.POST_NOT_FOUND));
		jdbc.sql("""
				UPDATE community_posts SET official_answer = :a, answered_at = now(), answered_by = :u
				WHERE post_id = :p AND board = 'SUGGESTION'""")
			.param("a", content.strip())
			.param("u", adminId)
			.param("p", postId)
			.update();
		audit(adminId, "COMMUNITY_POST", String.valueOf(postId), "SUGGESTION_ANSWER", "공식 답변을 남겼어요.",
				AdminAudit.state("answered", answered), AdminAudit.state("answered", true));
	}

	private void audit(UUID adminId, String targetType, String key, String action, String reason,
			java.util.Map<String, ?> before, java.util.Map<String, ?> after) {
		auditLog.record(adminId, targetType, key, action, reason, before, after);
	}

}
