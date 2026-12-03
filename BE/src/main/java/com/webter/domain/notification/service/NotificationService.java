package com.webter.domain.notification.service;

import com.webter.domain.notification.dto.NotificationView;
import com.webter.domain.notification.entity.Notification;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.exception.NotificationErrorCode;
import com.webter.domain.notification.repository.NotificationRepository;
import com.webter.domain.reaction.dto.CursorPage;
import com.webter.domain.reaction.dto.CursorPage.Position;
import com.webter.domain.team.entity.InvitationStatus;
import com.webter.domain.user.entity.User;
import com.webter.global.entity.VisibilityStatus;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 알림 조회·읽음·삭제. 본인 알림만 다룬다. */
@Service
@RequiredArgsConstructor
public class NotificationService {

	private static final Instant MAX_DATE = Instant.parse("9999-12-31T23:59:59Z");

	private static final int QUOTE_LENGTH = 100;

	private final NotificationRepository notifications;

	private final JdbcClient jdbc;

	private final EntityManager em;

	private final List<NotificationTargetAccess> targetAccess;

	@Transactional(readOnly = true)
	public CursorPage<NotificationView> list(UUID userId, boolean unreadOnly, String cursor, int limit) {
		CursorPage.checkLimit(limit);
		String scope = "notification:" + userId + ":" + unreadOnly;
		Position after = Position.decode(cursor, scope);
		var rows = notifications.findPage(userId, unreadOnly, after == null ? MAX_DATE : after.date(),
				after == null ? Long.MAX_VALUE : after.id(), PageRequest.ofSize(limit + 1));
		var page = rows.subList(0, Math.min(rows.size(), limit));
		var views = toViews(page);
		var last = page.isEmpty() ? null : page.getLast();
		return new CursorPage<>(views,
				rows.size() > limit ? new Position(last.getCreatedAt(), last.getId(), 0).encode(scope) : null);
	}

	@Transactional(readOnly = true)
	public long unreadCount(UUID userId) {
		return notifications.countByRecipient_IdAndReadAtIsNull(userId);
	}

	@Transactional
	public void markRead(UUID userId, long id) {
		find(userId, id).markRead();
	}

	@Transactional
	public void markAllRead(UUID userId) {
		notifications.markAllRead(userId, Instant.now());
	}

	/** 한 건 삭제. 대기 중인 초대 알림은 수락·거절 전에 지울 수 없다. */
	@Transactional
	public void delete(UUID userId, long id) {
		Notification notification = find(userId, id);
		if (notification.getType() == NotificationType.TEAM_INVITATION && notification.getTargetInvitationId() != null
				&& invitationStatuses(Set.of(notification.getTargetInvitationId()))
					.get(notification.getTargetInvitationId()) == InvitationStatus.PENDING) {
			throw new BusinessException(NotificationErrorCode.PENDING_INVITATION);
		}
		notifications.delete(notification);
	}

	/** 지울 수 있는 알림을 모두 지운다(대기 중인 초대 알림은 남는다). */
	@Transactional
	public void deleteAll(UUID userId) {
		notifications.deleteAllHandled(userId);
	}

	/**
	 * 알림의 대상 화면에 지금 접근할 수 있는지 최신 상태로 확인한다(정책 Q108). 선택형 종류는 확인하는 구현이 없으면
	 * 접근 불가로 답하고, 기존 종류와 필수 알림은 본인에게 온 안내이므로 접근 가능으로 본다.
	 */
	@Transactional(readOnly = true)
	public boolean canAccessTarget(UUID userId, long id) {
		Notification notification = find(userId, id);
		NotificationType type = notification.getType();
		for (NotificationTargetAccess checker : targetAccess) {
			if (checker.supports(type)) {
				return checker.canAccess(notification, userId);
			}
		}
		return !NotificationPolicy.isOptional(type);
	}

	private Notification find(UUID userId, long id) {
		return notifications.findByIdAndRecipient_Id(id, userId)
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
	}

