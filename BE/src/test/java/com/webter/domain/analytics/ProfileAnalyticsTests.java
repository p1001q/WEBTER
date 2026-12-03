package com.webter.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.webter.DomainFixtureTest;
import com.webter.domain.analytics.service.AnalyticsJobs;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 개인 프로필 방문 분석: 본인 전용, 팀 프로필 차단, 직전 기간 비교, 미수집/집계 중/0건 구분, PDF·CSV 동일 정의.
@TestPropertySource(properties = { "app.analytics.enabled=true", "app.analytics.report-min-interval-ms=0" })
class ProfileAnalyticsTests extends DomainFixtureTest {

	static final java.time.ZoneId KST = java.time.ZoneId.of("Asia/Seoul");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	AnalyticsJobs jobs;

	RequestPostProcessor as(User user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()), null,
				List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	static Instant at(LocalDate day, int hour) {
		return day.atTime(hour, 0).atZone(KST).toInstant();
	}

	void view(User profile, Instant at, String visitor, String source, boolean excluded) {
		em.flush();
		jdbc.update("""
				insert into analytics_events (event_id, event_type, target_type, target_id, occurred_at, visitor_key, session_id,
				  entry_source, previous_source, excluded, exclusion_reason) values (?, 'profile_viewed', 'PROFILE', ?, ?, ?, ?, ?, 'direct', ?, ?)""",
				UUID.randomUUID(), profile.getId().toString(), Timestamp.from(at), visitor, UUID.randomUUID().toString(), source,
				excluded, excluded ? "MAKER" : null);
	}

	void collect(LocalDate day) {
		jdbc.update("insert into analytics_coverage_days (day) values (?) on conflict do nothing", java.sql.Date.valueOf(day));
		jobs.aggregateDay(day);
	}

	ResultActions dash(User u, String query) throws Exception {
		return mvc.perform(get("/api/creator-analytics/dashboard?scope=profile&" + query).with(as(u)));
	}

	@Test
	void ownProfileShowsViewsVisitorsSourcesDailyAndPreviousPeriodComparison() throws Exception {
		var me = createUser("pa_me1");
		var today = LocalDate.now(KST);
		LocalDate from = today.minusDays(10);
		LocalDate to = today.minusDays(8);
		collect(from);
		collect(from.plusDays(1));
		collect(to);
		view(me, at(from, 10), "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "instagram", false);
		view(me, at(from, 11), "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "instagram", false);
		view(me, at(from.plusDays(1), 9), "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", "search", false);
		// 본인·제외 건은 세지 않는다
		view(me, at(to, 9), "cccccccc-cccc-4ccc-8ccc-cccccccccccc", "direct", true);
		// 직전 기간(같은 3일)
		collect(from.minusDays(3));
		view(me, at(from.minusDays(3), 10), "dddddddd-dddd-4ddd-8ddd-dddddddddddd", "direct", false);

		dash(me, "from=" + from + "&to=" + to).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.scope").value("PROFILE"))
			.andExpect(jsonPath("$.data.profile.current.views.value").value(3))
			.andExpect(jsonPath("$.data.profile.current.views.status").value("READY"))
			.andExpect(jsonPath("$.data.profile.current.visitors.value").value(2))
			.andExpect(jsonPath("$.data.profile.current.sources.rows[0].source").value("instagram"))
			.andExpect(jsonPath("$.data.profile.current.sources.rows[0].events").value(2))
			.andExpect(jsonPath("$.data.profile.current.sources.rows[0].visitors").value(1))
			.andExpect(jsonPath("$.data.profile.daily.length()").value(3))
			.andExpect(jsonPath("$.data.profile.daily[0].views").value(2))
			.andExpect(jsonPath("$.data.profile.daily[0].visitors").value(1))
			.andExpect(jsonPath("$.data.profile.previous.views.value").value(1))
			.andExpect(jsonPath("$.data.previousPeriod.to").value(from.minusDays(1).toString()));
	}

	@Test
	void separatesNotCollectedFromRealZeroAndRejectsNonOwnerAndTeam() throws Exception {
		var me = createUser("pa_me2");
		var other = createUser("pa_other2");
		long team = createTeam(me, "pa_team2");
		var today = LocalDate.now(KST);
		LocalDate from = today.minusDays(5);
		LocalDate to = today.minusDays(4);
		// 수집 기록이 없는 기간은 값이 null(미수집)이고 0이 아니다
		dash(me, "from=" + from + "&to=" + to).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.profile.current.views.status").value("NOT_COLLECTED"))
			.andExpect(jsonPath("$.data.profile.current.views.value").doesNotExist())
			.andExpect(jsonPath("$.data.profile.daily[0].status").value("NOT_COLLECTED"))
			.andExpect(jsonPath("$.data.profile.daily[0].views").doesNotExist());
		// 수집된 날 방문이 없으면 실제 0건
		collect(from);
		collect(to);
		dash(me, "from=" + from + "&to=" + to).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.profile.current.views.status").value("READY"))
			.andExpect(jsonPath("$.data.profile.current.views.value").value(0))
			.andExpect(jsonPath("$.data.profile.current.visitors.value").value(0));
		// 오늘은 집계 중
		dash(me, "from=" + today + "&to=" + today).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.profile.current.views.status").value("AGGREGATING"));

		// 본인 외 프로필·팀은 존재 여부와 무관하게 404
		dash(me, "profileId=" + other.getId() + "&from=" + from + "&to=" + to).andExpect(status().isNotFound());
		dash(me, "profileId=" + team + "&from=" + from + "&to=" + to).andExpect(status().isNotFound());
		dash(me, "profileId=" + me.getId() + "&from=" + from + "&to=" + to).andExpect(status().isOk());
		mvc.perform(get("/api/creator-analytics/report?format=csv&scope=profile&profileId=" + other.getId() + "&from=" + from + "&to="
				+ to).with(as(me))).andExpect(status().isNotFound());
		mvc.perform(get("/api/analytics/TEAM/" + team + "/daily?from=" + from + "&to=" + to).with(as(me))).andExpect(status().isNotFound());
		mvc.perform(get("/api/analytics/PROFILE/" + other.getId() + "/daily?from=" + from + "&to=" + to).with(as(me)))
			.andExpect(status().isNotFound());
		mvc.perform(get("/api/creator-analytics/dashboard?scope=profile&from=" + from + "&to=" + to)).andExpect(status().isUnauthorized());
	}

	@Test
	void csvAndPdfUseTheSameDefinitions() throws Exception {
		var me = createUser("pa_me3");
		var today = LocalDate.now(KST);
		LocalDate from = today.minusDays(3);
		LocalDate to = today.minusDays(2);
		collect(from);
		collect(to);
		view(me, at(from, 10), "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "google", false);
		view(me, at(to, 10), "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "google", false);

		String q = "scope=profile&from=" + from + "&to=" + to;
		String csv = new String(mvc.perform(get("/api/creator-analytics/report?format=csv&" + q).with(as(me)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(csv).contains("내 프로필").contains("프로필 조회(동의 기반),2,미수집").contains("프로필 순방문자(동의 기반),1,미수집")
			.contains("google,2,1").contains("팀 프로필의 분석은 제공하지 않습니다");
		byte[] pdf = mvc.perform(get("/api/creator-analytics/report?format=pdf&" + q).with(as(me)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsByteArray();
		PdfReader reader = new PdfReader(pdf);
		StringBuilder text = new StringBuilder();
		for (int i = 1; i <= reader.getNumberOfPages(); i++) {
			text.append(new PdfTextExtractor(reader).getTextFromPage(i));
		}
		assertThat(text.toString()).contains("프로필");
	}

}
