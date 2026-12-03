package com.webter.global.security;

import com.webter.domain.user.entity.UserRole;
import java.util.UUID;
import org.springframework.security.core.Authentication;

/** 인증 정보에서 조회하는 회원의 ID와 운영진 여부를 읽는다. 비로그인이면 ID는 null이다. */
public final class CurrentViewer {

	private CurrentViewer() {
	}

	public static UUID id(Authentication authentication) {
		return authentication != null && authentication.getPrincipal() instanceof SessionPrincipal.Member member
				? member.userId() : null;
	}

	public static boolean admin(Authentication authentication) {
		return id(authentication) != null && authentication.getAuthorities()
			.stream()
			.anyMatch(a -> a.getAuthority().equals("ROLE_" + UserRole.ADMIN.name()));
	}

	/** 쓰기 요청은 가입을 완료한 회원만 보낸다(SecurityConfig). 그래도 확인해 둔다. */
	public static UUID require(Authentication authentication) {
		UUID id = id(authentication);
		if (id == null) {
			throw new com.webter.global.exception.BusinessException(com.webter.global.exception.CommonErrorCode.UNAUTHORIZED);
		}
		return id;
	}

}
