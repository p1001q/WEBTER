package com.webter.domain.inquiry.service;

import com.webter.domain.community.service.CommunityMembers;
import com.webter.domain.community.service.CommunityMembers.Member;
import com.webter.domain.inquiry.dto.InquiryDto.Detail;
import com.webter.domain.inquiry.dto.InquiryDto.Kind;
import com.webter.domain.inquiry.dto.InquiryDto.Requester;
import com.webter.domain.inquiry.dto.InquiryDto.Summary;
import com.webter.domain.inquiry.dto.InquiryDto.Write;
import com.webter.domain.inquiry.exception.InquiryErrorCode;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 비공개 운영 문의(정책 Q164~185 유지·Q324~327). 작성자와 운영진만 열람한다. 접수/처리 중/답변 완료 상태가 있고, 답변 전에는 수정·
 * 취소할 수 있으며 답변 뒤의 추가 문의는 새 문의로 낸다. 답변하면 필수 알림(비공개 문의 답변)을 보낸다. 외부 메일 문의는 없다.
 * 제재 중인 계정은 일반 문의 대신 제재 이의 제기 경로({@link SanctionAppealService})만 쓴다.
 */
@Service
@RequiredArgsConstructor
public class InquiryService {

	public static final int DAILY_LIMIT = 5;

	public static final int MAX_ATTACHMENTS = 3;

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	private final JdbcClient jdbc;

	private final CommunityMembers members;

	private final InquiryAttachmentStore attachments;

	private final NotificationDispatcher dispatcher;

	private final com.webter.domain.admin.service.AdminAudit audit;

	// ---- 작성자 ----

	@Transactional
	public Detail create(UUID me, Write in) {
		Member member = members.lockAny(me);
		if (member.suspended()) {
			throw new BusinessException(InquiryErrorCode.USE_APPEAL);
		}
		long today = jdbc.sql("""
				SELECT count(*) FROM inquiries WHERE author_id = :u AND NOT appeal AND created_at >= :start""")
			.param("u", me)
			.param("start", LocalDate.now(KST).atStartOfDay(KST).toOffsetDateTime())
			.query(Long.class)
			.single();
		if (today >= DAILY_LIMIT) {
			throw new BusinessException(InquiryErrorCode.DAILY_LIMIT);
		}
		long id = jdbc.sql("""
				INSERT INTO inquiries (author_id, kind, title, body) VALUES (:u, :k, :t, :b) RETURNING inquiry_id""")
			.param("u", me)
			.param("k", in.kind().name())
			.param("t", in.title().strip())
			.param("b", in.body().strip())
			.query(Long.class)
			.single();
		link(me, id, in.attachmentIds());
		return detail(me, id);
	}

	/** 답변 전에만 고칠 수 있다. 첨부 목록은 보낸 값으로 바뀌고 빠진 파일은 정리 대상이 된다. */
	@Transactional
	public Detail update(UUID me, long id, Write in) {
		Member member = members.lockAny(me);
		Object[] row = owned(me, id);
		if (member.suspended() && !(boolean) row[1]) {
			throw new BusinessException(InquiryErrorCode.USE_APPEAL);
		}
		if ("ANSWERED".equals(row[0])) {
			throw new BusinessException(InquiryErrorCode.ANSWERED_LOCKED);
		}
		boolean appeal = (boolean) row[1];
		jdbc.sql("""
				UPDATE inquiries SET kind = :k, title = :t, body = :b, updated_at = now() WHERE inquiry_id = :i""")
			.param("k", appeal ? Kind.SANCTION.name() : in.kind().name())
			.param("t", in.title().strip())
			.param("b", in.body().strip())
			.param("i", id)
			.update();
		jdbc.sql("UPDATE inquiry_attachments SET inquiry_id = NULL WHERE inquiry_id = :i").param("i", id).update();
		link(me, id, in.attachmentIds());
		return detail(me, id);
	}

