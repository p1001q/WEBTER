package com.webter.domain.analytics.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자체 상세 분석(선택) 동의를 회원 단위로 저장한다. 약관 동의 기록(user_consents)에 ANALYTICS_OPTIONAL 문서가 있으면 동의한 것이다.
 * 철회하면 신규 수집이 바로 멈추고(프런트는 응답의 analyticsConsent로 판단) 이 회원에게 연결된 분석 기록은 식별 정보를 지워 익명으로 남긴다.
 * 외부 운영 분석(GA4·Clarity) 동의와는 완전히 별개다.
 */
@Service
@RequiredArgsConstructor
public class AnalyticsConsentService {

	private final JdbcClient jdbc;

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
	}

	/** 동의를 철회한다. 이 회원의 분석 기록에서 회원·방문자 식별값을 지운다. */
	@Transactional
	public void revoke(UUID userId) {
		jdbc.sql("""
				DELETE FROM user_consents WHERE user_id = :u AND policy_document_id IN
				  (SELECT policy_document_id FROM policy_documents WHERE document_type = 'ANALYTICS_OPTIONAL')""")
			.param("u", userId)
			.update();
		jdbc.sql("UPDATE analytics_events SET user_id = NULL, visitor_key = NULL WHERE user_id = :u").param("u", userId).update();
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

}
