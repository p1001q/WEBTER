package com.webter.domain.notification.service;

import com.webter.domain.notification.entity.Notification;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.user.entity.User;
import com.webter.domain.webservice.entity.WebService;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 리뷰·댓글·답글 쪽에서 알림을 만든다. 호출한 쪽의 트랜잭션 안에서 저장하므로 본문 저장이 실패하면 알림도 남지 않는다.
 * 자기 행동은 알리지 않는다. 익명·비회원이 쓴 글은 알림에 작성자를 담지 않는다.
 */
@Component
@RequiredArgsConstructor
public class NotificationPublisher {

	private final EntityManager em;

	/** 내 서비스(등록자·팀원)에 리뷰가 달림. author는 비회원이면 null이다. */
	public void reviewCreated(WebService service, Long reviewId, User author, boolean anonymous) {
		User actor = anonymous ? null : author;
		for (User maker : makers(service)) {
			if (!same(maker, author)) {
				em.persist(Notification.reviewCreated(maker, actor, service.getId(), reviewId));
			}
		}
	}

	/** 내 서비스(등록자·팀원)에 댓글이 달림. */
	public void commentCreated(WebService service, Long commentId, User author, boolean anonymous) {
		User actor = anonymous ? null : author;
		for (User maker : makers(service)) {
			if (!same(maker, author)) {
				em.persist(Notification.commentCreated(maker, actor, service.getId(), commentId));
			}
		}
	}

	/** 내 댓글에 답글이 달림. 부모 댓글 작성자가 탈퇴했거나 본인이면 알리지 않는다. */
	public void commentReply(WebService service, Long replyId, User parentAuthor, User author, boolean anonymous) {
		if (parentAuthor == null || same(parentAuthor, author)) {
			return;
		}
		em.persist(Notification.commentReply(parentAuthor, anonymous ? null : author, service.getId(), replyId));
	}

	/** 내 리뷰에 제작자 답글이 달림. 리뷰 작성자가 비회원·탈퇴한 회원이면 알리지 않는다. */
	public void reviewReply(WebService service, Long reviewId, User reviewAuthor, User replier) {
		if (reviewAuthor == null || same(reviewAuthor, replier)) {
			return;
		}
		em.persist(Notification.reviewReply(reviewAuthor, replier, service.getId(), reviewId, null));
	}

	/** 서비스가 임시 비공개되거나 해제·최종 비공개될 때 등록자와 팀원에게 알린다. */
	public void serviceModerated(NotificationType type, long serviceId, String reason) {
		WebService service = em.find(WebService.class, serviceId);
		if (service == null) {
			return;
		}
		for (User maker : makers(service)) {
			em.persist(Notification.serviceModeration(type, maker, serviceId, reason));
		}
	}

	/** 리뷰·제작자 답글·댓글·프로필이 임시 비공개될 때 작성자에게 알린다. 작성자가 탈퇴했으면 알리지 않는다. */
	public void contentHidden(UUID authorId, String kind, Long serviceId, Long reviewId, Long commentId) {
		User author = authorId == null ? null : em.find(User.class, authorId);
		if (author != null) {
			em.persist(Notification.contentHidden(author, kind, serviceId, reviewId, commentId));
		}
	}

	/** 팀 프로필이 임시 비공개될 때 팀 소유자 전원에게 알린다. */
	public void teamHidden(long teamId) {
		Object name = em.createNativeQuery("select name from teams where team_id = :t").setParameter("t", teamId)
			.getResultStream().findFirst().orElse(null);
		for (Object id : em.createNativeQuery("select user_id from team_members where team_id = :t and role = 'OWNER'")
			.setParameter("t", teamId).getResultList()) {
			User owner = em.find(User.class, (UUID) id);
			if (owner != null) {
				em.persist(Notification.teamHidden(owner, teamId, name == null ? null : name.toString()));
			}
		}
	}

	/** 모음터가 운영자 조치로 숨겨지거나 해제될 때 개인 소유자 또는 팀 소유자·관리자에게 알린다. */
	public void collectionModerated(NotificationType type, long collectionId, String reason) {
		List<?> recipients = em.createNativeQuery("""
				select c.owner_user_id from collections c where c.collection_id = :c and c.owner_user_id is not null
				union
				select m.user_id from collections c join team_members m on m.team_id = c.owner_team_id
				where c.collection_id = :c and m.role in ('OWNER', 'ADMIN')""")
			.setParameter("c", collectionId)
			.getResultList();
		for (Object id : recipients) {
			User user = em.find(User.class, (UUID) id);
			if (user != null) {
				em.persist(Notification.collectionModeration(type, user, collectionId, reason));
			}
		}
	}

	/** 서비스 등록 제한을 알린다. */
	public void registrationRestricted(User member, String reason) {
		em.persist(Notification.registrationRestricted(member, reason));
	}

	/** 개인 서비스는 소유자, 팀 서비스는 소유 팀의 구성원 전체가 제작자다. */
	private List<User> makers(WebService service) {
		List<User> result = new ArrayList<>();
		if (service.getTeamId() == null) {
			if (service.getOwner() != null) {
				result.add(service.getOwner());
			}
			return result;
		}
		List<?> ids = em.createNativeQuery("select user_id from team_members where team_id = :teamId order by joined_at")
			.setParameter("teamId", service.getTeamId())
			.getResultList();
		for (Object id : ids) {
			User user = em.find(User.class, (UUID) id);
			if (user != null) {
				result.add(user);
			}
		}
		return result;
	}

	private static boolean same(User a, User b) {
		return a != null && b != null && a.getId().equals(b.getId());
	}

}
