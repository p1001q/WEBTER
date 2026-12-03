package com.webter.domain.community.service;

import com.webter.domain.community.exception.CommunityErrorCode;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.webter.global.exception.BusinessException;

/**
 * 사용자 게시판의 관련 서비스 첨부(정책 Q132~134 폐기 후 구조·Q354). 기존 서비스 ID를 참조하고, 모든 로그인 회원이 작성자 승인 없이
 * 회원당 글별 최대 3개까지 붙인다. 같은 글에 같은 서비스는 한 번만 붙는다. 제거는 연결만 지운다 — 원 서비스의 삭제·숨김·제재로
 * 번지지 않는다. 제거 권한은 첨부자·글 작성자·운영진이며, 첨부된 서비스의 제작자는 직접 붙인 것이 아니면 제거할 수 없다(신고만 가능).
 */
@Service
@RequiredArgsConstructor
public class CommunityAttachmentService {

	public static final int PER_MEMBER_LIMIT = 3;

	private final JdbcClient jdbc;

	private final CommunityMembers members;

	private final CommunityPostService posts;

	/** 서비스를 붙인다. 글 행을 잠가 회원별 개수와 중복 판정을 직렬화한다. 공개 상태가 아닌 서비스는 붙일 수 없다. */
	@Transactional
	public void attach(UUID me, long postId, long serviceId) {
		members.requireWriter(me);
		var post = posts.lock(postId);
		CommunityPostService.requirePublic(post);
		if (!"USER".equals(post.board())) {
			throw new BusinessException(CommunityErrorCode.WRONG_BOARD);
		}
		boolean publicService = jdbc
			.sql("SELECT EXISTS (SELECT 1 FROM services WHERE service_id = :s AND visibility_status = 'PUBLIC')")
			.param("s", serviceId)
			.query(Boolean.class)
			.single();
		if (!publicService) {
			throw new BusinessException(CommunityErrorCode.SERVICE_NOT_FOUND);
		}
		long mine = jdbc.sql("SELECT count(*) FROM community_post_services WHERE post_id = :p AND attached_by = :u")
			.param("p", postId)
			.param("u", me)
			.query(Long.class)
			.single();
		if (mine >= PER_MEMBER_LIMIT) {
			throw new BusinessException(CommunityErrorCode.ATTACH_LIMIT);
		}
		int inserted = jdbc.sql("""
				INSERT INTO community_post_services (post_id, service_id, attached_by) VALUES (:p, :s, :u)
				ON CONFLICT (post_id, service_id) DO NOTHING""")
			.param("p", postId)
			.param("s", serviceId)
			.param("u", me)
			.update();
		if (inserted == 0) {
			throw new BusinessException(CommunityErrorCode.ATTACH_DUPLICATE);
		}
	}

	/** 첨부 연결만 제거한다. */
	@Transactional
	public void remove(UUID me, long postId, long attachmentId) {
		var member = members.requireWriter(me);
		var post = posts.lock(postId);
		var row = jdbc.sql("SELECT attached_by FROM community_post_services WHERE attachment_id = :a AND post_id = :p")
			.param("a", attachmentId)
			.param("p", postId)
			.query((rs, i) -> new Object[] { rs.getObject(1, UUID.class) })
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.ATTACHMENT_NOT_FOUND));
		boolean allowed = me.equals(row[0]) || me.equals(post.authorId()) || member.admin();
		if (!allowed) {
			throw new BusinessException(CommunityErrorCode.ATTACHMENT_FORBIDDEN);
		}
		jdbc.sql("DELETE FROM community_post_services WHERE attachment_id = :a").param("a", attachmentId).update();
	}

}
