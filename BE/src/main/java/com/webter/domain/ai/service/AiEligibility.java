package com.webter.domain.ai.service;

import com.webter.domain.ai.exception.AiErrorCode;
import com.webter.domain.webservice.exception.ServiceErrorCode;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 등록 도우미(자동 채우기·Launch Check)를 쓸 수 있는 제작자인지 확인한다. 서비스 등록 권한이 있는 회원(제한 없는 활성 계정)이어야 하고,
 * 기존 서비스를 수정하는 화면이면 그 서비스의 관리 권한(개인 등록자, 팀 구성원, 운영진)도 필요하다. 권한이 없으면 서비스 존재 여부를 알리지 않는다.
 */
@Component
@RequiredArgsConstructor
public class AiEligibility {

	private final JdbcClient jdbc;

	public void requireRegistrant(UUID userId, Long serviceId) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		var row = jdbc.sql("SELECT account_status, role FROM users WHERE user_id = :u")
			.param("u", userId)
			.query((rs, i) -> new String[] { rs.getString(1), rs.getString(2) })
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
		if (!"ACTIVE".equals(row[0])) {
			throw new BusinessException(ServiceErrorCode.REGISTRATION_RESTRICTED);
		}
		if (serviceId == null || "ADMIN".equals(row[1])) {
			return;
		}
		boolean manages = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM services s WHERE s.service_id = :id AND (
				  (s.team_id IS NULL AND s.owner_id = :u)
				  OR (s.team_id IS NOT NULL AND EXISTS (SELECT 1 FROM team_members tm WHERE tm.team_id = s.team_id AND tm.user_id = :u))))""")
			.param("id", serviceId)
			.param("u", userId)
			.query(Boolean.class)
			.single();
		if (!manages) {
			throw new BusinessException(AiErrorCode.NOT_MANAGER);
		}
	}

}
