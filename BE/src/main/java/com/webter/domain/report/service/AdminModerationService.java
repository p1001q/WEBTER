package com.webter.domain.report.service;

import static com.webter.domain.report.dto.ModerationInput.Decision.DELETE;
import static com.webter.domain.report.dto.ModerationInput.Decision.DISMISS;
import static com.webter.domain.report.entity.ReportStatus.OPEN;
import static com.webter.global.entity.VisibilityStatus.HIDDEN;
import static com.webter.global.entity.VisibilityStatus.PUBLIC;
import static com.webter.global.entity.VisibilityStatus.TEMP_HIDDEN;

import com.webter.domain.admin.service.AdminAudit;
import com.webter.domain.admin.service.AdminGuard;
import com.webter.domain.admin.service.AdminHistoryService;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.domain.notification.service.NotificationPublisher;
import com.webter.domain.report.dto.ModerationInput.Decision;
import com.webter.domain.report.dto.ModerationInput.ReleaseSanction;
import com.webter.domain.report.dto.ModerationInput.Resolve;
import com.webter.domain.report.dto.ModerationInput.SanctionMember;
import com.webter.domain.report.dto.ModerationView.Action;
import com.webter.domain.report.dto.ModerationView.DeleteImpact;
import com.webter.domain.report.dto.ModerationView.Detail;
import com.webter.domain.report.dto.ModerationView.HiddenTarget;
import com.webter.domain.report.dto.ModerationView.ImpactCount;
import com.webter.domain.report.dto.ModerationView.Page;
import com.webter.domain.report.dto.ModerationView.Queue;
import com.webter.domain.report.dto.ModerationView.ReasonCount;
import com.webter.domain.report.dto.ModerationView.ReportEntry;
import com.webter.domain.report.dto.ModerationView.ReportGroup;
import com.webter.domain.report.dto.ModerationView.TargetRef;
import com.webter.domain.report.entity.ModerationAction;
import com.webter.domain.report.entity.Report;
import com.webter.domain.report.entity.ReportTargetType;
import com.webter.domain.report.exception.ReportErrorCode;
import com.webter.domain.report.repository.ModerationActionRepository;
import com.webter.domain.report.repository.ReportRepository;
import com.webter.domain.report.repository.ReportTargetStore;
import com.webter.domain.report.repository.ReportTargetStore.Target;
import com.webter.domain.user.entity.AccountStatus;
import com.webter.domain.user.entity.User;
import com.webter.domain.user.entity.UserRole;
import com.webter.domain.user.repository.UserRepository;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminModerationService {

	private static final int PAGE_SIZE = 20;

	private final ReportRepository reports;
	private final ModerationActionRepository actions;
	private final ReportTargetStore targets;
	private final UserRepository users;
	private final NotificationPublisher notifications;
	private final NotificationDispatcher dispatcher;
	private final AdminGuard guard;
	private final AdminHistoryService history;
	private final JdbcClient jdbc;

	/**
	 * 통합 신고 목록(정책 Q308~314). 대상별로 묶고, 임시 비공개이면서 미처리 신고가 있는 대상 → 미처리 신고가 있는 대상 → 최근순으로
	 * 정렬한다. status는 WAITING(대기)·REVIEWING(검토 중)·DONE(처리 완료)·ACTIVE(대기+검토 중)·ALL이고, 비우면 pendingOnly로 정한다.
	 * 신고자 정보는 담지 않는다.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Queue queue(UUID adminId, boolean pendingOnly, int page) {
		return queue(adminId, pendingOnly ? "ACTIVE" : "ALL", null, page);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Queue queue(UUID adminId, String status, ReportTargetType type, int page) {
		requireAdmin(adminId);
		String filter = switch (status == null ? "ACTIVE" : status) {
			case "WAITING" -> "g.pending > 0 AND NOT g.reviewing";
			case "REVIEWING" -> "g.pending > 0 AND g.reviewing";
			case "DONE" -> "g.pending = 0";
			case "ALL" -> "TRUE";
			case "ACTIVE" -> "g.pending > 0";
			default -> throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		};
		PageRequest paging = page(page);
		var rows = jdbc.sql("""
				SELECT g.target_type, g.target_key, g.total, g.pending, g.latest_at, g.reviewing, g.hidden FROM (
				  SELECT r.target_type, r.target_key, count(*) AS total, count(*) FILTER (WHERE r.status = 'OPEN') AS pending,
				         max(r.created_at) AS latest_at, bool_or(rr.target_key IS NOT NULL) AS reviewing,
				         bool_or(h.target_key IS NOT NULL) AS hidden
				  FROM reports r
				  LEFT JOIN report_reviews rr ON rr.target_type = r.target_type AND rr.target_key = r.target_key
				  LEFT JOIN (""" + ReportTargetStore.temporarilyHiddenKeysSql() + """
				  ) h ON h.target_type = r.target_type AND h.target_key = r.target_key
				  WHERE (CAST(:type AS varchar) IS NULL OR r.target_type = :type)
				  GROUP BY r.target_type, r.target_key) g
				WHERE""" + " " + filter + "\n" + """
				 ORDER BY (g.hidden AND g.pending > 0) DESC, (g.pending > 0) DESC, g.latest_at DESC, g.target_type, g.target_key
				 LIMIT :limit OFFSET :offset""")
			.param("type", type == null ? null : type.name())
			.param("limit", paging.getPageSize() + 1)
			.param("offset", paging.getOffset())
			.query((rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getLong(3), rs.getLong(4),
					rs.getTimestamp(5).toInstant(), rs.getBoolean(6), rs.getBoolean(7) })
			.list();
		boolean more = rows.size() > PAGE_SIZE;
		List<ReportGroup> groups = new ArrayList<>();
		for (Object[] row : rows.subList(0, more ? PAGE_SIZE : rows.size())) {
			var ref = new TargetRef(ReportTargetType.valueOf((String) row[0]), (String) row[1]);
			long pending = (long) row[3];
			String groupStatus = pending == 0 ? "DONE" : (boolean) row[5] ? "REVIEWING" : "WAITING";
			String title = targets.find(ref).map(t -> t.preview().title()).orElse(null);
			groups.add(new ReportGroup(ref, (long) row[2], pending, (Instant) row[4], groupStatus, (boolean) row[6], title));
		}
		long reviewing = jdbc.sql("""
				SELECT count(*) FROM report_reviews rr WHERE EXISTS (SELECT 1 FROM reports r
				  WHERE r.target_type = rr.target_type AND r.target_key = rr.target_key AND r.status = 'OPEN')""")
			.query(Long.class)
			.single();
		return new Queue(new Page<>(groups, page, more), reports.countByStatus(OPEN), reviewing);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Detail detail(UUID adminId, TargetRef ref, int page) {
		requireAdmin(adminId);
		var type = ref.targetType();
		var key = ref.targetId();
		var preview = targets.find(ref).map(Target::preview).orElse(null);
		var reasons = reports.summarizeReasons(type, key).stream()
			.map(row -> new ReasonCount(row.getReason(), row.getCount())).toList();
		long total = reasons.stream().mapToLong(ReasonCount::count).sum();
		if (preview == null && total == 0) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		var entries = reports.findByTargetTypeAndTargetKeyOrderByCreatedAtDescIdDesc(type, key, page(page))
			.map(ReportEntry::of);
		long pending = reports.countByTargetTypeAndTargetKeyAndStatus(type, key, OPEN);
		boolean reviewing = jdbc.sql("SELECT EXISTS (SELECT 1 FROM report_reviews WHERE target_type = :t AND target_key = :k)")
			.param("t", type.name())
			.param("k", key)
			.query(Boolean.class)
			.single();
		String status = pending == 0 ? "DONE" : reviewing ? "REVIEWING" : "WAITING";
		return new Detail(ref, preview, total, pending, reasons, Page.of(entries), status,
			history.targetHistory(type.name(), key));
	}

	/** 미처리 신고가 있는 대상을 '검토 중'으로 표시한다. 조치를 하면 표시가 지워진다. */
	@Transactional
	public void startReview(UUID adminId, TargetRef ref) {
		requireAdmin(adminId);
		if (reports.countByTargetTypeAndTargetKeyAndStatus(ref.targetType(), ref.targetId(), OPEN) == 0) {
			throw new BusinessException(ReportErrorCode.ACTION_NOT_AVAILABLE);
		}
		jdbc.sql("""
				INSERT INTO report_reviews (target_type, target_key, admin_id) VALUES (:t, :k, :a)
				ON CONFLICT (target_type, target_key) DO NOTHING""")
			.param("t", ref.targetType().name())
			.param("k", ref.targetId())
			.param("a", adminId)
			.update();
	}

	@Transactional(readOnly = true)
	public Page<HiddenTarget> temporarilyHidden(UUID adminId, int page) {
		requireAdmin(adminId);
		return Page.of(targets.temporarilyHidden(page(page)));
	}

	@Transactional(readOnly = true)
	public Page<Action> history(UUID adminId, int page) {
		return history.page(adminId, null, null, null, page);
	}

	/** 영구 삭제 전에 대상과 함께 사라지는 연결 데이터의 개수를 알려 준다(정책 Q306). 삭제하지 않는다. */
	@Transactional(readOnly = true)
	public DeleteImpact deleteImpact(UUID adminId, TargetRef ref) {
		requireAdmin(adminId);
		var target = targets.find(ref).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		boolean deletable = ref.targetType() != ReportTargetType.PROFILE && ref.targetType() != ReportTargetType.TEAM;
		long id = target.rowId();
		List<ImpactCount> items = new ArrayList<>();
		switch (ref.targetType()) {
			case SERVICE -> {
				items.add(count("리뷰", "SELECT count(*) FROM reviews WHERE service_id = :id", id));
				items.add(count("댓글", "SELECT count(*) FROM service_comments WHERE service_id = :id", id));
				items.add(count("좋아요·저장", "SELECT count(*) FROM service_reactions WHERE service_id = :id", id));
				items.add(count("모음터에 담긴 횟수", "SELECT count(*) FROM collection_items WHERE service_id = :id", id));
				items.add(count("캠페인", "SELECT count(*) FROM campaigns WHERE service_id = :id", id));
				items.add(count("소통터 관련 서비스 첨부",
						"SELECT count(*) FROM community_post_services WHERE service_id = :id", id));
			}
			case COLLECTION -> {
				items.add(count("담긴 서비스", "SELECT count(*) FROM collection_items WHERE collection_id = :id", id));
				items.add(count("좋아요", "SELECT count(*) FROM collection_likes WHERE collection_id = :id", id));
				items.add(count("저장", "SELECT count(*) FROM collection_saves WHERE collection_id = :id", id));
				items.add(count("캠페인", "SELECT count(*) FROM campaigns WHERE collection_id = :id", id));
			}
			case REVIEW -> items.add(count("제작자 답글 포함 여부(답글이 있으면 함께 삭제)",
					"SELECT count(*) FROM reviews WHERE review_id = :id AND reply_id IS NOT NULL", id));
			case COMMUNITY_POST -> {
				items.add(count("의견", "SELECT count(*) FROM community_opinions WHERE post_id = :id", id));
				items.add(count("투표", "SELECT count(*) FROM community_votes WHERE post_id = :id", id));
				items.add(count("공감", "SELECT count(*) FROM community_empathies WHERE post_id = :id", id));
				items.add(count("출시 알림 신청", "SELECT count(*) FROM community_launch_subscriptions WHERE post_id = :id", id));
				items.add(count("관련 서비스 첨부", "SELECT count(*) FROM community_post_services WHERE post_id = :id", id));
			}
			default -> {
			}
		}
		items.add(new ImpactCount("접수된 신고(대상이 삭제돼도 신고와 조치 이력은 남아요)",
				reports.countByTargetTypeAndTargetKey(ref.targetType(), ref.targetId())));
		return new DeleteImpact(ref, target.preview().title(), deletable, items);
	}

	private ImpactCount count(String label, String sql, long id) {
		return new ImpactCount(label, jdbc.sql(sql).param("id", id).query(Long.class).single());
	}

	@Transactional
	public Action resolve(UUID adminId, TargetRef ref, Resolve input) {
		User admin = requireAdmin(adminId);
		var target = targets.lock(ref);
		var open = reports.findByTargetTypeAndTargetKeyAndStatusOrderById(ref.targetType(), ref.targetId(), OPEN);
		var decision = input.action();
		String reason = input.reason().strip();
		if (target.isEmpty() && decision != DISMISS) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		if (decision == DELETE) {
			// 삭제할 수 없는 대상(프로필·팀)은 확인 여부와 관계없이 먼저 거절한다
			requireAvailable(ref.targetType() != ReportTargetType.PROFILE && ref.targetType() != ReportTargetType.TEAM);
			if (!Boolean.TRUE.equals(input.confirmed())) {
				throw new BusinessException(ReportErrorCode.CONFIRMATION_REQUIRED);
			}
		}

		var visibility = target.map(t -> t.preview().visibility()).orElse(null);
		String before = AdminAudit.json(AdminAudit.state("visibility", visibility == null ? null : visibility.name(),
				"openReports", open.size()));
		String after;
		switch (decision) {
			case RESTORE -> {
				requireAvailable(visibility != PUBLIC);
				targets.changeVisibility(ref, PUBLIC, null);
				open.forEach(report -> report.dismiss(admin, reason));
				if (ref.targetType() == ReportTargetType.SERVICE && visibility == TEMP_HIDDEN) {
					notifications.serviceModerated(NotificationType.SERVICE_UNHIDDEN, target.orElseThrow().rowId(), null);
				}
				if (ref.targetType() == ReportTargetType.COLLECTION && visibility == TEMP_HIDDEN) {
					notifications.collectionModerated(NotificationType.COLLECTION_UNHIDDEN, target.orElseThrow().rowId(), null);
				}
				after = AdminAudit.json(AdminAudit.state("visibility", "PUBLIC", "openReports", 0));
			}
			case HIDE -> {
				requireAvailable(visibility != HIDDEN);
				targets.changeVisibility(ref, HIDDEN, reason);
				open.forEach(report -> report.resolve(admin, reason));
				if (ref.targetType() == ReportTargetType.SERVICE) {
					notifications.serviceModerated(NotificationType.SERVICE_BLOCKED, target.orElseThrow().rowId(), reason);
				}
				if (ref.targetType() == ReportTargetType.COLLECTION) {
					notifications.collectionModerated(NotificationType.COLLECTION_HIDDEN, target.orElseThrow().rowId(), reason);
				}
				after = AdminAudit.json(AdminAudit.state("visibility", "HIDDEN", "openReports", 0));
			}
			case DELETE -> {
				requireAvailable(ref.targetType() != ReportTargetType.PROFILE && ref.targetType() != ReportTargetType.TEAM);
				open.forEach(report -> report.resolve(admin, reason));
				// 삭제 시 DB가 대상 외래키를 비우기 전에 관리자의 처리 상태를 먼저 저장한다.
				reports.flush();
				targets.delete(target.orElseThrow());
				after = AdminAudit.json(AdminAudit.state("deleted", true, "openReports", 0));
			}
			case DISMISS -> {
				requireAvailable(!open.isEmpty());
				open.forEach(report -> report.dismiss(admin, reason));
				after = AdminAudit.json(AdminAudit.state("visibility", visibility == null ? null : visibility.name(),
						"openReports", 0));
			}
			default -> throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		jdbc.sql("DELETE FROM report_reviews WHERE target_type = :t AND target_key = :k")
			.param("t", ref.targetType().name())
			.param("k", ref.targetId())
			.update();
		Report basis = open.isEmpty() ? null : open.getFirst();
		Action recorded = record(ref, admin, basis, decision.name(), reason, before, after);
		if (decision == Decision.HIDE) {
			notifyCommunityAuthor(ref, target.orElseThrow(), recorded.id(), reason);
		}
		return recorded;
	}

	/**
	 * 운영진이 소통터 게시글·의견·관련 서비스 첨부를 최종 비공개하면 작성자(첨부는 첨부한 회원)에게 필수 운영 안내로 알린다.
	 * 신고 및 제재 안내는 수신 설정으로 끌 수 없는 필수 알림이다(정책 Q355). 신고자 정보와 처리한 운영진은 담지 않는다.
	 */
	private void notifyCommunityAuthor(TargetRef ref, Target target, String actionId, String reason) {
		String subject = switch (ref.targetType()) {
			case COMMUNITY_POST -> "내 게시글이 운영 검토로 비공개되었어요.";
			case COMMUNITY_OPINION -> "내 의견이 운영 검토로 비공개되었어요.";
			case POST_SERVICE -> "내가 첨부한 관련 서비스가 운영 검토로 비공개되었어요.";
			default -> null;
		};
		UUID author = target.preview().authorId();
		if (subject == null || author == null) {
			return;
		}
		dispatcher.dispatch(Event.of(NotificationType.OPERATION_NOTICE, "mod-hide:" + actionId)
			.target("OPERATION", null, subject)
			.reason(reason), author);
	}

	@Transactional
	public Action sanction(UUID adminId, UUID memberId, SanctionMember input) {
		User admin = requireAdmin(adminId);
		User member = users.findLockedById(memberId).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		if (member.getRole() == UserRole.ADMIN) {
			throw new BusinessException(ReportErrorCode.ADMIN_SANCTION_NOT_AVAILABLE);
		}
		String reason = input.reason().strip();
		if (input.action() == com.webter.domain.report.dto.ModerationInput.Sanction.SUSPENDED
				&& !Boolean.TRUE.equals(input.confirmed())) {
			throw new BusinessException(ReportErrorCode.CONFIRMATION_REQUIRED);
		}
		AccountStatus beforeStatus = member.getAccountStatus();
		switch (input.action()) {
			case WARNING -> { /* 경고는 조치 이력만 남기고 현재 제한을 유지한다. */ }
			case REGISTRATION_RESTRICTED -> {
				requireAvailable(member.getAccountStatus() == AccountStatus.ACTIVE);
				member.restrict(AccountStatus.REGISTRATION_RESTRICTED, reason);
				notifications.registrationRestricted(member, reason);
			}
			case SUSPENDED -> {
				requireAvailable(member.getAccountStatus() != AccountStatus.SUSPENDED);
				member.restrict(AccountStatus.SUSPENDED, reason);
			}
		}
		Action recorded = record(new TargetRef(ReportTargetType.PROFILE, memberId.toString()), admin, null,
				input.action().name(), reason, AdminAudit.json(AdminAudit.state("accountStatus", beforeStatus.name())),
				AdminAudit.json(AdminAudit.state("accountStatus", member.getAccountStatus().name())));
		// 제재 사유는 필수이고 사용자에게 알린다(정책 Q295, 경고 포함). 필수 운영 안내라 알림 설정과 무관하게 보낸다.
		// 등록 제한은 기존 전용 알림이 맡는다.
		String notice = switch (input.action()) {
			case WARNING -> "운영진에게 경고를 받았어요. 사유를 확인해 주세요.";
			case SUSPENDED -> "계정 이용이 제한되었어요. 내 제재 내역에서 이의 제기할 수 있어요.";
			case REGISTRATION_RESTRICTED -> null;
		};
		if (notice != null) {
			dispatcher.dispatch(Event.of(NotificationType.OPERATION_NOTICE, "sanction:" + recorded.id())
				.target("ACCOUNT", null, notice)
				.reason(reason), memberId);
		}
		return recorded;
	}

	/** 제재 해제(정책 Q296). 이용 제한·등록 제한을 정상으로 되돌리고 사유와 전후 상태를 남기며 회원에게 알린다. */
	@Transactional
	public Action releaseSanction(UUID adminId, UUID memberId, ReleaseSanction input) {
		User admin = requireAdmin(adminId);
		User member = users.findLockedById(memberId).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		requireAvailable(member.getAccountStatus() != AccountStatus.ACTIVE);
		String reason = input.reason().strip();
		AccountStatus beforeStatus = member.getAccountStatus();
		member.restrict(AccountStatus.ACTIVE, null);
		Action recorded = record(new TargetRef(ReportTargetType.PROFILE, memberId.toString()), admin, null, "RELEASE",
				reason, AdminAudit.json(AdminAudit.state("accountStatus", beforeStatus.name())),
				AdminAudit.json(AdminAudit.state("accountStatus", "ACTIVE")));
		dispatcher.dispatch(Event.of(NotificationType.OPERATION_NOTICE, "sanction:" + recorded.id())
			.target("ACCOUNT", null, "계정 제한이 해제되었어요.")
			.reason(reason), memberId);
		return recorded;
	}

	private Action record(TargetRef ref, User admin, Report basis, String type, String reason, String before,
			String after) {
		return Action.of(actions.save(ModerationAction.builder().targetType(ref.targetType()).targetKey(ref.targetId())
			.actor(admin).report(basis).actionType(type).reason(reason).beforeState(before).afterState(after).build()));
	}

	private User requireAdmin(UUID id) {
		guard.require(id);
		return users.findById(id).orElseThrow(() -> new BusinessException(CommonErrorCode.FORBIDDEN));
	}

	private static void requireAvailable(boolean allowed) {
		if (!allowed) {
			throw new BusinessException(ReportErrorCode.ACTION_NOT_AVAILABLE);
		}
	}

	private static PageRequest page(int page) {
		if (page < 0 || page > 100_000) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return PageRequest.of(page, PAGE_SIZE);
	}
}
