package com.webter.domain.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.ai.dto.LaunchCheckDtos.Metric;
import com.webter.domain.ai.dto.LaunchCheckDtos.Result;
import com.webter.domain.ai.dto.LaunchCheckDtos.Scores;
import com.webter.domain.ai.provider.AiProviderException;
import com.webter.domain.ai.service.PageSpeedClient;
import com.webter.domain.user.entity.User;
import com.webter.domain.webservice.service.UrlProbe;
import com.webter.domain.webservice.service.WebRiskClient;
import com.webter.global.security.SessionPrincipal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// Launch Check: 권한, 입력 검증 미차감, 24시간 캐시(조회 미차감·강제 재검사 차감), 실패 미차감과 재시도, 하루 5회. 외부 PSI는 대체한다.
@org.springframework.boot.test.context.SpringBootTest(properties = "app.ai.max-calls-per-minute=1000")
class LaunchCheckApiTests extends DomainFixtureTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;

	@MockitoBean PageSpeedClient pageSpeed;
	@MockitoBean UrlProbe probe;
	@MockitoBean WebRiskClient webRisk;

	User maker;
	User other;

	static Result result(String url, String device) {
		return new Result(url, device, "2026-12-09T01:00:00.000Z", "13.0.0", "MOBILE".equals(device) ? "mobile" : "desktop",
				"UA", new Scores(91, 85, 100, 78), List.of(new Metric("first-contentful-paint", "FCP", "1.2 s", 95)), List.of(),
				"https://pagespeed.web.dev/analysis?url=x", "Google PageSpeed Insights (Lighthouse)", false, null);
	}

	@BeforeEach
	void setUp() throws Exception {
		maker = createUser("lc_maker");
		other = createUser("lc_other");
		em.flush();
		jdbc.update("update ai_settings set launch_check_daily_limit = 5");
		when(probe.isReachable(anyString())).thenReturn(true);
		when(webRisk.check(anyString())).thenAnswer(inv -> new WebRiskClient.Result(false, java.time.Instant.now().plusSeconds(600)));
		when(pageSpeed.available()).thenReturn(true);
		when(pageSpeed.run(anyString(), anyString())).thenAnswer(inv -> result(inv.getArgument(0), inv.getArgument(1)));
	}

	RequestPostProcessor as(User user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()), null,
				List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	ResultActions run(User user, String url, String device, boolean force, Long serviceId) throws Exception {
		String body = "{\"url\":\"%s\",\"device\":\"%s\",\"force\":%s%s}".formatted(url, device, force,
				serviceId == null ? "" : ",\"serviceId\":" + serviceId);
		return mvc.perform(post("/api/ai/launch-check").with(as(user)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	int used(User user) {
		return jdbc.query("select used from ai_daily_usage where user_id = ? and feature = 'LAUNCH_CHECK'", rs -> rs.next() ? rs.getInt(1) : 0, user.getId());
	}

	@Test
	void requiresLoginAndValidatesInputWithoutUsingTheCount() throws Exception {
		mvc.perform(post("/api/ai/launch-check").with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"url\":\"https://a.example.test\",\"device\":\"MOBILE\"}")).andExpect(status().isUnauthorized());
		run(maker, "https://a.example.test", "TABLET", false, null).andExpect(status().isBadRequest());
		run(maker, "http://a.example.test", "MOBILE", false, null).andExpect(status().isBadRequest());
		run(maker, "https://github.com/a/b", "MOBILE", false, null).andExpect(status().isBadRequest());
		assertThat(used(maker)).isZero();
		verify(pageSpeed, never()).run(anyString(), anyString());
	}

	@Test
	void unreachableOrUnsafeUrlIsRejectedBeforeMeasuringAndUsesNoCount() throws Exception {
		when(probe.isReachable(anyString())).thenReturn(false);
		run(maker, "https://down.example.test", "MOBILE", false, null).andExpect(status().is4xxClientError());
		assertThat(used(maker)).isZero();
		verify(pageSpeed, never()).run(anyString(), anyString());
	}

	@Test
	void successReturnsScoresAndOnlyMeasurementsUseTheCount() throws Exception {
		run(maker, "https://a.example.test", "MOBILE", false, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.scores.performance").value(91))
			.andExpect(jsonPath("$.data.scores.bestPractices").value(100))
			.andExpect(jsonPath("$.data.source").value("Google PageSpeed Insights (Lighthouse)"))
			.andExpect(jsonPath("$.data.cached").value(false));
		assertThat(used(maker)).isEqualTo(1);
		// 같은 회원·주소·기기: 캐시, 미차감
		run(maker, "https://a.example.test", "MOBILE", false, null)
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.cached").value(true)).andExpect(jsonPath("$.data.cachedAt").isNotEmpty());
		assertThat(used(maker)).isEqualTo(1);
		verify(pageSpeed, times(1)).run(anyString(), anyString());
		// 기기가 다르면 새 측정, 다른 회원도 별도
		run(maker, "https://a.example.test", "DESKTOP", false, null).andExpect(jsonPath("$.data.cached").value(false));
		run(other, "https://a.example.test", "MOBILE", false, null).andExpect(jsonPath("$.data.cached").value(false));
		// 강제 재검사는 다시 측정하고 차감
		run(maker, "https://a.example.test", "MOBILE", true, null).andExpect(jsonPath("$.data.cached").value(false));
		assertThat(used(maker)).isEqualTo(3);
		// 주소 표기 차이(대소문자·끝 슬래시)는 같은 캐시 키
		run(maker, "https://A.example.test/", "MOBILE", false, null).andExpect(jsonPath("$.data.cached").value(true));
	}

	@Test
	void failureDoesNotConsumeTheCountAndCanBeRetried() throws Exception {
		when(pageSpeed.run(anyString(), anyString())).thenThrow(new AiProviderException("PSI_HTTP_500"));
		for (int i = 0; i < 6; i++) {
			run(maker, "https://a.example.test", "MOBILE", false, null)
				.andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("AI_502_02"));
		}
		assertThat(used(maker)).isZero();
		// 실패는 캐시되지 않고, 복구되면 바로 성공한다
		org.mockito.Mockito.doAnswer(inv -> result(inv.getArgument(0), inv.getArgument(1))).when(pageSpeed).run(anyString(), anyString());
		run(maker, "https://a.example.test", "MOBILE", false, null).andExpect(status().isOk());
		assertThat(used(maker)).isEqualTo(1);
	}

	@Test
	void dailyLimitOfFiveAppliesToMeasurementsAndCachedViewsStayFree() throws Exception {
		for (int i = 0; i < 5; i++) run(maker, "https://a.example.test", "MOBILE", true, null).andExpect(status().isOk());
		run(maker, "https://a.example.test", "MOBILE", true, null)
			.andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("AI_429_01"));
		run(maker, "https://a.example.test", "MOBILE", false, null)
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.cached").value(true));
		jdbc.update("update ai_settings set launch_check_daily_limit = 6");
		run(maker, "https://b.example.test", "MOBILE", false, null).andExpect(status().isOk());
	}

	@Test
	void editRequiresManagePermissionOfThatService() throws Exception {
		var service = createService(maker, "https://mine.example.test");
		em.flush();
		run(maker, "https://mine.example.test", "MOBILE", false, service.getId()).andExpect(status().isOk());
		run(other, "https://mine.example.test", "MOBILE", false, service.getId()).andExpect(status().isNotFound());
		assertThat(used(other)).isZero();
	}

	@Test
	void notConfiguredKeyShowsUnavailableWithoutCharging() throws Exception {
		when(pageSpeed.available()).thenReturn(false);
		run(maker, "https://a.example.test", "MOBILE", false, null).andExpect(status().isServiceUnavailable());
		assertThat(used(maker)).isZero();
		verify(pageSpeed, never()).run(eq("https://a.example.test"), any());
	}

}
