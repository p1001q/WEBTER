package com.webter.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.global.security.SessionPrincipal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

// 분석 수집이 꺼진 기본 상태: 프로필 조회 이벤트는 저장되지 않고 대시보드는 0이 아니라 미수집으로 보인다.
@TestPropertySource(properties = "app.analytics.enabled=false")
class ProfileAnalyticsDisabledTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void profileViewIsNotStoredAndDashboardReportsNotCollected() throws Exception {
		var me = createUser("pad_me");
		var viewer = createUser("pad_viewer");
		var auth = authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(me.getId()), null,
				List.of(new SimpleGrantedAuthority("ROLE_USER"))));
		var viewerAuth = authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(viewer.getId()),
				null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
		String body = "{\"consent\":true,\"visitorKey\":\"22222222-2222-4222-8222-222222222222\","
				+ "\"sessionId\":\"11111111-1111-4111-8111-111111111111\",\"events\":[{\"eventId\":\"" + UUID.randomUUID()
				+ "\",\"type\":\"profile_viewed\",\"targetType\":\"PROFILE\",\"targetId\":\"" + me.getId()
				+ "\",\"entrySource\":\"direct\",\"previousSource\":\"direct\"}]}";
		mvc.perform(post("/api/analytics/events").with(csrf()).with(viewerAuth).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.accepted").value(0))
			.andExpect(jsonPath("$.data.status").value("disabled"));
		assertThat(jdbc.queryForObject("select count(*) from analytics_events where target_type = 'PROFILE'", Long.class)).isZero();

		LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
		mvc.perform(get("/api/creator-analytics/dashboard?scope=profile&from=" + today.minusDays(6) + "&to=" + today).with(auth))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.profile.current.views.status").value("NOT_COLLECTED"))
			.andExpect(jsonPath("$.data.profile.current.views.value").doesNotExist())
			.andExpect(jsonPath("$.data.profile.current.visitors.value").doesNotExist())
			.andExpect(jsonPath("$.data.profile.current.sources.rows.length()").value(0))
			.andExpect(jsonPath("$.data.profile.daily[6].status").value("NOT_COLLECTED"));
	}

}
