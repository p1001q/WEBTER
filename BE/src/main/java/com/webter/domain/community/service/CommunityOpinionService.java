package com.webter.domain.community.service;

import com.webter.domain.community.dto.CommunityView.Author;
import com.webter.domain.community.dto.CommunityView.MyOpinionItem;
import com.webter.domain.community.dto.CommunityView.Opinion;
import com.webter.domain.community.dto.CommunityView.ServiceCard;
import com.webter.domain.community.exception.CommunityErrorCode;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.domain.reaction.dto.CursorPage;
import com.webter.domain.reaction.dto.CursorPage.Position;
import com.webter.global.exception.BusinessException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 의견 포스트잇(정책 Q186~191 변경안·Q353). 회원당 글별 1개, 최대 300자, 본인 수정·삭제, 최신순. 답글·멘션·좋아요는 없다.
 * 운영진이 강제로 껐으면 새 의견과 수정은 막고, 기존 의견의 열람과 본인 삭제는 유지한다.
 * 운영진 강제 비활성화는 작성자 설정보다 우선하고, 소통터 전체 차단도 같은 효과다.
 */
@Service
@RequiredArgsConstructor
public class CommunityOpinionService {

	private final JdbcClient jdbc;

	private final CommunityMembers members;

	private final CommunityPostService posts;

	private final NotificationDispatcher dispatcher;

	@Transactional(readOnly = true)
	public CursorPage<Opinion> list(UUID viewer, long postId, String cursor, int limit) {
		CursorPage.checkLimit(limit);
		visiblePost(viewer, postId);
		String scope = "community-opinion:" + postId;
		Position after = Position.decode(cursor, scope);
		List<Opinion> rows = jdbc.sql("""
				SELECT o.opinion_id, o.content, o.created_at, o.author_id, u.username, u.nickname, u.avatar_url,
				       u.visibility_status AS vis, s.service_id, s.name AS s_name, s.tagline AS s_tagline, s.icon_url AS s_icon
				FROM community_opinions o JOIN users u ON u.user_id = o.author_id
				LEFT JOIN services s ON s.service_id = o.service_id AND s.visibility_status = 'PUBLIC'
				WHERE o.post_id = :p AND o.visibility_status = 'PUBLIC'
				  AND (o.created_at < :date OR (o.created_at = :date AND o.opinion_id < :id))
				ORDER BY o.created_at DESC, o.opinion_id DESC LIMIT :n""")
			.param("p", postId)
			.param("date", Timestamp.from(after == null ? Instant.parse("9999-12-31T23:59:59Z") : after.date()))
			.param("id", after == null ? Long.MAX_VALUE : after.id())
			.param("n", limit + 1)
			.query((rs, i) -> {
				boolean moderated = !"PUBLIC".equals(rs.getString("vis"));
				UUID authorId = rs.getObject("author_id", UUID.class);
				return new Opinion(rs.getString("opinion_id"), rs.getString("content"),
						new Author(authorId.toString(), moderated ? null : rs.getString("username"),
								moderated ? "비공개 닉네임" : rs.getString("nickname"),
								moderated ? null : rs.getString("avatar_url"), moderated),
						rs.getTimestamp("created_at").toInstant(), authorId.equals(viewer),
						rs.getString("service_id") == null ? null
								: new ServiceCard(rs.getString("service_id"), rs.getString("s_name"),
										rs.getString("s_tagline"), rs.getString("s_icon")));
			})
			.list();
		List<Opinion> shown = rows.subList(0, Math.min(rows.size(), limit));
		String next = rows.size() > limit
				? new Position(shown.getLast().createdAt(), Long.parseLong(shown.getLast().id()), 0).encode(scope) : null;
		return new CursorPage<>(shown, next);
	}

