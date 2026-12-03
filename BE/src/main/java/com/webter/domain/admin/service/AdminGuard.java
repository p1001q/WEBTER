package com.webter.domain.admin.service;

import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 운영진 권한의 단일 검사 지점(정책 Q344~346·Q350). 세션에 실린 권한이나 화면 표시를 믿지 않고 요청마다 DB의 현재 값으로
 * 운영진(ADMIN)이면서 이용 제한(SUSPENDED)이 아닌 계정인지 확인한다. 권한을 회수하면 다음 요청부터 바로 막힌다.
 * 세분화된 역할은 없다(슈퍼관리자·상담원 구분 없음).
 */
@Component
@RequiredArgsConstructor
public class AdminGuard {

	private final JdbcClient jdbc;

	/** 현재 운영진이면 ID를 그대로 돌려주고, 아니면 403이다. */
	public UUID require(UUID id) {
		if (id == null) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		boolean ok = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM users WHERE user_id = :u AND role = 'ADMIN' AND account_status <> 'SUSPENDED')""")
			.param("u", id)
			.query(Boolean.class)
			.single();
		if (!ok) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		return id;
	}

}
