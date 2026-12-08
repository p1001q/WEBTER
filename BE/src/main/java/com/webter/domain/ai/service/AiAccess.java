package com.webter.domain.ai.service;

import com.webter.domain.ai.exception.AiErrorCode;
import com.webter.global.exception.BusinessException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Gemini 기반 기능(AUTOFILL·NUBI) 사용 가능 여부. 운영진이 정하는 마스터 스위치(기본 꺼짐)와 허용 계정 모드로 정한다.
 * 스위치가 꺼져 있으면 아무도 쓸 수 없고, 켜져 있고 허용 계정 모드이면 허용 목록의 계정만 쓴다.
 * Launch Check(PageSpeed)처럼 Gemini를 쓰지 않는 기능은 이 검사를 받지 않는다.
 * 공급자를 바꿀 때는 이 정책을 새 공급자 조건에 맞게 조정한다.
 */
@Service
@RequiredArgsConstructor
public class AiAccess {

	private final JdbcClient jdbc;

	public record Settings(boolean enabled, boolean allowlistOnly) {
	}

	public Settings settings() {
		return jdbc.sql("SELECT ai_enabled, allowlist_only FROM ai_settings WHERE settings_id = 1")
			.query((rs, i) -> new Settings(rs.getBoolean(1), rs.getBoolean(2)))
			.single();
	}

	public boolean allowed(UUID userId, AiFeature feature) {
		if (!gated(feature)) return true;
		Settings s = settings();
		if (!s.enabled()) return false;
		if (!s.allowlistOnly()) return true;
		return userId != null && jdbc.sql("SELECT EXISTS (SELECT 1 FROM ai_allowed_users WHERE user_id = :u)")
			.param("u", userId)
			.query(Boolean.class)
			.single();
	}

	/** 사용할 수 없으면 오류를 던진다(입력 검사·외부 호출·예약보다 먼저 호출한다). */
	public void require(UUID userId, AiFeature feature) {
		if (!allowed(userId, feature)) {
			throw new BusinessException(AiErrorCode.DISABLED);
		}
	}

	static boolean gated(AiFeature feature) {
		return feature != AiFeature.LAUNCH_CHECK;
	}

}