	private List<NotificationView> toViews(List<Notification> page) {
		Set<Long> serviceIds = new HashSet<>();
		Set<Long> reviewIds = new HashSet<>();
		Set<Long> commentIds = new HashSet<>();
		Set<Long> invitationIds = new HashSet<>();
		for (Notification n : page) {
			add(serviceIds, n.getTargetServiceId());
			add(reviewIds, n.getTargetReviewId());
			add(commentIds, n.getTargetCommentId());
			add(invitationIds, n.getTargetInvitationId());
		}
		Map<Long, String> serviceNames = names("select s.id, s.name from WebService s where s.id in :ids", serviceIds);
		Map<Long, String> reviewQuotes = names("""
				select r.id, r.content from Review r
				where r.id in :ids and r.visibilityStatus = com.webter.global.entity.VisibilityStatus.PUBLIC
				""", reviewIds);
		Set<Long> replyReviewIds = new HashSet<>();
		for (Notification n : page) {
			if (n.getType() == NotificationType.REVIEW_REPLY) {
				add(replyReviewIds, n.getTargetReviewId());
			}
		}
		// 제작자 답변 알림은 리뷰 본문이 아니라 제작자가 남긴 답글을 인용한다(리뷰당 답글은 하나다)
		Map<Long, String> replyQuotes = names("""
				select r.id, r.reply.content from Review r
				where r.id in :ids and r.visibilityStatus = com.webter.global.entity.VisibilityStatus.PUBLIC
				  and r.reply.visibilityStatus = com.webter.global.entity.VisibilityStatus.PUBLIC
				""", replyReviewIds);
		Map<Long, String> commentQuotes = names("""
				select c.id, c.content from ServiceComment c
				where c.id in :ids and c.deletedAt is null
				  and c.visibilityStatus = com.webter.global.entity.VisibilityStatus.PUBLIC
				""", commentIds);
		Map<Long, InvitationStatus> invitationById = invitationStatuses(invitationIds);
		Set<Long> teamIds = new HashSet<>();
		Set<Long> collectionIds = new HashSet<>();
		for (Notification n : page) {
			add(teamIds, n.getTargetTeamId());
			add(collectionIds, n.getTargetCollectionId());
		}
		Map<Long, NotificationView.Team> teamById = new HashMap<>();
		if (!teamIds.isEmpty()) {
			jdbc.sql("SELECT team_id, name, public_id, visibility_status FROM teams WHERE team_id IN (:ids)")
				.param("ids", teamIds)
				.query((rs, i) -> {
					boolean hidden = !"PUBLIC".equals(rs.getString(4));
					teamById.put(rs.getLong(1), new NotificationView.Team(String.valueOf(rs.getLong(1)),
							hidden ? "비공개된 팀" : rs.getString(2), hidden ? null : rs.getString(3)));
					return null;
				})
				.list();
		}
		Map<Long, String> collectionTitles = new HashMap<>();
		if (!collectionIds.isEmpty()) {
			jdbc.sql("SELECT collection_id, title FROM collections WHERE collection_id IN (:ids)")
				.param("ids", collectionIds)
				.query((rs, i) -> {
					collectionTitles.put(rs.getLong(1), rs.getString(2));
					return null;
				})
				.list();
		}
		return page.stream().map(n -> {
			String quote = n.getTargetCommentId() != null ? commentQuotes.get(n.getTargetCommentId())
					: n.getTargetReviewId() == null ? null
					: n.getType() == NotificationType.REVIEW_REPLY ? replyQuotes.get(n.getTargetReviewId())
					: reviewQuotes.get(n.getTargetReviewId());
			InvitationStatus invitationStatus = n.getTargetInvitationId() == null ? null
					: invitationById.get(n.getTargetInvitationId());
			NotificationView.Team team = n.getTargetTeamId() == null ? null
					: teamById.getOrDefault(n.getTargetTeamId(),
							new NotificationView.Team(String.valueOf(n.getTargetTeamId()), n.getTargetTeamName(), null));
			NotificationView.Collection collection = n.getTargetCollectionId() == null ? null
					: collectionTitles.containsKey(n.getTargetCollectionId())
							? new NotificationView.Collection(String.valueOf(n.getTargetCollectionId()),
									collectionTitles.get(n.getTargetCollectionId())) : null;
			return new NotificationView(String.valueOf(n.getId()), n.getType(), actor(n.getActor()),
					text(n.getTargetServiceId()), serviceNames.get(n.getTargetServiceId()),
					text(n.getTargetReviewId()), text(n.getTargetCommentId()), shorten(quote), n.getTargetKind(),
					n.getReason(),
					invitationStatus == null ? null
							: new NotificationView.Invitation(String.valueOf(n.getTargetInvitationId()), invitationStatus),
					team, n.getTargetRole(), collection, text(n.getTargetRefId()), n.getTitle(), n.getReadAt() != null,
					n.getCreatedAt());
		}).toList();
	}

	/** 초대의 현재 상태. 대기 중이어도 기간이 지났으면 EXPIRED로 본다. */
	private Map<Long, InvitationStatus> invitationStatuses(Set<Long> ids) {
		Map<Long, InvitationStatus> result = new HashMap<>();
		if (ids.isEmpty()) {
			return result;
		}
		jdbc.sql("SELECT invitation_id, status, expires_at <= now() AS expired FROM team_invitations WHERE invitation_id IN (:ids)")
			.param("ids", ids)
			.query((rs, i) -> {
				InvitationStatus status = InvitationStatus.valueOf(rs.getString(2));
				result.put(rs.getLong(1), status == InvitationStatus.PENDING && rs.getBoolean(3)
						? InvitationStatus.EXPIRED : status);
				return null;
			})
			.list();
		return result;
	}

	private Map<Long, String> names(String jpql, Set<Long> ids) {
		Map<Long, String> result = new HashMap<>();
		if (ids.isEmpty()) {
			return result;
		}
		List<?> rows = em.createQuery(jpql).setParameter("ids", ids).getResultList();
		for (Object row : rows) {
			Object[] cols = (Object[]) row;
			result.put((Long) cols[0], (String) cols[1]);
		}
		return result;
	}

	private static NotificationView.Actor actor(User actor) {
		if (actor == null || actor.getVisibilityStatus() != VisibilityStatus.PUBLIC) {
			return null;
		}
		return new NotificationView.Actor(actor.getId().toString(), actor.getUsername(), actor.getPublicNickname());
	}

	private static void add(Set<Long> ids, Long id) {
		if (id != null) {
			ids.add(id);
		}
	}

	private static String text(Long id) {
		return id == null ? null : String.valueOf(id);
	}

	private static String shorten(String text) {
		if (text == null || text.codePointCount(0, text.length()) <= QUOTE_LENGTH) {
			return text;
		}
		return text.substring(0, text.offsetByCodePoints(0, QUOTE_LENGTH)) + "…";
	}

}
