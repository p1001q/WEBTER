package com.webter.domain.community.service;

import com.webter.domain.community.exception.CommunityErrorCode;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 소통터·문의의 쓰기 주체 검사. 제재(정지) 계정은 새로 쓸 수 없고, 운영진 여부는 항상 DB의 현재 값으로 본다. */
@Component
@RequiredArgsConstructor
public class CommunityMembers {

	private final JdbcClient jdbc;

	public record Member(UUID id, String accountStatus, boolean admin) {

		public boolean suspended() {
			return "SUSPENDED".equals(accountStatus);
		}

	}

	/** 가입을 마친 회원을 읽는다. 없으면 401. */
	public Member find(UUID id) {
		if (id == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		return jdbc.sql("SELECT user_id, account_status, role FROM users WHERE user_id = :u")
			.param("u", id)
			.query((rs, i) -> new Member(rs.getObject(1, UUID.class), rs.getString(2), "ADMIN".equals(rs.getString(3))))
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
	}

	/** 정지 여부와 무관하게 회원 행을 잠그고 읽는다(제재 회원의 이의 제기 경로에서 쓴다). */
	public Member lockAny(UUID id) {
		if (id == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		return jdbc.sql("SELECT user_id, account_status, role FROM users WHERE user_id = :u FOR NO KEY UPDATE")
			.param("u", id)
			.query((rs, i) -> new Member(rs.getObject(1, UUID.class), rs.getString(2), "ADMIN".equals(rs.getString(3))))
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
	}

	/** 쓸 수 있는 회원(정지 아님). 회원 행을 잠가 한도 판정을 직렬화한다. */
	public Member requireWriterLocked(UUID id) {
		if (id == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		Member member = jdbc
			.sql("SELECT user_id, account_status, role FROM users WHERE user_id = :u FOR NO KEY UPDATE")
			.param("u", id)
			.query((rs, i) -> new Member(rs.getObject(1, UUID.class), rs.getString(2), "ADMIN".equals(rs.getString(3))))
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
		if (member.suspended()) {
			throw new BusinessException(CommunityErrorCode.RESTRICTED);
		}
		return member;
	}

	public Member requireWriter(UUID id) {
		Member member = find(id);
		if (member.suspended()) {
			throw new BusinessException(CommunityErrorCode.RESTRICTED);
		}
		return member;
	}

	/** 운영진(정지 아님)만 통과한다. */
	public Member requireAdmin(UUID id) {
		if (id == null) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		Member member = jdbc.sql("SELECT user_id, account_status, role FROM users WHERE user_id = :u")
			.param("u", id)
			.query((rs, i) -> new Member(rs.getObject(1, UUID.class), rs.getString(2), "ADMIN".equals(rs.getString(3))))
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.FORBIDDEN));
		if (!member.admin() || member.suspended()) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		return member;
	}

}
