package com.webter.domain.analytics.service;

import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 선택 동의 기반 상세 분석을 이 요청에서 수집·연결해도 되는지 서버가 판단한다. 공식 업무 이벤트(VIEW/LAUNCH, 반응)는
 * 이 판단과 무관하게 항상 기록되고, 이 판단은 분석 세션 연결과 상세 분석 원본 저장에만 쓴다.
 * 판단 근거: 수집 기능 켜짐, 요청의 명시 동의, 회원의 서버 측 철회 상태, 철회된 세션, 세션이 다른 회원(또는 로그아웃 뒤 비회원)과 묶여 있는지 여부.
 * 비회원의 동의는 서버에 저장되지 않으므로 요청의 명시 동의만 확인할 수 있다.
 */
@Component
@RequiredArgsConstructor
public class AnalyticsConsentGate {

	public enum Verdict {
		OK("ok"), DISABLED("disabled"), NO_CONSENT("no_consent"), INVALID("invalid"), CONSENT_REVOKED("consent_revoked"),
		SESSION_REVOKED("session_revoked"), SESSION_CONFLICT("session_conflict");

		private final String code;

		Verdict(String code) {
			this.code = code;
		}

		public String code() {
			return code;
		}
	}

	static final Pattern UUID_FORMAT = Pattern
		.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

	private final JdbcClient jdbc;
	@Value("${app.analytics.enabled:false}")
	private boolean enabled;

	public static boolean uuid(String value) {
		return value != null && UUID_FORMAT.matcher(value).matches();
	}

	public Verdict check(UUID viewer, String sessionId, boolean explicitConsent) {
		if (!enabled) {
			return Verdict.DISABLED;
		}
		if (!uuid(sessionId)) {
			return Verdict.INVALID;
		}
		if (!explicitConsent) {
			return Verdict.NO_CONSENT;
		}
		if (viewer != null && revoked(viewer)) {
			return Verdict.CONSENT_REVOKED;
		}
		boolean tombstoned = jdbc.sql("SELECT EXISTS (SELECT 1 FROM analytics_revoked_sessions WHERE session_id = :s)")
			.param("s", sessionId)
			.query(Boolean.class)
			.single();
		if (tombstoned) {
			return Verdict.SESSION_REVOKED;
		}
		// 한 세션은 한 회원(또는 로그인 전 비회원 단계)만 쓴다. 계정 전환·로그아웃 뒤에는 새 세션이어야 한다.
		var bound = jdbc.sql("""
				SELECT DISTINCT user_id FROM (
				  SELECT user_id FROM analytics_events WHERE session_id = :s AND user_id IS NOT NULL
				  UNION ALL SELECT user_id FROM service_event_contexts WHERE session_id = :s AND user_id IS NOT NULL
				  UNION ALL SELECT user_id FROM reaction_events WHERE analytics_session_id = :s AND user_id IS NOT NULL) x""")
			.param("s", sessionId)
			.query(UUID.class)
			.list();
		if (bound.size() > 1 || (bound.size() == 1 && !bound.get(0).equals(viewer))) {
			return Verdict.SESSION_CONFLICT;
		}
		return Verdict.OK;
	}

	/** 마지막 동의 이력이 철회이면 true. 이력이 없으면 철회가 아니다. */
	public boolean revoked(UUID user) {
		return jdbc.sql("""
				SELECT coalesce((SELECT action = 'REVOKE' FROM analytics_consent_log WHERE user_id = :u
				                 ORDER BY log_id DESC LIMIT 1), FALSE)""")
			.param("u", user)
			.query(Boolean.class)
			.single();
	}

}
