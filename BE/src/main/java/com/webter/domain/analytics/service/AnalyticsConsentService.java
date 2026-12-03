package com.webter.domain.analytics.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자체 상세 분석(선택) 동의를 회원 단위로 저장한다. 약관 동의 기록(user_consents)에 ANALYTICS_OPTIONAL 문서가 있으면 동의한 것이다.
 * 동의·철회는 analytics_consent_log에도 남겨, 철회 뒤 늦게 도착하는 요청을 서버가 거부할 수 있게 한다(AnalyticsConsentGate).
 * 철회하면 신규 수집이 바로 멈추고 이 회원에게 연결된 분석 기록(상세 분석 원본, 공식 이벤트 연결, 반응 세션 연결)은
 * 식별 정보를 지우고 세션 id를 무작위로 바꿔 다시 연결할 수 없게 한 채 익명으로 남긴다. 공식 업무 이벤트 자체는 건드리지 않는다.
 * 외부 운영 분석(GA4·Clarity) 동의와는 완전히 별개다.
 */
@Service
@RequiredArgsConstructor
public class AnalyticsConsentService {

	private final JdbcClient jdbc;
	private final AnalyticsConsentGate gate;

	@Transactional(readOnly = true)
	public boolean granted(UUID userId) {
		return jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM user_consents c JOIN policy_documents d ON d.policy_document_id = c.policy_document_id
				               WHERE c.user_id = :u AND d.document_type = 'ANALYTICS_OPTIONAL')""")
			.param("u", userId)
			.query(Boolean.class)
			.single();
	}

	/** 현재 버전의 선택 동의 문서에 동의한 것으로 기록한다. 이미 동의했으면 아무것도 바꾸지 않는다. */
	@Transactional
	public void grant(UUID userId) {
		jdbc.sql("""
				INSERT INTO user_consents (user_id, policy_document_id)
				SELECT :u, policy_document_id FROM policy_documents WHERE document_type = 'ANALYTICS_OPTIONAL'
				ORDER BY policy_document_id DESC LIMIT 1
				ON CONFLICT (user_id, policy_document_id) DO NOTHING""")
			.param("u", userId)
			.update();
		if (gate.revoked(userId) || !hasLog(userId)) {
			jdbc.sql("INSERT INTO analytics_consent_log (user_id, action) VALUES (:u, 'GRANT')").param("u", userId).update();
		}
	}

	/** 동의를 철회한다. 이 회원의 분석 기록에서 회원·방문자 식별값을 지우고 세션 연결을 끊는다. */
	@Transactional
	public void revoke(UUID userId) {
		jdbc.sql("""
				DELETE FROM user_consents WHERE user_id = :u AND policy_document_id IN
				  (SELECT policy_document_id FROM policy_documents WHERE document_type = 'ANALYTICS_OPTIONAL')""")
			.param("u", userId)
			.update();
		if (!gate.revoked(userId)) {
			jdbc.sql("INSERT INTO analytics_consent_log (user_id, action) VALUES (:u, 'REVOKE')").param("u", userId).update();
		}
		anonymize(userId);
	}

	/** 회원의 분석 기록을 익명화한다(철회·탈퇴 공통). 이전 세션 id는 철회 목록에 올려 늦게 온 요청을 거부한다. */
	@Transactional
	public void anonymize(UUID userId) {
		jdbc.sql("""
				INSERT INTO analytics_revoked_sessions (session_id)
				SELECT session_id FROM analytics_events WHERE user_id = :u
				UNION SELECT session_id FROM service_event_contexts WHERE user_id = :u
				UNION SELECT analytics_session_id FROM reaction_events WHERE user_id = :u AND analytics_session_id IS NOT NULL
				ON CONFLICT (session_id) DO UPDATE SET revoked_at = now()""")
			.param("u", userId)
			.update();
		// 같은 세션 id를 쓰던 기록은 하나의 무작위 값으로 함께 바꿔 세션 안의 집계는 유지하되 이전 세션과는 연결할 수 없게 한다
		var sessions = jdbc.sql("""
				SELECT session_id FROM analytics_events WHERE user_id = :u
				UNION SELECT session_id FROM service_event_contexts WHERE user_id = :u""")
			.param("u", userId)
			.query(String.class)
			.list();
		if (!sessions.isEmpty()) {
			String salt = UUID.randomUUID().toString();
			for (String table : new String[] { "analytics_events", "service_event_contexts" }) {
				jdbc.sql("UPDATE " + table + " SET session_id = md5(session_id || :salt)::uuid::text WHERE session_id IN (:sessions)")
					.param("salt", salt)
					.param("sessions", sessions)
					.update();
			}
		}
		jdbc.sql("""
				UPDATE reaction_events SET analytics_session_id = NULL, session_entry_source = NULL, previous_source = NULL,
				  first_campaign_id = NULL, first_campaign_path = NULL, last_campaign_id = NULL, last_campaign_path = NULL
				WHERE user_id = :u AND analytics_session_id IS NOT NULL""")
			.param("u", userId)
			.update();
		jdbc.sql("UPDATE analytics_events SET user_id = NULL, visitor_key = NULL WHERE user_id = :u").param("u", userId).update();
		jdbc.sql("UPDATE service_event_contexts SET user_id = NULL, visitor_key = NULL WHERE user_id = :u")
			.param("u", userId)
			.update();
	}

	@Transactional
	public void set(UUID userId, boolean granted) {
		if (granted) {
			grant(userId);
		}
		else {
			revoke(userId);
		}
	}

	private boolean hasLog(UUID userId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM analytics_consent_log WHERE user_id = :u)")
			.param("u", userId)
			.query(Boolean.class)
			.single();
	}

}