	/** 내 의견을 남기거나 고친다. 처음 남길 때만 글 작성자에게 알린다. */
	@Transactional
	public Opinion save(UUID me, long postId, String content, Long serviceId) {
		members.requireWriter(me);
		var post = posts.lockShared(postId);
		String text = content.strip();
		if (text.isEmpty() || text.codePointCount(0, text.length()) > 300) {
			throw new BusinessException(com.webter.global.exception.CommonErrorCode.INVALID_INPUT_VALUE);
		}
		boolean globalOff = jdbc.sql("SELECT opinions_disabled FROM community_settings WHERE settings_id = 1")
			.query(Boolean.class)
			.single();
		if (post.forceDisabled() || globalOff) {
			throw new BusinessException(CommunityErrorCode.OPINION_DISABLED);
		}
		// 첨부할 서비스는 공개 서비스만 쓸 수 있다
		ServiceCard attached = null;
		if (serviceId != null) {
			attached = jdbc.sql("SELECT service_id, name, tagline, icon_url FROM services WHERE service_id = :s AND visibility_status = 'PUBLIC'")
				.param("s", serviceId)
				.query((rs, i) -> new ServiceCard(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
				.optional()
				.orElseThrow(() -> new BusinessException(com.webter.global.exception.CommonErrorCode.INVALID_INPUT_VALUE));
		}
		var saved = jdbc.sql("""
				INSERT INTO community_opinions (post_id, author_id, content, service_id) VALUES (:p, :u, :c, :sv)
				ON CONFLICT (post_id, author_id)
				DO UPDATE SET content = EXCLUDED.content, service_id = EXCLUDED.service_id, updated_at = now()
				WHERE community_opinions.visibility_status = 'PUBLIC'
				RETURNING opinion_id, (xmax = 0) AS inserted, created_at""")
			.param("p", postId)
			.param("u", me)
			.param("c", text)
			.param("sv", serviceId)
			.query((rs, i) -> new Object[] { rs.getLong(1), rs.getBoolean(2), rs.getTimestamp(3).toInstant() })
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.OPINION_MODERATED));
		long opinionId = (long) saved[0];
		if ((boolean) saved[1]) {
			// 글 작성자에게 선택형 알림(설정을 끈 작성자·본인 의견은 디스패처가 거른다)
			dispatcher.dispatch(Event.of(NotificationType.POST_NEW_OPINION, "post:" + postId + ":opinion:" + opinionId)
				.actor(me)
				.target("POST", postId, post.title()), post.authorId());
		}
		var user = jdbc.sql("SELECT username, nickname, avatar_url, visibility_status FROM users WHERE user_id = :u")
			.param("u", me)
			.query((rs, i) -> new Author(me.toString(),
					"PUBLIC".equals(rs.getString(4)) ? rs.getString(1) : null,
					"PUBLIC".equals(rs.getString(4)) ? rs.getString(2) : "비공개 닉네임",
					"PUBLIC".equals(rs.getString(4)) ? rs.getString(3) : null, !"PUBLIC".equals(rs.getString(4))))
			.single();
		return new Opinion(String.valueOf(opinionId), text, user, (Instant) saved[2], true, attached);
	}

	/** 내가 쓴 의견(최신순, 100개). 공개된 의견만, 글이 공개이거나 내 글일 때만 글 정보와 함께 돌려준다. */
	@Transactional(readOnly = true)
	public List<MyOpinionItem> mine(UUID me) {
		members.find(me);
		return jdbc.sql("""
				SELECT o.opinion_id, o.content, o.created_at, p.post_id, p.title, p.board,
				       s.service_id, s.name AS s_name, s.tagline AS s_tagline, s.icon_url AS s_icon
				FROM community_opinions o
				JOIN community_posts p ON p.post_id = o.post_id
				LEFT JOIN services s ON s.service_id = o.service_id AND s.visibility_status = 'PUBLIC'
				WHERE o.author_id = :u AND o.visibility_status = 'PUBLIC'
				  AND (p.visibility_status = 'PUBLIC' OR p.author_id = :u)
				ORDER BY o.created_at DESC, o.opinion_id DESC LIMIT 100""")
			.param("u", me)
			.query((rs, i) -> new MyOpinionItem(rs.getString("opinion_id"), rs.getString("content"),
					rs.getTimestamp("created_at").toInstant(),
					rs.getString("service_id") == null ? null
							: new ServiceCard(rs.getString("service_id"), rs.getString("s_name"), rs.getString("s_tagline"),
									rs.getString("s_icon")),
					rs.getString("post_id"), rs.getString("title"), rs.getString("board")))
			.list();
	}

	/** 내 의견을 지운다. 의견 받기가 꺼져 있어도 삭제는 막지 않는다. 운영 검토로 숨겨진 의견은 지울 수 없다(재작성 회피 방지). */
	@Transactional
	public void deleteMine(UUID me, long postId) {
		members.requireWriter(me);
		posts.lockShared(postId);
		String visibility = jdbc.sql("SELECT visibility_status FROM community_opinions WHERE post_id = :p AND author_id = :u")
			.param("p", postId)
			.param("u", me)
			.query(String.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.OPINION_NOT_FOUND));
		if (!"PUBLIC".equals(visibility)) {
			throw new BusinessException(CommunityErrorCode.OPINION_MODERATED);
		}
		jdbc.sql("DELETE FROM community_opinions WHERE post_id = :p AND author_id = :u")
			.param("p", postId)
			.param("u", me)
			.update();
	}

	private void visiblePost(UUID viewer, long postId) {
		var row = jdbc.sql("SELECT visibility_status, author_id FROM community_posts WHERE post_id = :p")
			.param("p", postId)
			.query((rs, i) -> new Object[] { rs.getString(1), rs.getObject(2, UUID.class) })
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.POST_NOT_FOUND));
		if (!"PUBLIC".equals(row[0]) && !(viewer != null && viewer.equals(row[1]))) {
			throw new BusinessException(CommunityErrorCode.POST_NOT_FOUND);
		}
	}

}
