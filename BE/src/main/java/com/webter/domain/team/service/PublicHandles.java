package com.webter.domain.team.service;

import com.webter.domain.user.validation.PublicIdPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 회원 아이디와 팀 공개 아이디가 함께 쓰는 이름공간(public_handles)의 사용 여부 확인 */
@Component
@RequiredArgsConstructor
public class PublicHandles {

	/** DB가 같은 이름공간에서 중복을 거절할 때 제약 이름에 들어 있는 문자열 */
	public static final String DUPLICATE_MARKER = "public_handles";

	private final JdbcClient jdbc;

	public boolean isTaken(String handle) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM public_handles WHERE handle = :h)")
			.param("h", PublicIdPolicy.normalize(handle))
			.query(Boolean.class)
			.single();
	}

	/** DB 제약 위반이 공개 아이디 중복 때문인지 */
	public static boolean isDuplicateViolation(Throwable error) {
		for (Throwable t = error; t != null; t = t.getCause()) {
			String message = String.valueOf(t.getMessage());
			if (message.contains(DUPLICATE_MARKER) || message.contains("ux_teams_public_id")
					|| message.contains("ux_users_username_ci")) {
				return true;
			}
		}
		return false;
	}

}
