package com.webter.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.webter.DomainFixtureTest;
import com.webter.domain.analytics.service.AnalyticsJobs;
import com.webter.domain.analytics.service.CreatorReportService;
import com.webter.domain.analytics.service.PeriodComparisonService;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 개인 성과 분석 대시보드·PDF·CSV(P1-4): 대상 범위·권한, 비교 기간·상태 구분, 통합 지표, 컬렉션 경유 성과, 버전 전후, 내보내기 보안.
@TestPropertySource(properties = { "app.analytics.enabled=true", "app.analytics.report-min-interval-ms=0" })
class CreatorDashboardTests extends DomainFixtureTest {

	static final java.time.ZoneId KST = java.time.ZoneId.of("Asia/Seoul");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	AnalyticsJobs jobs;

	@Autowired
	CreatorReportService reports;

	@MockitoSpyBean
	PeriodComparisonService comparisons;

	RequestPostProcessor as(User user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()), null,
				List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	static Instant at(LocalDate day, int hour) {
		return day.atTime(hour, 0).atZone(KST).toInstant();
	}

	long officialRow(long service, String type, Instant at, boolean counted) {
		return jdbc.queryForObject("""
				insert into service_events (service_id, actor_key, event_type, is_counted, excluded_reason, occurred_at)
				values (?, ?, ?, ?, ?, ?) returning service_event_id""", Long.class, service, "ip:" + UUID.randomUUID(), type, counted,
				counted ? null : "LAUNCH_RATE_LIMIT", Timestamp.from(at));
	}

	void context(long eventId, long service, String type, Instant at, String session, String visitor, String path, Boolean prior,
			boolean first) {
		jdbc.update("""
				insert into service_event_contexts (service_event_id, service_id, event_type, occurred_at, session_id, visitor_key,
				  entry_source, click_placement, prior_detail_visit, usage_path, first_valid_in_session)
				values (?, ?, ?, ?, ?, ?, 'direct', null, ?, ?, ?)""", eventId, service, type, Timestamp.from(at), session, visitor,
				prior, path, first);
	}

	/** 공식 조회와 분석 연결 한 쌍 */
	void visit(long service, Instant at, String visitor) {
		context(officialRow(service, "VIEW", at, true), service, "VIEW", at, UUID.randomUUID().toString(), visitor, null, null, false);
	}

	void collect(LocalDate day) {
		jdbc.update("insert into analytics_coverage_days (day) values (?) on conflict do nothing", java.sql.Date.valueOf(day));
		jobs.aggregateDay(day);
	}

	String range(LocalDate from, LocalDate to) {
		return "from=" + from + "&to=" + to;
	}

	ResultActions dash(User u, String query) throws Exception {
		return mvc.perform(get("/api/creator-analytics/dashboard?" + query).with(as(u)));
	}

