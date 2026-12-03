package com.webter.domain.analytics.service;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 반응(저장·추천·리뷰) 요청을 분석 세션과 연결한다(AUD-03). 선택 동의한 브라우저가 보낸 X-Analytics-Session 헤더를
 * 서버가 동의·세션 검증한 경우에만 현재 트랜잭션에 묶고, 반응 이력 트리거(reaction_events)가 같은 세션의 캠페인 유입을 읽어 귀속한다.
 * 업무 쓰기 트랜잭션 안에서, 반응을 쓰기 전에 호출해야 한다. 검증에 실패하거나 헤더가 없으면 아무것도 하지 않아 반응 처리에 영향이 없다.
 */
@Component
@RequiredArgsConstructor
public class AnalyticsSessionBinder {

	public static final String HEADER = "X-Analytics-Session";

	private final AnalyticsConsentGate gate;
	private final JdbcClient jdbc;

	public void bind(UUID viewer) {
		String bound = "";
		if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
			HttpServletRequest request = attributes.getRequest();
			String session = request.getHeader(HEADER);
			if (session != null && gate.check(viewer, session, true) == AnalyticsConsentGate.Verdict.OK) {
				bound = session;
			}
		}
		// 검증 실패나 헤더 없음은 빈 값으로 덮어써, 같은 트랜잭션에 남은 이전 값이 귀속되지 않게 한다
		jdbc.sql("SELECT set_config('webter.analytics_session', :s, true)").param("s", bound).query(String.class).single();
	}

}
