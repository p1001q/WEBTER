package com.webter.domain.quality;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.quality.dto.QualityDtos.Details;
import com.webter.domain.quality.dto.QualityDtos.Scores;
import com.webter.domain.quality.service.PageSpeedClient;
import com.webter.domain.quality.service.PageSpeedClient.MeasureException;
import com.webter.domain.quality.service.PageSpeedClient.Measurement;
import com.webter.domain.user.entity.User;
import com.webter.domain.webservice.service.UrlProbe;
import com.webter.domain.webservice.service.WebRiskClient;
import com.webter.global.security.SessionPrincipal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 품질 진단: 제작자만, 성공 결과 24시간 재사용, 실패는 점수 없이 기록·한도 미차감, 최소 간격, 설정 없음 안내를 확인한다.
class QualityApiTests extends DomainFixtureTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@MockitoBean PageSpeedClient pageSpeed;
	@MockitoBean UrlProbe probe;
	@MockitoBean WebRiskClient webRisk;

	User maker;
	User other;
	long sid;

	@BeforeEach
	void setUp() {
		maker = createUser("q_maker");
		other = createUser("q_other");
		sid = createService(maker, "https://quality.example.test").getId();
		em.flush();
		em.clear();
		when(pageSpeed.available()).thenReturn(true);
		when(probe.isReachable(anyString())).thenReturn(true);
		when(webRisk.check(anyString())).thenAnswer(inv -> new WebRiskClient.Result(false, java.time.Instant.now().plusSeconds(600)));
	}

	private Measurement sample() {
		return new Measurement(new Scores(88, 95, 100, 92),
				new Details("2026-12-10T00:00:00Z", "12.0", "mobile", "UA", List.of(), List.of(), "https://pagespeed.web.dev/x"));
	}

	@Test
	void onlyMakersSeeAndMeasureAndMissingConfigIsReported() throws Exception {
		mvc.perform(get(url())).andExpect(status().isUnauthorized());
		mvc.perform(get(url()).with(as(other))).andExpect(status().isForbidden());
		mvc.perform(post(url()).with(as(other)).with(csrf())).andExpect(status().isForbidden());
		mvc.perform(get(url()).param("device", "TABLET").with(as(maker))).andExpect(status().isBadRequest());
		mvc.perform(get(url()).with(as(maker))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.available").value(true)).andExpect(jsonPath("$.data.latest").doesNotExist())
			.andExpect(jsonPath("$.data.remainingToday").value(6));
		when(pageSpeed.available()).thenReturn(false);
		mvc.perform(post(url()).with(as(maker)).with(csrf())).andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("QUALITY_503_01"));
		mvc.perform(get(url()).with(as(maker))).andExpect(jsonPath("$.data.available").value(false));
	}

	@Test
	void successfulResultsAreReusedAndForceRespectsTheCooldown() throws Exception {
		when(pageSpeed.run(anyString(), anyString())).thenReturn(sample());
		mvc.perform(post(url()).with(as(maker)).with(csrf())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("SUCCESS")).andExpect(jsonPath("$.data.scores.performance").value(88))
			.andExpect(jsonPath("$.data.cached").value(false)).andExpect(jsonPath("$.data.device").value("MOBILE"));
		// 같은 조건은 외부 호출 없이 재사용한다
		mvc.perform(post(url()).with(as(maker)).with(csrf())).andExpect(jsonPath("$.data.cached").value(true));
		verify(pageSpeed, times(1)).run(anyString(), anyString());
		// 방금 측정했으므로 강제 재측정은 잠시 막힌다
		mvc.perform(post(url()).param("force", "true").with(as(maker)).with(csrf())).andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.code").value("QUALITY_429_01"));
		// 기기별로 따로 측정한다
		mvc.perform(post(url()).param("device", "DESKTOP").with(as(maker)).with(csrf())).andExpect(status().isOk());
		verify(pageSpeed, times(2)).run(anyString(), anyString());
		mvc.perform(get(url()).with(as(maker))).andExpect(jsonPath("$.data.latest.status").value("SUCCESS"))
			.andExpect(jsonPath("$.data.nextAllowedAt").exists()).andExpect(jsonPath("$.data.remainingToday").value(4));
	}

	@Test
	void failedMeasurementsStoreNoScoresAndDoNotUseTheDailyLimit() throws Exception {
		when(pageSpeed.run(anyString(), anyString())).thenThrow(new MeasureException("PSI_HTTP_429"));
		mvc.perform(post(url()).with(as(maker)).with(csrf())).andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.code").value("QUALITY_502_01"));
		assertThat(jdbc.queryForObject("select count(*) from service_quality_reports where service_id = ? and status = 'FAILED' and performance_score is null and failure_code = 'PSI_HTTP_429'",
			Long.class, sid)).isEqualTo(1);
		mvc.perform(get(url()).with(as(maker))).andExpect(jsonPath("$.data.latest.status").value("FAILED"))
			.andExpect(jsonPath("$.data.latest.scores").doesNotExist()).andExpect(jsonPath("$.data.lastSuccess").doesNotExist())
			.andExpect(jsonPath("$.data.remainingToday").value(6));
		// 실패 직후에는 잠시 뒤에 다시 시도하라고 안내한다
		mvc.perform(post(url()).with(as(maker)).with(csrf())).andExpect(status().isTooManyRequests());
		// 간격이 지나면 다시 시도할 수 있다
		jdbc.update("update service_quality_reports set measured_at = now() - interval '5 minutes'");
		org.mockito.Mockito.doReturn(sample()).when(pageSpeed).run(anyString(), anyString());
		mvc.perform(post(url()).with(as(maker)).with(csrf())).andExpect(status().isOk());
	}

	@Test
	void launchCheckMeasuresAnUnregisteredAddressForTheMemberAndReusesIt() throws Exception {
		when(pageSpeed.run(anyString(), anyString())).thenReturn(sample());
		String body = "{\"url\":\"https://before-register.example.test\",\"device\":\"DESKTOP\"}";
		mvc.perform(post("/api/quality/check").with(csrf()).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isUnauthorized());
		mvc.perform(post("/api/quality/check").with(as(other)).with(csrf()).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.scores.performance").value(88))
			.andExpect(jsonPath("$.data.cached").value(false));
		mvc.perform(post("/api/quality/check").with(as(other)).with(csrf()).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
			.andExpect(jsonPath("$.data.cached").value(true));
		verify(pageSpeed, times(1)).run(anyString(), anyString());
		// 다른 회원의 결과는 재사용하지 않는다
		mvc.perform(post("/api/quality/check").with(as(maker)).with(csrf()).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
			.andExpect(jsonPath("$.data.cached").value(false));
		// 대형 서비스 주소는 측정하지 않는다
		mvc.perform(post("/api/quality/check").with(as(other)).with(csrf()).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
			.content("{\"url\":\"https://www.naver.com\"}")).andExpect(status().isBadRequest());
	}

	@Test
	void unreachableOrUnsafeUrlsAreNeverMeasured() throws Exception {
		when(probe.isReachable(anyString())).thenReturn(false);
		mvc.perform(post(url()).with(as(maker)).with(csrf())).andExpect(status().is4xxClientError());
		verify(pageSpeed, never()).run(anyString(), anyString());
	}

	private String url() {
		return "/api/services/" + sid + "/quality";
	}

	static RequestPostProcessor as(User user) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList("ROLE_USER")));
	}

}