	/** 답변 전 취소. 문의와 첨부 연결을 지우고 저장소 파일은 정리 작업이 지운다. */
	@Transactional
	public void cancel(UUID me, long id) {
		Member member = members.lockAny(me);
		Object[] row = owned(me, id);
		if (member.suspended() && !(boolean) row[1]) {
			throw new BusinessException(InquiryErrorCode.USE_APPEAL);
		}
		if ("ANSWERED".equals(row[0])) {
			throw new BusinessException(InquiryErrorCode.ANSWERED_LOCKED);
		}
		jdbc.sql("DELETE FROM inquiries WHERE inquiry_id = :i").param("i", id).update();
	}

	@Transactional(readOnly = true)
	public List<Summary> mine(UUID me) {
		members.find(me);
		return jdbc.sql("""
				SELECT inquiry_id, kind, appeal, title, status, created_at, answered_at FROM inquiries
				WHERE author_id = :u ORDER BY created_at DESC, inquiry_id DESC LIMIT 50""")
			.param("u", me)
			.query((rs, i) -> summary(rs, null))
			.list();
	}

	/** 작성자 본인 또는 운영진만 열람한다. 다른 회원에게는 문의가 있는지도 알리지 않는다. */
	@Transactional(readOnly = true)
	public Detail detail(UUID viewer, long id) {
		Member member = members.find(viewer);
		Detail detail = read(id, member.admin());
		if (!member.admin() && !viewer.toString().equals(authorOf(id))) {
			throw new BusinessException(InquiryErrorCode.NOT_FOUND);
		}
		return detail;
	}

	/** 첨부 다운로드의 권한 검사(작성자 또는 운영진). */
	@Transactional(readOnly = true)
	public InquiryAttachmentStore.Content attachment(UUID viewer, long id, long attachmentId) {
		Member member = members.find(viewer);
		String author = authorOf(id);
		if (author == null || (!member.admin() && !viewer.toString().equals(author))) {
			throw new BusinessException(InquiryErrorCode.NOT_FOUND);
		}
		return attachments.read(id, attachmentId);
	}

	// ---- 운영진 ----

	@Transactional(readOnly = true)
	public List<Summary> queue(UUID adminId, String status, int page) {
		members.requireAdmin(adminId);
		if (page < 0 || page > 100_000 || (status != null && !List.of("RECEIVED", "IN_PROGRESS", "ANSWERED").contains(status))) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return jdbc.sql("""
				SELECT i.inquiry_id, i.kind, i.appeal, i.title, i.status, i.created_at, i.answered_at,
				       u.user_id, u.username, u.nickname
				FROM inquiries i JOIN users u ON u.user_id = i.author_id
				WHERE (CAST(:status AS varchar) IS NULL OR i.status = CAST(:status AS varchar))
				ORDER BY (i.status = 'ANSWERED'), i.created_at, i.inquiry_id LIMIT 20 OFFSET :off""")
			.param("status", status)
			.param("off", page * 20)
			.query((rs, i) -> summary(rs, new Requester(rs.getString("user_id"), rs.getString("username"),
					rs.getString("nickname"))))
			.list();
	}

	@Transactional
	public void startProcessing(UUID adminId, long id) {
		members.requireAdmin(adminId);
		int n = jdbc.sql("UPDATE inquiries SET status = 'IN_PROGRESS', updated_at = now() WHERE inquiry_id = :i AND status = 'RECEIVED'")
			.param("i", id)
			.update();
		if (n == 0 && authorOf(id) == null) {
			throw new BusinessException(InquiryErrorCode.NOT_FOUND);
		}
		if (n > 0) {
			audit.record(adminId, "INQUIRY", String.valueOf(id), "INQUIRY_START", "문의 처리를 시작했어요.",
					com.webter.domain.admin.service.AdminAudit.state("status", "RECEIVED"),
					com.webter.domain.admin.service.AdminAudit.state("status", "IN_PROGRESS"));
		}
	}

