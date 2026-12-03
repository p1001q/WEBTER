package com.webter.domain.community.service;

import com.webter.domain.community.dto.CommunityView.Launch;
import com.webter.domain.community.dto.CommunityView.LaunchPreview;
import com.webter.domain.community.dto.CommunityView.LaunchResult;
import com.webter.domain.community.dto.CommunityView.LaunchTarget;
import com.webter.domain.community.exception.CommunityErrorCode;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.global.exception.BusinessException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 개발자 게시판 수동 출시 알림(정책 Q150~163 대체안). 작성자가 직접 한 번 보낸다. 자동 발송·자동 신청은 없다.
 *
 * <ul>
 * <li>출시 서비스는 보내는 시점에 본인이 관리 권한(개인 소유자 또는 소유 팀 구성원)을 가진 공개·운영 중 서비스여야 한다.</li>
 * <li>수신자는 글에 신청한 회원 중 지금 정지 상태가 아니고 출시 알림 수신 설정을 끄지 않은 회원이다. 발송 전 수신 인원을
 * 안내하고, 요청이 확인한 인원과 다르면 거절해 다시 확인하게 한다.</li>
 * <li>글당 1회. 같은 서비스·메시지로 다시 요청하면(응답을 못 받은 재시도) 같은 발송으로 보고 알림을 중복 없이 다시 시도한다.
 * 다른 서비스나 메시지는 거절한다. 발송 기록·알림은 한 트랜잭션이라 중간에 실패하면 모두 되돌려진다.</li>
 * <li>발송하면 새 신청은 닫히고 글에 출시 서비스 카드가 표시된다. 투표 결과는 그대로다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class CommunityLaunchService {

	private final JdbcClient jdbc;

	private final CommunityMembers members;

	private final CommunityPostService posts;

	private final NotificationDispatcher dispatcher;

	/** 내가 관리하는 공개·운영 중 서비스(출시 서비스 후보). */
	@Transactional(readOnly = true)
	public List<LaunchTarget> targets(UUID me) {
		members.requireWriter(me);
		return jdbc.sql("""
				SELECT s.service_id, s.name, s.icon_url FROM services s
				WHERE s.visibility_status = 'PUBLIC' AND s.availability_status = 'AVAILABLE'
				  AND ((s.team_id IS NULL AND s.owner_id = :u)
				    OR (s.team_id IS NOT NULL AND EXISTS (
				          SELECT 1 FROM team_members m WHERE m.team_id = s.team_id AND m.user_id = :u)))
				ORDER BY s.created_at DESC, s.service_id DESC LIMIT 100""")
			.param("u", me)
			.query((rs, i) -> new LaunchTarget(rs.getString(1), rs.getString(2), rs.getString(3)))
			.list();
	}

	@Transactional
	public LaunchPreview preview(UUID me, long postId) {
		members.requireWriter(me);
		var post = posts.lockShared(postId);
		requireOwnLaunchPost(post, me);
		return new LaunchPreview(recipients(postId, post.authorId()).size(), launched(postId));
	}

	@Transactional
	public LaunchResult send(UUID me, long postId, long serviceId, String message, long expected) {
		members.requireWriter(me);
		var post = posts.lock(postId);
		requireOwnLaunchPost(post, me);
		String text = message == null || message.isBlank() ? null : message.strip();
		if (text != null && text.codePointCount(0, text.length()) > 200) {
			throw new BusinessException(com.webter.global.exception.CommonErrorCode.INVALID_INPUT_VALUE);
		}
		var existing = jdbc.sql("SELECT service_id, message, recipient_count FROM community_launches WHERE post_id = :p")
			.param("p", postId)
			.query((rs, i) -> new Object[] { rs.getObject(1, Long.class), rs.getString(2), rs.getInt(3) })
			.optional();
		boolean retry = existing.isPresent();
		if (retry) {
			Object[] row = existing.get();
			boolean sameLogicalSend = Long.valueOf(serviceId).equals(row[0]) && java.util.Objects.equals(text, row[1]);
			if (!sameLogicalSend) {
				throw new BusinessException(CommunityErrorCode.LAUNCH_ALREADY_SENT);
			}
		}
		else if (!manageablePublicService(me, serviceId)) {
			throw new BusinessException(CommunityErrorCode.INVALID_LAUNCH_SERVICE);
		}
		List<UUID> recipients = recipients(postId, post.authorId());
		if (!retry && recipients.size() != expected) {
			throw new BusinessException(CommunityErrorCode.LAUNCH_RECIPIENTS_CHANGED);
		}
		if (!retry) {
			jdbc.sql("""
					INSERT INTO community_launches (post_id, service_id, message, recipient_count, sent_by)
					VALUES (:p, :s, :m, :n, :u)""")
				.param("p", postId)
				.param("s", serviceId)
				.param("m", text)
				.param("n", recipients.size())
				.param("u", me)
				.update();
			// 출시 당시 집계(투표·출시 알림 신청·공개 의견)를 발송 기록과 같은 트랜잭션에서 한 번만 남긴다. 재시도에서는 만들지 않으며,
			// 이 기능 이전의 발송 기록에는 만들지 않는다(현재 집계로 과거를 꾸미지 않는다). 개인별 선택·신청자는 저장하지 않는다.
			jdbc.sql("""
					INSERT INTO community_launch_snapshots (post_id, voter_count, yes_count, conditional_count, no_count,
					  subscriber_count, opinion_count)
					SELECT :p, count(*), count(*) FILTER (WHERE choice = 'YES'), count(*) FILTER (WHERE choice = 'CONDITIONAL'),
					  count(*) FILTER (WHERE choice = 'NO'),
					  (SELECT count(*) FROM community_launch_subscriptions WHERE post_id = :p),
					  (SELECT count(*) FROM community_opinions WHERE post_id = :p AND visibility_status = 'PUBLIC')
					FROM community_votes WHERE post_id = :p
					ON CONFLICT (post_id) DO NOTHING""")
				.param("p", postId)
				.update();
		}
		// 같은 글의 알림은 수신자마다 한 번만 저장된다(재시도해도 중복되지 않는다)
		int delivered = dispatcher.dispatch(Event.of(NotificationType.COMMUNITY_LAUNCH, "post:" + postId + ":launch")
			.actor(me)
			.service(serviceId)
			.target("POST", postId, post.title())
			.reason(text), recipients);
		long total = retry ? ((Number) existing.get()[2]).longValue() : recipients.size();
		Launch launch = posts.launch(postId);
		return new LaunchResult(total, delivered, launch);
	}

	private void requireOwnLaunchPost(CommunityPostService.PostRow post, UUID me) {
		CommunityPostService.requirePublic(post);
		if (!"DEVELOPER".equals(post.board())) {
			throw new BusinessException(CommunityErrorCode.WRONG_BOARD);
		}
		if (!me.equals(post.authorId())) {
			throw new BusinessException(CommunityErrorCode.NOT_AUTHOR);
		}
	}

	private boolean launched(long postId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM community_launches WHERE post_id = :p)")
			.param("p", postId)
			.query(Boolean.class)
			.single();
	}

	private boolean manageablePublicService(UUID me, long serviceId) {
		return jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM services s
				WHERE s.service_id = :s AND s.visibility_status = 'PUBLIC' AND s.availability_status = 'AVAILABLE'
				  AND ((s.team_id IS NULL AND s.owner_id = :u)
				    OR (s.team_id IS NOT NULL AND EXISTS (
				          SELECT 1 FROM team_members m WHERE m.team_id = s.team_id AND m.user_id = :u))))""")
			.param("s", serviceId)
			.param("u", me)
			.query(Boolean.class)
			.single();
	}

	/** 지금 알림을 받을 수 있는 신청자(정지 아님, 출시 알림 수신 설정을 끄지 않음, 작성자 제외). */
	private List<UUID> recipients(long postId, UUID author) {
		return jdbc.sql("""
				SELECT s.user_id FROM community_launch_subscriptions s JOIN users u ON u.user_id = s.user_id
				WHERE s.post_id = :p AND u.user_id <> :a AND u.account_status <> 'SUSPENDED'
				  AND NOT EXISTS (SELECT 1 FROM notification_preferences np WHERE np.user_id = u.user_id
				                  AND np.notification_type = 'COMMUNITY_LAUNCH' AND NOT np.enabled)
				ORDER BY s.created_at, s.user_id""")
			.param("p", postId)
			.param("a", author)
			.query((rs, i) -> rs.getObject(1, UUID.class))
			.list();
	}

}
