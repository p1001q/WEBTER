package com.webter.domain.notice.service;

import com.webter.domain.admin.service.AdminAudit;
import com.webter.domain.admin.service.AdminGuard;
import com.webter.domain.notice.dto.NoticeDto.AdminSummary;
import com.webter.domain.notice.dto.NoticeDto.Create;
import com.webter.domain.notice.dto.NoticeDto.Detail;
import com.webter.domain.notice.dto.NoticeDto.Kind;
import com.webter.domain.notice.dto.NoticeDto.Notify;
import com.webter.domain.notice.dto.NoticeDto.Page;
import com.webter.domain.notice.dto.NoticeDto.Summary;
import com.webter.domain.notice.dto.NoticeDto.Update;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공지사항(정책 Q336~343). 운영진만 쓰고 모두 읽는다. 일반·업데이트·점검 종류, 상단 고정, 작성·수정·삭제를 지원한다.
 *
 * <ul>
 * <li>내부 알림은 작성할 때 한 번만 고른다. GENERAL은 선택형 일반 공지 알림(수신 설정에 따름), OPERATION은 끌 수 없는 필수 운영
 * 안내다. 수정·고정·삭제로는 알림을 다시 보내지 않으며, 같은 공지의 같은 수신자는 알림 중복 방지 키로도 한 번만 저장된다.</li>
 * <li>예약 발송, 개인별 맞춤 공지, 이메일·푸시는 없다.</li>
 * <li>조치(작성·수정·고정·삭제)는 운영진 조치 이력에 남긴다. 삭제된 공지의 알림은 눌러도 열리지 않는다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class NoticeService {

	static final int PAGE_SIZE = 20;

	private static final RowMapper<Summary> SUMMARY = (rs, i) -> new Summary(rs.getLong(1), Kind.valueOf(rs.getString(2)),
			rs.getString(3), rs.getBoolean(4), rs.getTimestamp(5).toInstant());

	private final AdminGuard guard;

	private final JdbcClient jdbc;

	private final AdminAudit audit;

	private final NotificationDispatcher dispatcher;

	// ---- 공개 ----

	@Transactional(readOnly = true)
	public Page<Summary> list(int page) {
		checkPage(page);
		var rows = jdbc.sql("""
				SELECT notice_id, kind, title, pinned, created_at FROM notices
				ORDER BY pinned DESC, created_at DESC, notice_id DESC LIMIT :limit OFFSET :offset""")
			.param("limit", PAGE_SIZE + 1)
			.param("offset", (long) page * PAGE_SIZE)
			.query(SUMMARY)
			.list();
		return slice(rows, page);
	}

	@Transactional(readOnly = true)
	public Detail detail(long id) {
		return jdbc.sql("SELECT notice_id, kind, title, body, pinned, created_at, updated_at FROM notices WHERE notice_id = :n")
			.param("n", id)
			.query((rs, i) -> new Detail(rs.getLong(1), Kind.valueOf(rs.getString(2)), rs.getString(3), rs.getString(4),
					rs.getBoolean(5), rs.getTimestamp(6).toInstant(), rs.getTimestamp(7).toInstant()))
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
	}

	// ---- 운영진 ----

	@Transactional(readOnly = true)
	public Page<AdminSummary> adminList(UUID adminId, int page) {
		guard.require(adminId);
		checkPage(page);
		var rows = jdbc.sql("""
				SELECT notice_id, kind, title, pinned, notify_mode, notified_at, notified_count, created_at, updated_at
				FROM notices ORDER BY pinned DESC, created_at DESC, notice_id DESC LIMIT :limit OFFSET :offset""")
			.param("limit", PAGE_SIZE + 1)
			.param("offset", (long) page * PAGE_SIZE)
			.query((rs, i) -> new AdminSummary(rs.getLong(1), Kind.valueOf(rs.getString(2)), rs.getString(3),
					rs.getBoolean(4), Notify.valueOf(rs.getString(5)),
					rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(), (Integer) rs.getObject(7),
					rs.getTimestamp(8).toInstant(), rs.getTimestamp(9).toInstant()))
			.list();
		return slice(rows, page);
	}

	/** 공지를 올린다. notify가 NONE이 아니면 같은 트랜잭션에서 한 번 알림을 보낸다. */
	@Transactional
	public AdminSummary create(UUID adminId, Create input) {
		guard.require(adminId);
		Notify notify = input.notifyMode() == null ? Notify.NONE : input.notifyMode();
		boolean pinned = Boolean.TRUE.equals(input.pinned());
		String title = input.title().strip();
		String body = input.body().strip();
		if (title.isEmpty() || body.isEmpty()) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		long id = jdbc.sql("""
				INSERT INTO notices (kind, title, body, pinned, author_id, notify_mode) VALUES (:k, :t, :b, :p, :a, :n)
				RETURNING notice_id""")
			.param("k", input.kind().name())
			.param("t", title)
			.param("b", body)
			.param("p", pinned)
			.param("a", adminId)
			.param("n", notify.name())
			.query(Long.class)
			.single();
		if (notify != Notify.NONE) {
			NotificationType type = notify == Notify.OPERATION ? NotificationType.OPERATION_NOTICE
					: NotificationType.NOTICE_GENERAL;
			List<UUID> everyone = jdbc.sql("SELECT user_id FROM users WHERE user_id <> :a").param("a", adminId).query(UUID.class).list();
			// 수신자는 발송 시점의 최신 설정과 제재 상태로 걸러진다(선택형은 끈 회원·제재 회원 제외, 필수는 모두)
			int sent = dispatcher.dispatch(Event.of(type, "notice:" + id).target("NOTICE", id, title), everyone);
			jdbc.sql("UPDATE notices SET notified_at = now(), notified_count = :c WHERE notice_id = :n")
				.param("c", sent)
				.param("n", id)
				.update();
		}
		audit.record(adminId, "NOTICE", String.valueOf(id), "NOTICE_CREATE", "공지를 올렸어요.", null,
				AdminAudit.state("kind", input.kind().name(), "title", title, "pinned", pinned, "notify", notify.name()));
		return adminOne(id);
	}

	/** 공지 수정. 알림은 다시 보내지 않는다. */
	@Transactional
	public AdminSummary update(UUID adminId, long id, Update input) {
		guard.require(adminId);
		var before = lock(id);
		String title = input.title().strip();
		String body = input.body().strip();
		if (title.isEmpty() || body.isEmpty()) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		jdbc.sql("UPDATE notices SET kind = :k, title = :t, body = :b, updated_at = now() WHERE notice_id = :n")
			.param("k", input.kind().name())
			.param("t", title)
			.param("b", body)
			.param("n", id)
			.update();
		audit.record(adminId, "NOTICE", String.valueOf(id), "NOTICE_UPDATE", "공지를 수정했어요.",
				AdminAudit.state("kind", before[0], "title", before[1]),
				AdminAudit.state("kind", input.kind().name(), "title", title));
		return adminOne(id);
	}

	@Transactional
	public AdminSummary pin(UUID adminId, long id, boolean pinned) {
		guard.require(adminId);
		var before = lock(id);
		jdbc.sql("UPDATE notices SET pinned = :p, updated_at = now() WHERE notice_id = :n")
			.param("p", pinned)
			.param("n", id)
			.update();
		audit.record(adminId, "NOTICE", String.valueOf(id), pinned ? "NOTICE_PIN" : "NOTICE_UNPIN",
				pinned ? "공지를 상단에 고정했어요." : "공지 상단 고정을 풀었어요.", AdminAudit.state("pinned", before[2]),
				AdminAudit.state("pinned", pinned));
		return adminOne(id);
	}

	@Transactional
	public void delete(UUID adminId, long id, String reason) {
		guard.require(adminId);
		var before = lock(id);
		jdbc.sql("DELETE FROM notices WHERE notice_id = :n").param("n", id).update();
		audit.record(adminId, "NOTICE", String.valueOf(id), "NOTICE_DELETE", reason.strip(),
				AdminAudit.state("kind", before[0], "title", before[1], "pinned", before[2]), AdminAudit.state("deleted", true));
	}

	private Object[] lock(long id) {
		return jdbc.sql("SELECT kind, title, pinned FROM notices WHERE notice_id = :n FOR UPDATE")
			.param("n", id)
			.query((rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getBoolean(3) })
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
	}

	private AdminSummary adminOne(long id) {
		return jdbc.sql("""
				SELECT notice_id, kind, title, pinned, notify_mode, notified_at, notified_count, created_at, updated_at
				FROM notices WHERE notice_id = :n""")
			.param("n", id)
			.query((rs, i) -> new AdminSummary(rs.getLong(1), Kind.valueOf(rs.getString(2)), rs.getString(3),
					rs.getBoolean(4), Notify.valueOf(rs.getString(5)),
					rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(), (Integer) rs.getObject(7),
					rs.getTimestamp(8).toInstant(), rs.getTimestamp(9).toInstant()))
			.single();
	}

	private static <T> Page<T> slice(List<T> rows, int page) {
		boolean more = rows.size() > PAGE_SIZE;
		return new Page<>(more ? rows.subList(0, PAGE_SIZE) : rows, page, more);
	}

	private static void checkPage(int page) {
		if (page < 0 || page > 100_000) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
	}

}