	/** 내부 답변. 한 번만 답할 수 있고, 작성자에게 필수 알림을 보낸다(제재 중인 회원에게도 전달된다). */
	@Transactional
	public void answer(UUID adminId, long id, String content) {
		members.requireAdmin(adminId);
		var row = jdbc.sql("SELECT author_id, status, title FROM inquiries WHERE inquiry_id = :i FOR UPDATE")
			.param("i", id)
			.query((rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) })
			.optional()
			.orElseThrow(() -> new BusinessException(InquiryErrorCode.NOT_FOUND));
		if ("ANSWERED".equals(row[1])) {
			throw new BusinessException(InquiryErrorCode.ALREADY_ANSWERED);
		}
		jdbc.sql("""
				UPDATE inquiries SET status = 'ANSWERED', answer = :a, answered_by = :u, answered_at = now(), updated_at = now()
				WHERE inquiry_id = :i""")
			.param("a", content.strip())
			.param("u", adminId)
			.param("i", id)
			.update();
		audit.record(adminId, "INQUIRY", String.valueOf(id), "INQUIRY_ANSWER", "문의에 답변했어요.",
				com.webter.domain.admin.service.AdminAudit.state("status", row[1]),
				com.webter.domain.admin.service.AdminAudit.state("status", "ANSWERED"));
		dispatcher.dispatch(Event.of(NotificationType.INQUIRY_ANSWER, "inquiry:" + id + ":answer")
			.actor(adminId)
			.target("INQUIRY", id, (String) row[2]), (UUID) row[0]);
	}

	// ---- 공용 ----

	Detail read(long id, boolean forAdmin) {
		return jdbc.sql("""
				SELECT i.inquiry_id, i.kind, i.appeal, i.appeal_account_status, i.title, i.body, i.status, i.answer,
				       i.created_at, i.updated_at, i.answered_at, u.user_id, u.username, u.nickname
				FROM inquiries i JOIN users u ON u.user_id = i.author_id WHERE i.inquiry_id = :i""")
			.param("i", id)
			.query((rs, n) -> new Detail(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4),
					rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getTimestamp(9).toInstant(),
					rs.getTimestamp(10).toInstant(), instant(rs.getTimestamp(11)), attachments.list(id),
					forAdmin ? new Requester(rs.getString(12), rs.getString(13), rs.getString(14)) : null))
			.optional()
			.orElseThrow(() -> new BusinessException(InquiryErrorCode.NOT_FOUND));
	}

	String authorOf(long id) {
		return jdbc.sql("SELECT author_id::text FROM inquiries WHERE inquiry_id = :i")
			.param("i", id)
			.query(String.class)
			.optional()
			.orElse(null);
	}

	private Object[] owned(UUID me, long id) {
		return jdbc.sql("SELECT status, appeal FROM inquiries WHERE inquiry_id = :i AND author_id = :u FOR UPDATE")
			.param("i", id)
			.param("u", me)
			.query((rs, i) -> new Object[] { rs.getString(1), rs.getBoolean(2) })
			.optional()
			.orElseThrow(() -> new BusinessException(InquiryErrorCode.NOT_FOUND));
	}

	/** 내가 올렸고 아직 어느 문의에도 붙지 않은 첨부만 최대 3장 연결한다. */
	private void link(UUID me, long inquiryId, List<Long> ids) {
		List<Long> wanted = ids == null ? List.of() : ids;
		if (wanted.size() > MAX_ATTACHMENTS) {
			throw new BusinessException(InquiryErrorCode.ATTACH_LIMIT);
		}
		if (new HashSet<>(wanted).size() != wanted.size()) {
			throw new BusinessException(InquiryErrorCode.ATTACH_INVALID);
		}
		for (Long attachmentId : wanted) {
			int n = jdbc.sql("""
					UPDATE inquiry_attachments SET inquiry_id = :i
					WHERE attachment_id = :a AND uploader_id = :u AND inquiry_id IS NULL""")
				.param("i", inquiryId)
				.param("a", attachmentId)
				.param("u", me)
				.update();
			if (n == 0) {
				throw new BusinessException(InquiryErrorCode.ATTACH_INVALID);
			}
		}
	}

	static Summary summary(ResultSet rs, Requester requester) throws SQLException {
		return new Summary(rs.getString("inquiry_id"), rs.getString("kind"), rs.getBoolean("appeal"),
				rs.getString("title"), rs.getString("status"), rs.getTimestamp("created_at").toInstant(),
				instant(rs.getTimestamp("answered_at")), requester);
	}

	private static Instant instant(Timestamp t) {
		return t == null ? null : t.toInstant();
	}

}
