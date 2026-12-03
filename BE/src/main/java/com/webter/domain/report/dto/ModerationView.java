package com.webter.domain.report.dto;

import com.webter.domain.report.entity.ModerationAction;
import com.webter.domain.report.entity.Report;
import com.webter.domain.report.entity.ReportStatus;
import com.webter.domain.report.entity.ReportTargetType;
import com.webter.global.entity.VisibilityStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Slice;

public final class ModerationView {

	private ModerationView() {
	}

	public record Page<T>(List<T> items, int page, boolean hasNext) {

		public static <T> Page<T> of(Slice<T> slice) {
			return new Page<>(slice.getContent(), slice.getNumber(), slice.hasNext());
		}
	}

	public record TargetRef(ReportTargetType targetType, String targetId) {
	}

	public record TargetPreview(String title, String content, UUID authorId, String serviceId,
			VisibilityStatus visibility, String hiddenReason) {
	}

	/** status는 WAITING(대기)·REVIEWING(검토 중)·DONE(처리 완료). 신고자 정보는 어디에도 담지 않는다. */
	public record ReportGroup(TargetRef target, long reportCount, long pendingCount, Instant latestAt, String status,
			boolean temporarilyHidden, String title) {
	}

	public record Queue(Page<ReportGroup> groups, long pendingCount, long reviewingCount) {
	}

	public record ReasonCount(String reason, long count) {
	}

	public record ReportEntry(String id, String reason, String detail, ReportStatus status, Instant createdAt,
			Instant reviewedAt, String resolutionNote) {

		public static ReportEntry of(Report report) {
			return new ReportEntry(report.getId().toString(), report.getReasonCode(), report.getDetail(), report.getStatus(),
				report.getCreatedAt(), report.getReviewedAt(), report.getResolutionNote());
		}
	}

	public record Detail(TargetRef target, TargetPreview preview, long reportCount, long pendingCount,
			List<ReasonCount> reasons, Page<ReportEntry> reports, String status, List<Action> actions) {
	}

	public record ImpactCount(String label, long count) {
	}

	/** 영구 삭제 전에 보여 주는 영향 범위. 함께 사라지는 연결 데이터의 개수다. */
	public record DeleteImpact(TargetRef target, String title, boolean deletable, List<ImpactCount> items) {
	}

	/** 이력의 대상은 신고 대상 외에 공지·캠페인 같은 운영 대상도 있어 종류를 문자열로 둔다. */
	public record ActionTarget(String targetType, String targetId) {
	}

	public record HiddenTarget(TargetRef target, TargetPreview preview) {
	}

	public record Action(String id, ActionTarget target, String type, String reason, UUID actorId, boolean automatic,
			Instant createdAt, String before, String after, String actorName) {

		public static Action of(ModerationAction action) {
			return new Action(action.getId().toString(),
				new ActionTarget(action.getTargetType().name(), action.getTargetKey()), action.getActionType(),
				action.getReason(), action.getActor() == null ? null : action.getActor().getId(), action.isAutomatic(),
				action.getCreatedAt(), action.getBeforeState(), action.getAfterState(),
				action.getActor() == null ? null : action.getActor().getNickname());
		}
	}
}