	@Test
	void targetsAreLimitedToPersonalAssetsAndTeamAssetsAreBlocked() throws Exception {
		var owner = createUser("cd_owner1");
		var member = createUser("cd_member1");
		var stranger = createUser("cd_stranger1");
		long mine = createService(owner, "https://example.com/cd1").getId();
		long team = createTeam(owner, "cd_team1");
		addTeamMember(team, member, "MEMBER");
		long teamSvc = createTeamService(team, owner, "https://example.com/cd1t").getId();
		em.flush();
		long col = jdbc.queryForObject("""
				insert into collections (owner_user_id, title, summary, visibility, created_by) values (?, '모음', '요약', 'PUBLIC', ?)
				returning collection_id""", Long.class, owner.getId(), owner.getId());
		long teamCol = jdbc.queryForObject("""
				insert into collections (owner_team_id, title, summary, visibility, created_by) values (?, '팀모음', '요약', 'PUBLIC', ?)
				returning collection_id""", Long.class, team, owner.getId());

		mvc.perform(get("/api/creator-analytics/targets").with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.services.length()").value(1))
			.andExpect(jsonPath("$.data.services[0].id").value(mine))
			.andExpect(jsonPath("$.data.services[0].registeredDate").isNotEmpty())
			.andExpect(jsonPath("$.data.collections.length()").value(1))
			.andExpect(jsonPath("$.data.collections[0].id").value(col))
			.andExpect(jsonPath("$.data.hasTeamAssets").value(true));
		// 서비스 전체 선택은 개인 소유만 포함한다
		dash(owner, "").andExpect(status().isOk()).andExpect(jsonPath("$.data.targets.length()").value(1))
			.andExpect(jsonPath("$.data.targets[0].id").value(mine));
		// 팀 소유 서비스·컬렉션은 소유자·팀원이어도 상세 분석을 열 수 없다(보류)
		dash(owner, "serviceIds=" + teamSvc).andExpect(status().isForbidden());
		dash(member, "serviceIds=" + teamSvc).andExpect(status().isForbidden());
		dash(owner, "scope=collection&collectionId=" + teamCol).andExpect(status().isForbidden());
		// 남의 서비스·컬렉션은 존재하지 않는 것과 같다
		dash(stranger, "serviceIds=" + mine).andExpect(status().isNotFound());
		dash(stranger, "serviceIds=" + mine + "," + mine).andExpect(status().isNotFound());
		dash(stranger, "scope=collection&collectionId=" + col).andExpect(status().isNotFound());
		mvc.perform(get("/api/creator-analytics/dashboard")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/creator-analytics/report?format=csv&serviceIds=" + teamSvc).with(as(member))).andExpect(status().isForbidden());
		mvc.perform(get("/api/creator-analytics/report?format=pdf&serviceIds=" + mine).with(as(stranger))).andExpect(status().isNotFound());
		// 개인 자산이 없으면 빈 대시보드
		dash(stranger, "").andExpect(status().isOk()).andExpect(jsonPath("$.data.targets.length()").value(0))
			.andExpect(jsonPath("$.data.current").value(nullValue()));
		// 잘못된 기간도 통계와 같은 한국 날짜를 기준으로 계산한다
		LocalDate today = LocalDate.now(KST);
		dash(owner, "from=" + today.plusDays(1) + "&to=" + today.plusDays(2)).andExpect(status().isBadRequest());
		dash(owner, "from=" + today.minusDays(400) + "&to=" + today).andExpect(status().isBadRequest());
	}

	@Test
	void comparesWithEqualLengthPreviousPeriodAndSeparatesNotCollectedFromZero() throws Exception {
		var owner = createUser("cd_owner2");
		var fan = createUser("cd_fan2");
		long s = createService(owner, "https://example.com/cd2").getId();
		LocalDate today = LocalDate.now(KST);
		LocalDate day = today.minusDays(5);
		officialRow(s, "VIEW", at(day, 10), true);
		officialRow(s, "VIEW", at(day, 10), true);
		officialRow(s, "VIEW", at(day, 23), true);
		officialRow(s, "VIEW", at(day, 12), false);
		officialRow(s, "LAUNCH", at(day, 11), true);
		officialRow(s, "VIEW", at(today.minusDays(15), 9), true);
		em.flush();
		jdbc.update("insert into service_reactions (user_id, service_id, reaction_type) values (?, ?, 'SAVE')", fan.getId(), s);

		jdbc.update("update reaction_events set occurred_at = ? where service_id = ?", Timestamp.from(at(day, 20)), s);
		// 수집 기록이 없으면 공식 값은 있고 상세 지표는 0이 아니라 미수집이다(오늘은 수집이 켜져 있으면 집계 중이라 어제까지로 본다)
		dash(owner, range(today.minusDays(9), today.minusDays(1))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.period.days").value(9))
			.andExpect(jsonPath("$.data.previousPeriod.from").value(today.minusDays(18).toString()))
			.andExpect(jsonPath("$.data.previousPeriod.to").value(today.minusDays(10).toString()))
			.andExpect(jsonPath("$.data.current.metrics.official.views").value(3))
			.andExpect(jsonPath("$.data.current.metrics.official.launches").value(1))
			.andExpect(jsonPath("$.data.previous.metrics.official.views").value(1))
			.andExpect(jsonPath("$.data.current.metrics.coverage.status").value("NOT_COLLECTED"))
			.andExpect(jsonPath("$.data.current.metrics.detail.detailVisitors.status").value("NOT_COLLECTED"))
			.andExpect(jsonPath("$.data.current.metrics.detail.detailVisitors.value").value(nullValue()))
			.andExpect(jsonPath("$.data.current.visitors.newVisitors.value").value(nullValue()))
			.andExpect(jsonPath("$.data.current.sources.rows.length()").value(0))
			.andExpect(jsonPath("$.data.current.reactions.save.added").value(1))
			.andExpect(jsonPath("$.data.previous.reactions.save.added").value(0))
			.andExpect(jsonPath("$.data.series.daily.length()").value(9))
			.andExpect(jsonPath("$.data.series.daily[4].views").value(3))
			.andExpect(jsonPath("$.data.series.daily[4].detailStatus").value("NOT_COLLECTED"))
			.andExpect(jsonPath("$.data.series.daily[4].detailVisits").value(nullValue()))
			.andExpect(jsonPath("$.data.series.distribution.weekday.length()").value(7))
			.andExpect(jsonPath("$.data.series.distribution.hourly.length()").value(24))
			.andExpect(jsonPath("$.data.series.distribution.hourly[10].views").value(2))
			.andExpect(jsonPath("$.data.series.distribution.hourly[23].views").value(1))
			.andExpect(jsonPath("$.data.series.distribution.hourlyPartial").value(false));

		// 수집 기록이 생기면: 신규/재방문 구분, 유입 경로, 실제 0건과 미수집 구분
		String va = UUID.randomUUID().toString();
		String vb = UUID.randomUUID().toString();
		visit(s, at(today.minusDays(15), 9), va);
		visit(s, at(day, 14), va);
		visit(s, at(day, 15), vb);
		visit(s, at(day, 16), vb);
		collect(day);
		collect(day.plusDays(1));
		dash(owner, range(today.minusDays(9), today)).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.current.metrics.coverage.status").value("PARTIAL"))
			.andExpect(jsonPath("$.data.current.metrics.detail.detailVisitors.value").value(2))
			.andExpect(jsonPath("$.data.current.visitors.newVisitors.value").value(1))
			.andExpect(jsonPath("$.data.current.visitors.returningVisitors.value").value(1))
			.andExpect(jsonPath("$.data.current.sources.rows[0].source").value("direct"))
			.andExpect(jsonPath("$.data.current.sources.rows[0].events").value(3))
			.andExpect(jsonPath("$.data.current.sources.rows[0].visitors").value(2))
			.andExpect(jsonPath("$.data.series.daily[4].detailStatus").value("READY"))
			.andExpect(jsonPath("$.data.series.daily[4].detailVisits").value(3))
			.andExpect(jsonPath("$.data.series.daily[4].detailVisitors").value(2))
			// 집계가 끝났지만 방문이 없는 날은 실제 0, 수집하지 않은 날은 값 없음
			.andExpect(jsonPath("$.data.series.daily[5].detailStatus").value("READY"))
			.andExpect(jsonPath("$.data.series.daily[5].detailVisits").value(0))
			.andExpect(jsonPath("$.data.series.daily[3].detailStatus").value("NOT_COLLECTED"))
			.andExpect(jsonPath("$.data.series.daily[3].detailVisits").value(nullValue()))
			.andExpect(jsonPath("$.data.lastAggregatedAt").exists());
		// 기간이 원본 보관 범위를 넘으면 신규/재방문은 계산하지 않는다(순방문자 제한과 같은 이유)
		dash(owner, range(today.minusMonths(14), today.minusMonths(14).plusDays(5))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.current.visitors.newVisitors.value").value(nullValue()));
	}

	@Test
	void integratedViewAddsAdditiveMetricsAndRecomputesVisitorsAcrossServices() throws Exception {
		var owner = createUser("cd_owner3");
		long s1 = createService(owner, "https://example.com/cd3a").getId();
		long s2 = createService(owner, "https://example.com/cd3b").getId();
		LocalDate today = LocalDate.now(KST);
		LocalDate day = today.minusDays(3);
		String same = UUID.randomUUID().toString();
		visit(s1, at(day, 10), same);
		visit(s2, at(day, 11), same);
		visit(s2, at(day, 12), UUID.randomUUID().toString());
		officialRow(s1, "LAUNCH", at(day, 13), true);
		collect(day);
		String q = range(today.minusDays(6), today);
		dash(owner, q).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.targets.length()").value(2))
			// 합산 가능한 지표는 서비스별 합
			.andExpect(jsonPath("$.data.current.metrics.official.views").value(3))
			.andExpect(jsonPath("$.data.current.metrics.official.launches").value(1))
			// 순방문자는 서비스별 2+1 = 3이 아니라 전체에서 중복 제거한 2
			.andExpect(jsonPath("$.data.current.metrics.detail.detailVisitors.value").value(2))
			.andExpect(jsonPath("$.data.perService.length()").value(2))
			.andExpect(jsonPath("$.data.perService[0].serviceId").value(s2))
			.andExpect(jsonPath("$.data.perService[0].views").value(2))
			.andExpect(jsonPath("$.data.perService[1].views").value(1));
		// 개별 서비스는 해당 서비스만
		dash(owner, "serviceIds=" + s1 + "&" + q).andExpect(jsonPath("$.data.current.metrics.official.views").value(1))
			.andExpect(jsonPath("$.data.current.metrics.detail.detailVisitors.value").value(1));
	}

	@Test
	void collectionScopeShowsOnlyViaCollectionTransitionsNotOthersServiceTotals() throws Exception {
		LocalDate today = LocalDate.now(KST);
		Timestamp clickAt = Timestamp.from(at(today, 10));
		var owner = createUser("cd_owner4");
		var other = createUser("cd_other4");
		long mine = createService(owner, "https://example.com/cd4a").getId();
		long theirs = createService(other, "https://example.com/cd4b").getId();
		long hiddenSvc = createService(other, "https://example.com/cd4c").getId();
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", hiddenSvc);
		long col = jdbc.queryForObject("""
				insert into collections (owner_user_id, title, summary, visibility, created_by) values (?, '내 모음', '요약', 'PUBLIC', ?)
				returning collection_id""", Long.class, owner.getId(), owner.getId());
		for (long sid : new long[] { mine, theirs, hiddenSvc }) {
			jdbc.update("insert into collection_items (collection_id, service_id, position) values (?, ?, 1)", col, sid);
		}
		for (int i = 0; i < 3; i++) {
			jdbc.update("insert into collection_service_clicks (collection_id, service_id, actor_key, counted, created_at) values (?, ?, ?, true, ?)", col,
					theirs, "ip:" + i, clickAt);
		}
		jdbc.update("insert into collection_service_clicks (collection_id, service_id, actor_key, counted, created_at) values (?, ?, 'ip:x', false, ?)", col,
				theirs, clickAt);
		jdbc.update("insert into collection_likes (collection_id, user_id, created_at) values (?, ?, ?)", col, other.getId(), clickAt);
		// 타인 서비스의 전체 조회·방문 성과(이 컬렉션을 경유하지 않은 것)는 응답에 나타나지 않는다
		officialRow(theirs, "VIEW", at(today.minusDays(1), 10), true);
		String body = dash(owner, "scope=collection&collectionId=" + col + "&" + range(today.minusDays(6), today))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.scope").value("COLLECTION"))
			.andExpect(jsonPath("$.data.current").value(nullValue()))
			.andExpect(jsonPath("$.data.perService.length()").value(0))
			.andExpect(jsonPath("$.data.collection.serviceClicks").value(3))
			.andExpect(jsonPath("$.data.collection.newLikes").value(1))
			.andExpect(jsonPath("$.data.collection.savesStatus").value("UNAVAILABLE"))
			.andExpect(jsonPath("$.data.collection.items.length()").value(2))
			.andExpect(jsonPath("$.data.collection.items[0].serviceId").value(theirs))
			.andExpect(jsonPath("$.data.collection.items[0].mine").value(false))
			.andExpect(jsonPath("$.data.collection.items[0].viaClicks").value(3))
			.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(body).doesNotContain("\"views\"");
		// 다른 회원은 이 컬렉션의 통계를 볼 수 없다
		dash(other, "scope=collection&collectionId=" + col).andExpect(status().isNotFound());
	}

	@Test
	void versionComparisonUsesEqualWindowsAndWithholdsIncomparableOnes() throws Exception {
		var owner = createUser("cd_owner5");
		long s = createService(owner, "https://example.com/cd5").getId();
		LocalDate today = LocalDate.now(KST);
		jdbc.update("update services set created_at = ? where service_id = ?", Timestamp.from(at(today.minusDays(100), 9)), s);
		LocalDate changed = today.minusDays(40);
		jdbc.update("insert into service_versions (service_id, version, title, content, created_at) values (?, 'v1.1', '개선', '내용', ?)", s,
				Timestamp.from(at(changed, 12)));
		jdbc.update("insert into service_versions (service_id, version, title, content, created_at) values (?, 'v1.2', '최근', '내용', ?)", s,
				Timestamp.from(at(today.minusDays(3), 12)));
		jdbc.update("insert into service_versions (service_id, version, title, content, created_at) values (?, 'v0', '초기', '내용', ?)", s,
				Timestamp.from(at(today.minusDays(98), 12)));
		for (int i = 0; i < 2; i++) {
			officialRow(s, "VIEW", at(changed.minusDays(3), 10), true);
		}
		for (int i = 0; i < 5; i++) {
			officialRow(s, "VIEW", at(changed.plusDays(2), 10), true);
		}
		// 변경 당일은 양쪽에서 제외한다
		officialRow(s, "VIEW", at(changed, 14), true);
		mvc.perform(get("/api/creator-analytics/services/" + s + "/versions?window=7").with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.length()").value(3))
			.andExpect(jsonPath("$.data[0].version").value("v1.2"))
			.andExpect(jsonPath("$.data[0].comparable").value(false))
			.andExpect(jsonPath("$.data[0].reason").value("AFTER_PERIOD_NOT_COMPLETE"))
			.andExpect(jsonPath("$.data[1].version").value("v1.1"))
			.andExpect(jsonPath("$.data[1].comparable").value(true))
			.andExpect(jsonPath("$.data[1].before.totals.views").value(2))
			.andExpect(jsonPath("$.data[1].after.totals.views").value(5))
			.andExpect(jsonPath("$.data[1].changes.views.diff").value(3))
			.andExpect(jsonPath("$.data[1].changes.views.pct").value(1.5))
			// 기준값이 0이면 변화율을 계산하지 않는다
			.andExpect(jsonPath("$.data[1].changes.save.pct").value(nullValue()))
			// 서비스 등록 전 기간이 전 기간에 들어가면 비교하지 않는다
			.andExpect(jsonPath("$.data[2].version").value("v0"))
			.andExpect(jsonPath("$.data[2].comparable").value(false))
			.andExpect(jsonPath("$.data[2].reason").value("BEFORE_SERVICE_CREATED"));
		mvc.perform(get("/api/creator-analytics/services/" + s + "/versions?window=5").with(as(owner))).andExpect(status().isBadRequest());
		mvc.perform(get("/api/creator-analytics/services/" + s + "/versions").with(as(createUser("cd_stranger5")))).andExpect(status().isNotFound());
		// 대시보드 그래프용 변경 시점 표시
		dash(owner, range(changed.minusDays(5), changed.plusDays(5))).andExpect(jsonPath("$.data.versionMarkers.length()").value(1))
			.andExpect(jsonPath("$.data.versionMarkers[0].date").value(changed.toString()))
			.andExpect(jsonPath("$.data.versionMarkers[0].version").value("v1.1"));
	}

	@Test
	void csvIsUtf8BomWithFormulaGuardAndNoVisitorIdentifiers() throws Exception {
		var owner = createUser("cd_owner6");
		long s = createService(owner, "https://example.com/cd6").getId();
		jdbc.update("update services set name = ? where service_id = ?", "=1+1,\"x\"", s);
		LocalDate today = LocalDate.now(KST);
		String visitor = "99999999-9999-4999-8999-999999999999";
		String session = "88888888-8888-4888-8888-888888888888";
		long ev = officialRow(s, "VIEW", at(today.minusDays(2), 10), true);
		context(ev, s, "VIEW", at(today.minusDays(2), 10), session, visitor, null, null, false);
		collect(today.minusDays(2));
		var res = mvc.perform(get("/api/creator-analytics/report?format=csv&" + range(today.minusDays(6), today)).with(as(owner)))
			.andExpect(status().isOk()).andReturn().getResponse();
		assertThat(res.getContentType()).startsWith("text/csv");
		assertThat(res.getHeader("Content-Disposition")).contains("attachment").contains(".csv");
		assertThat(res.getHeader("Cache-Control")).contains("no-store");
		byte[] bytes = res.getContentAsByteArray();
		assertThat(bytes[0]).isEqualTo((byte) 0xEF);
		assertThat(bytes[1]).isEqualTo((byte) 0xBB);
		assertThat(bytes[2]).isEqualTo((byte) 0xBF);
		String csv = new String(bytes, StandardCharsets.UTF_8);
		assertThat(csv).contains("\"'=1+1,\"\"x\"\"\"");
		for (String line : csv.split("\r\n")) {
			assertThat(line).doesNotStartWith("=").doesNotStartWith("+").doesNotStartWith("@");
		}
		assertThat(csv).doesNotContain(visitor).doesNotContain(session).doesNotContain(owner.getId().toString());
		assertThat(csv).contains("상세 조회(공식)").contains("이용하기 클릭은 외부 서비스에 실제 접속");
		// 대시보드와 같은 집계: 공식 조회 1건
		var json = dash(owner, range(today.minusDays(6), today)).andExpect(jsonPath("$.data.current.metrics.official.views").value(1));
		assertThat(csv).contains("상세 조회(공식),1,0");
		assertThat(csv).contains("미수집").contains("일별 서비스별");
		json.andReturn();
	}

	@Test
	void pdfRendersKoreanTextWithEmbeddedFontAndTemplateSections() throws Exception {
		var owner = createUser("cd_owner7");
		long s = createService(owner, "https://example.com/cd7").getId();
		jdbc.update("update services set name = '한글서비스' where service_id = ?", s);
		LocalDate today = LocalDate.now(KST);
		for (int i = 0; i < 4; i++) {
			long ev = officialRow(s, "VIEW", at(today.minusDays(2), 10 + i), true);
			context(ev, s, "VIEW", at(today.minusDays(2), 10 + i), UUID.randomUUID().toString(), UUID.randomUUID().toString(), null, null,
					false);
		}
		officialRow(s, "LAUNCH", at(today.minusDays(2), 15), true);
		collect(today.minusDays(2));
		var res = mvc.perform(get("/api/creator-analytics/report?format=pdf&" + range(today.minusDays(29), today)).with(as(owner)))
			.andExpect(status().isOk()).andReturn().getResponse();
		assertThat(res.getContentType()).isEqualTo("application/pdf");
		assertThat(res.getHeader("Content-Disposition")).contains("attachment").contains(".pdf");
		byte[] pdf = res.getContentAsByteArray();
		assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
		assertThat(pdf.length).isLessThan(3_000_000);
		PdfReader reader = new PdfReader(pdf);
		assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(2);
		StringBuilder text = new StringBuilder();
		PdfTextExtractor extractor = new PdfTextExtractor(reader);
		for (int p = 1; p <= reader.getNumberOfPages(); p++) {
			text.append(extractor.getTextFromPage(p)).append('\n');
		}
		assertThat(text.toString()).contains("WEBTER 성과 분석 리포트").contains("한글서비스").contains("직전 기간 비교")
			.contains("일별 추이").contains("유입 경로").contains("카드 직접 이용 vs 상세 경유").contains("지표 정의와 유의사항")
			.contains("외부 서비스에 실제 접속");
		// 글꼴 포함 확인
		String raw = new String(pdf, StandardCharsets.ISO_8859_1);
		assertThat(raw).contains("/FontFile2");
		reader.close();
	}

	@Test
	void pdfWithoutAnyCollectionStillRendersAndMarksNotCollected() throws Exception {
		var owner = createUser("cd_owner8");
		createService(owner, "https://example.com/cd8");
		var res = mvc.perform(get("/api/creator-analytics/report?format=pdf").with(as(owner))).andExpect(status().isOk()).andReturn()
			.getResponse();
		PdfReader reader = new PdfReader(res.getContentAsByteArray());
		StringBuilder text = new StringBuilder();
		PdfTextExtractor extractor = new PdfTextExtractor(reader);
		for (int p = 1; p <= reader.getNumberOfPages(); p++) {
			text.append(extractor.getTextFromPage(p));
		}
		assertThat(text.toString()).contains("미수집").doesNotContain("NaN");
	}

	@Test
	void rejectedExportsNeverAggregateAndDeniedOnesDoNotSpendTheLimit() throws Exception {
		var owner = createUser("cd_r4_owner");
		var stranger = createUser("cd_r4_stranger");
		long s = createService(owner, "https://example.com/cd-r4").getId();
		String url = "/api/creator-analytics/report?format=csv&serviceIds=" + s;
		ReflectionTestUtils.setField(reports, "minIntervalMs", 60_000L);
		try {
			// 권한이 없으면 집계하지 않고 한도도 쓰지 않는다
			mvc.perform(get(url).with(as(stranger))).andExpect(status().isNotFound());
			org.mockito.Mockito.verifyNoInteractions(comparisons);
			mvc.perform(get(url.replace(Long.toString(s), "999999")).with(as(owner))).andExpect(status().isNotFound());
			org.mockito.Mockito.verifyNoInteractions(comparisons);
			// 허용된 첫 요청만 집계하고, 한도에 걸린 요청은 집계하지 않는다
			mvc.perform(get(url).with(as(owner))).andExpect(status().isOk());
			org.mockito.Mockito.verify(comparisons, org.mockito.Mockito.times(1)).build(org.mockito.ArgumentMatchers.any(),
					org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
					org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
					org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.any());
			mvc.perform(get(url).with(as(owner))).andExpect(status().isTooManyRequests());
			org.mockito.Mockito.verify(comparisons, org.mockito.Mockito.times(1)).build(org.mockito.ArgumentMatchers.any(),
					org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
					org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
					org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.any());
		}
		finally {
			ReflectionTestUtils.setField(reports, "minIntervalMs", 0L);
		}
	}

	@Test
	void exportsAreRateLimitedAndOversizedCsvIsRejected() throws Exception {
		var owner = createUser("cd_owner9");
		long s = createService(owner, "https://example.com/cd9").getId();
		String url = "/api/creator-analytics/report?format=csv&serviceIds=" + s;
		ReflectionTestUtils.setField(reports, "minIntervalMs", 60_000L);
		try {
			mvc.perform(get(url).with(as(owner))).andExpect(status().isOk());
			mvc.perform(get(url).with(as(owner))).andExpect(status().isTooManyRequests());
			// 한도는 회원별이다
			mvc.perform(get("/api/creator-analytics/report?format=csv").with(as(createUser("cd_owner9b")))).andExpect(status().isNotFound());
		}
		finally {
			ReflectionTestUtils.setField(reports, "minIntervalMs", 0L);
		}
		var user = createUser("cd_owner9d");
		createService(user, "https://example.com/cd9d");
		for (int i = 0; i < 10; i++) {
			mvc.perform(get("/api/creator-analytics/report?format=csv").with(as(user))).andExpect(status().isOk());
		}
		mvc.perform(get("/api/creator-analytics/report?format=csv").with(as(user))).andExpect(status().isTooManyRequests());
		// 서비스 수 × 일수가 상한을 넘는 CSV는 만들지 않는다
		var big = createUser("cd_owner9e");
		for (int i = 0; i < 56; i++) {
			createService(big, "https://example.com/cd9e" + i);
		}
		LocalDate today = LocalDate.now(KST);
		mvc.perform(get("/api/creator-analytics/report?format=csv&" + range(today.minusDays(365), today)).with(as(big)))
			.andExpect(status().isBadRequest());
		mvc.perform(get("/api/creator-analytics/report?format=xlsx").with(as(owner))).andExpect(status().isBadRequest());
	}

}
