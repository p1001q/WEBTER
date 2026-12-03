package com.webter.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
import java.util.Map;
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

// 기간 비교(두 달·두 기간·동일 일수·진행 중인 월), 기간 모집단 UV·전환율, 기준 0·미수집·보관 범위 밖 구분, 월별 추이, 유입 분류,
// 화면(API)·PDF·CSV 일치, 권한·반복 제한. 각 테스트는 롤백된다.
@TestPropertySource(properties = { "app.analytics.enabled=true", "app.analytics.report-min-interval-ms=0" })
class PeriodComparisonTests extends DomainFixtureTest {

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

	long officialRow(long service, String type, Instant at) {
		return jdbc.queryForObject("""
				insert into service_events (service_id, actor_key, event_type, is_counted, occurred_at)
				values (?, ?, ?, true, ?) returning service_event_id""", Long.class, service, "ip:" + UUID.randomUUID(), type,
				Timestamp.from(at));
	}

	void context(long eventId, long service, String type, Instant at, String session, String visitor, String source, String path,
			Boolean prior, boolean first) {
		jdbc.update("""
				insert into service_event_contexts (service_event_id, service_id, event_type, occurred_at, session_id, visitor_key,
				  entry_source, click_placement, prior_detail_visit, usage_path, first_valid_in_session)
				values (?, ?, ?, ?, ?, ?, ?, null, ?, ?, ?)""", eventId, service, type, Timestamp.from(at), session, visitor, source, prior,
				path, first);
	}

	/** 공식 조회와 분석 연결 한 쌍. 세션은 매번 새로 만든다. */
	String visit(long service, Instant at, String visitor, String source) {
		String session = UUID.randomUUID().toString();
		context(officialRow(service, "VIEW", at), service, "VIEW", at, session, visitor, source, null, null, false);
		return session;
	}

	void collect(LocalDate from, LocalDate to) {
		for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
			jdbc.update("insert into analytics_coverage_days (day) values (?) on conflict do nothing", java.sql.Date.valueOf(d));
			jobs.aggregateDay(d);
		}
	}

	ResultActions cmp(User u, String query) throws Exception {
		return mvc.perform(get("/api/creator-analytics/compare?" + query).with(as(u)));
	}

	static String q(LocalDate from, LocalDate to, LocalDate baseFrom, LocalDate baseTo) {
		return "from=" + from + "&to=" + to + "&baseFrom=" + baseFrom + "&baseTo=" + baseTo;
	}

	static Map<String, Object> row(String json, String name) {
		List<Map<String, Object>> found = JsonPath.read(json, "$.data.rows[?(@.name=='" + name + "')]");
		assertThat(found).as(name).hasSize(1);
		return found.get(0);
	}

	static String csvName(String name) {
		return name.contains(",") ? "\"" + name + "\"" : name;
	}

	record Seed(long service, LocalDate aFrom, LocalDate aTo, LocalDate bFrom, LocalDate bTo) {
	}

	/** 기간 A(10일): 조회 3건(방문자 v1이 이틀, v2 하루), 기간 B(10일): 조회 4건(방문자 4명)·이용하기 클릭 2건(그 중 상세 경유 1건). */
	Seed seedTwoPeriods(User owner, String host) {
		long s = createService(owner, "https://example.com/" + host).getId();
		LocalDate today = LocalDate.now(KST);
		LocalDate aFrom = today.minusDays(60);
		LocalDate bFrom = today.minusDays(30);
		String v1 = UUID.randomUUID().toString();
		String v2 = UUID.randomUUID().toString();
		visit(s, at(aFrom.plusDays(1), 10), v1, "direct");
		visit(s, at(aFrom.plusDays(3), 10), v1, "direct");
		visit(s, at(aFrom.plusDays(2), 10), v2, "direct");
		String session = visit(s, at(bFrom.plusDays(1), 10), v1, "direct");
		visit(s, at(bFrom.plusDays(2), 10), UUID.randomUUID().toString(), "direct");
		visit(s, at(bFrom.plusDays(2), 11), UUID.randomUUID().toString(), "direct");
		visit(s, at(bFrom.plusDays(2), 12), UUID.randomUUID().toString(), "direct");
		long launch = officialRow(s, "LAUNCH", at(bFrom.plusDays(1), 11));
		context(launch, s, "LAUNCH", at(bFrom.plusDays(1), 11), session, v1, "direct", "VIA_DETAIL", true, true);
		officialRow(s, "LAUNCH", at(bFrom.plusDays(4), 11));
		collect(aFrom, aFrom.plusDays(9));
		collect(bFrom, bFrom.plusDays(9));
		return new Seed(s, aFrom, aFrom.plusDays(9), bFrom, bFrom.plusDays(9));
	}

	@Test
	void twoPeriodsUsePopulationVisitorsPeriodRatesAveragesAndDistinguishZeroBase() throws Exception {
		var owner = createUser("pc_owner1");
		Seed d = seedTwoPeriods(owner, "pc1");
		String json = cmp(owner, q(d.bFrom(), d.bTo(), d.aFrom(), d.aTo())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.compare.mode").value("CUSTOM"))
			.andExpect(jsonPath("$.data.compare.current.days").value(10))
			.andExpect(jsonPath("$.data.compare.base.days").value(10))
			.andExpect(jsonPath("$.data.compare.overlapping").value(false))
			.andExpect(jsonPath("$.data.dashboard.period.from").value(d.bFrom().toString()))
			.andExpect(jsonPath("$.data.dashboard.previousPeriod.from").value(d.aFrom().toString()))
			.andReturn().getResponse().getContentAsString();
		var views = row(json, "상세 조회(공식)");
		assertThat(views).containsEntry("cur", 4).containsEntry("prev", 3).containsEntry("changeKind", "COMPUTED")
			.containsEntry("changePct", 33.3).containsEntry("curAvg", 0.4).containsEntry("prevAvg", 0.3);
		// 기준 0이면 변화율을 계산하지 않는다
		var launches = row(json, "이용하기 클릭 수(공식)");
		assertThat(launches).containsEntry("cur", 2).containsEntry("prev", 0).containsEntry("changeKind", "BASE_ZERO");
		assertThat(launches.get("changePct")).isNull();
		assertThat(row(json, "신규 추천")).containsEntry("changeKind", "BOTH_ZERO");
		// 순방문자는 각 기간의 실제 모집단에서 중복 제거(A: v1 이틀 + v2 = 2명, 일별 합산이면 3)
		var uv = row(json, "순방문자(상세 방문, 동의 기반)");
		assertThat(uv).containsEntry("cur", 4).containsEntry("prev", 2).containsEntry("curKind", "VALUE");
		// 전환율은 각 기간의 분자·분모(B: 상세 방문 4쌍 중 1쌍, A: 3쌍 중 0쌍)로 계산하고 %p 차이로 비교
		var conv = row(json, "상세 방문 후 이용하기 전환율(%)");
		assertThat(conv).containsEntry("cur", 25.0).containsEntry("prev", 0.0).containsEntry("changeKind", "POINTS")
			.containsEntry("changePoints", 25.0).containsEntry("basis", "1 / 4");
		assertThat(conv.get("curAvg")).isNull();
	}

	@Test
	void screenCsvAndPdfUseTheSameConditionsAndNumbers() throws Exception {
		var owner = createUser("pc_owner2");
		Seed d = seedTwoPeriods(owner, "pc2");
		String query = q(d.bFrom(), d.bTo(), d.aFrom(), d.aTo());
		String json = cmp(owner, query).andReturn().getResponse().getContentAsString();
		var res = mvc.perform(get("/api/creator-analytics/report?format=csv&" + query).with(as(owner))).andExpect(status().isOk())
			.andReturn().getResponse();
		String csv = new String(res.getContentAsByteArray(), StandardCharsets.UTF_8);
		List<Map<String, Object>> rows = JsonPath.read(json, "$.data.rows");
		assertThat(rows).isNotEmpty();
		for (var r : rows) {
			String line = csvName((String) r.get("name")) + "," + r.get("cur") + "," + r.get("prev") + ",";
			assertThat(csv).as(line).contains(line);
			if (r.get("changePct") != null) {
				assertThat(csv).contains(line + r.get("changePct") + ",");
			}
		}
		assertThat(csv).contains("기간 A(기준) 집계 범위(KST)," + d.aFrom() + " ~ " + d.aTo() + " (10일)")
			.contains("기간 B(현재) 집계 범위(KST)," + d.bFrom() + " ~ " + d.bTo() + " (10일)")
			.contains("기간 B(현재),기간 A(기준)").contains("[월별 전체 성과 추이").contains("[성과 인사이트").contains("[인사이트 제공 제한]")
			.contains("[유입 분류별 상세 방문").contains("기준값 0(변화율 계산 안 함)");
		// 월별 추이 행도 화면과 같은 값
		List<Map<String, Object>> months = JsonPath.read(json, "$.data.compare.monthly");
		assertThat(months).hasSize(12);
		long total = 0;
		for (var m : months) {
			total += ((Number) ((Map<?, ?>) ((Map<?, ?>) m.get("values")).get("views")).get("value")).longValue();
		}
		assertThat(total).isEqualTo(7);
		// 한 번 더 요청하면 같은 조건 표 구성으로 PDF가 만들어진다
		byte[] pdf = mvc.perform(get("/api/creator-analytics/report?format=pdf&equalDays=true&" + query).with(as(owner)))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		PdfReader reader = new PdfReader(pdf);
		StringBuilder text = new StringBuilder();
		PdfTextExtractor extractor = new PdfTextExtractor(reader);
		for (int p = 1; p <= reader.getNumberOfPages(); p++) {
			text.append(extractor.getTextFromPage(p)).append('\n');
		}
		assertThat(text.toString()).contains("요약 지표와 두 기간 비교").contains("기간 A(기준)").contains("월별 전체 성과 추이")
			.contains("성과 인사이트").contains("유입 분류").contains("동일 일수 비교").doesNotContain("NaN");
		reader.close();
	}

	@Test
	void inProgressMonthIsClippedToTodayAndEqualDaysTrimsTheLongerPeriod() throws Exception {
		var owner = createUser("pc_owner3");
		createService(owner, "https://example.com/pc3");
		LocalDate today = LocalDate.now(KST);
		LocalDate first = today.withDayOfMonth(1);
		LocalDate last = first.plusMonths(1).minusDays(1);
		LocalDate baseFirst = first.minusMonths(1);
		LocalDate baseLast = first.minusDays(1);
		int elapsed = today.getDayOfMonth();
		int baseLen = baseLast.getDayOfMonth();
		cmp(owner, q(first, last, baseFirst, baseLast)).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.compare.current.requestedDays").value(last.getDayOfMonth()))
			.andExpect(jsonPath("$.data.compare.current.days").value(elapsed))
			.andExpect(jsonPath("$.data.compare.current.to").value(today.toString()))
			.andExpect(jsonPath("$.data.compare.current.inProgress").value(last.isAfter(today)))
			.andExpect(jsonPath("$.data.compare.base.days").value(baseLen))
			.andExpect(jsonPath("$.data.compare.base.inProgress").value(false))
			.andExpect(jsonPath("$.data.compare.equalDays").value(false));
		int n = Math.min(elapsed, baseLen);
		cmp(owner, q(first, last, baseFirst, baseLast) + "&equalDays=true").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.compare.current.days").value(n))
			.andExpect(jsonPath("$.data.compare.base.days").value(n))
			.andExpect(jsonPath("$.data.compare.base.to").value(baseFirst.plusDays(n - 1L).toString()))
			.andExpect(jsonPath("$.data.compare.base.trimmedForEqualDays").value(baseLen > n))
			.andExpect(jsonPath("$.data.compare.current.trimmedForEqualDays").value(elapsed > n))
			.andExpect(jsonPath("$.data.compare.equalDays").value(true))
			// 두 기간은 같은 일수로 집계된다
			.andExpect(jsonPath("$.data.dashboard.period.days").value(n))
			.andExpect(jsonPath("$.data.dashboard.previousPeriod.days").value(n));
		// 길이가 다른 두 기간(7일 vs 3일)은 실제 길이를 그대로 표시한다
		cmp(owner, q(today.minusDays(6), today, today.minusDays(40), today.minusDays(38))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.compare.current.days").value(7)).andExpect(jsonPath("$.data.compare.base.days").value(3));
	}

	@Test
	void defaultKeepsPreviousEqualLengthComparisonAndRowsAreStillProduced() throws Exception {
		var owner = createUser("pc_owner4");
		createService(owner, "https://example.com/pc4");
		LocalDate today = LocalDate.now(KST);
		cmp(owner, "from=" + today.minusDays(9) + "&to=" + today).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.compare.mode").value("PREVIOUS"))
			.andExpect(jsonPath("$.data.compare.base.from").value(today.minusDays(19).toString()))
			.andExpect(jsonPath("$.data.compare.base.to").value(today.minusDays(10).toString()))
			.andExpect(jsonPath("$.data.rows.length()").value(org.hamcrest.Matchers.greaterThan(10)))
			.andExpect(jsonPath("$.data.compare.monthly.length()").value(12));
		mvc.perform(get("/api/creator-analytics/compare?trendMonths=3").with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.compare.monthly.length()").value(3))
			.andExpect(jsonPath("$.data.compare.monthly[2].month").value(java.time.YearMonth.from(today).toString()));
	}

	@Test
	void notCollectedAndOutOfRetentionAreNotZeroAndNotComparable() throws Exception {
		var owner = createUser("pc_owner5");
		long s = createService(owner, "https://example.com/pc5").getId();
		LocalDate today = LocalDate.now(KST);
		// 기간 B: 수집·방문 있음
		LocalDate bFrom = today.minusDays(9);
		visit(s, at(bFrom.plusDays(1), 10), UUID.randomUUID().toString(), "direct");
		collect(bFrom, bFrom.plusDays(8));
		// 기간 A1: 수집 기록 없음(실제 공식 조회 0건과 구분)
		LocalDate a1 = today.minusDays(300);
		String json = cmp(owner, q(bFrom, today.minusDays(1), a1, a1.plusDays(8))).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();
		var uv = row(json, "순방문자(상세 방문, 동의 기반)");
		assertThat(uv).containsEntry("prevKind", "NOT_COLLECTED").containsEntry("prev", "미수집").containsEntry("changeKind", "NOT_COMPARABLE");
		assertThat(uv.get("changePct")).isNull();
		// 공식 조회는 수집 여부와 무관하게 실제 0건이다
		assertThat(row(json, "상세 조회(공식)")).containsEntry("prevKind", "VALUE").containsEntry("prev", 0);
		// 기간 A2: 수집은 있었지만 원본 보관(13개월)을 지나 중복 제거 불가
		LocalDate a2 = today.minusDays(460);
		visit(s, at(a2.plusDays(1), 10), UUID.randomUUID().toString(), "direct");
		collect(a2, a2.plusDays(8));
		json = cmp(owner, q(bFrom, today.minusDays(1), a2, a2.plusDays(8))).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();
		uv = row(json, "순방문자(상세 방문, 동의 기반)");
		assertThat(uv).containsEntry("prevKind", "OUT_OF_RETENTION").containsEntry("prev", "보관 범위 밖")
			.containsEntry("changeKind", "NOT_COMPARABLE");
		// 보관 범위 밖 사유는 CSV에도 같은 문구로 나온다
		String csv = new String(mvc.perform(get("/api/creator-analytics/report?format=csv&" + q(bFrom, today.minusDays(1), a2, a2.plusDays(8)))
			.with(as(owner))).andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(csv).contains("\"순방문자(상세 방문, 동의 기반)\",1,보관 범위 밖,,").contains("비교 불가(값 없음)");
	}

	@Test
	void sourcesAreGroupedIntoGeneralSearchAiSearchSnsAndUnverifiedWithPerGroupDistinctVisitors() throws Exception {
		var owner = createUser("pc_owner6");
		long s = createService(owner, "https://example.com/pc6").getId();
		LocalDate today = LocalDate.now(KST);
		LocalDate day = today.minusDays(3);
		String v = UUID.randomUUID().toString();
		visit(s, at(day, 10), v, "google");
		visit(s, at(day, 11), v, "google");
		visit(s, at(day, 12), UUID.randomUUID().toString(), "naver");
		visit(s, at(day, 13), UUID.randomUUID().toString(), "chatgpt");
		visit(s, at(day, 14), UUID.randomUUID().toString(), "perplexity");
		visit(s, at(day, 15), UUID.randomUUID().toString(), "instagram");
		visit(s, at(day, 16), UUID.randomUUID().toString(), "external");
		visit(s, at(day, 17), UUID.randomUUID().toString(), "direct");
		collect(day, day);
		String json = mvc.perform(get("/api/creator-analytics/dashboard?from=" + today.minusDays(6) + "&to=" + today).with(as(owner)))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		Map<String, Map<String, Object>> groups = new java.util.HashMap<>();
		List<Map<String, Object>> list = JsonPath.read(json, "$.data.current.sources.groups");
		list.forEach(g -> groups.put((String) g.get("category"), g));
		assertThat(groups.get("GENERAL_SEARCH")).containsEntry("events", 3).containsEntry("visitors", 2);
		assertThat(groups.get("AI_SEARCH")).containsEntry("events", 2).containsEntry("visitors", 2);
		assertThat(groups.get("SNS")).containsEntry("events", 1);
		assertThat(groups.get("UNVERIFIED")).containsEntry("events", 1);
		assertThat(groups.get("DIRECT")).containsEntry("events", 1);
		List<Map<String, Object>> rows = JsonPath.read(json, "$.data.current.sources.rows");
		assertThat(rows.stream().filter(r -> r.get("source").equals("chatgpt")).findFirst().orElseThrow()).containsEntry("category", "AI_SEARCH");
		assertThat(rows.stream().filter(r -> r.get("source").equals("google")).findFirst().orElseThrow()).containsEntry("category", "GENERAL_SEARCH");
		// CSV에도 같은 분류가 나온다
		String csv = new String(mvc.perform(get("/api/creator-analytics/report?format=csv&from=" + today.minusDays(6) + "&to=" + today)
			.with(as(owner))).andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(csv).contains("chatgpt,1,1,AI 검색,ChatGPT").contains("google,2,1,일반 검색,구글").contains("일반 검색,3,2,");
	}

	@Test
	void monthlyTrendShowsOfficialTotalsAndPopulationVisitorsPerMonth() throws Exception {
		var owner = createUser("pc_owner7");
		long s = createService(owner, "https://example.com/pc7").getId();
		LocalDate today = LocalDate.now(KST);
		LocalDate prevMonthDay = today.withDayOfMonth(1).minusDays(2);
		String v = UUID.randomUUID().toString();
		visit(s, at(prevMonthDay, 10), v, "direct");
		visit(s, at(prevMonthDay.minusDays(1), 10), v, "direct");
		officialRow(s, "LAUNCH", at(prevMonthDay, 12));
		collect(prevMonthDay.minusDays(1), prevMonthDay);
		String json = cmp(owner, "trendMonths=3").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String ym = java.time.YearMonth.from(prevMonthDay).toString();
		List<Map<String, Object>> month = JsonPath.read(json, "$.data.compare.monthly[?(@.month=='" + ym + "')]");
		assertThat(month).hasSize(1);
		var values = (Map<?, ?>) month.get(0).get("values");
		// 같은 방문자가 두 번 와도 월 순방문자는 1(날짜별 합산 아님)
		assertThat(((Map<?, ?>) values.get("visitors")).get("value")).isEqualTo(1);
		assertThat(((Map<?, ?>) values.get("launches")).get("value")).isEqualTo(1);
		// 마지막 달은 진행 중이면 오늘까지로 표시
		List<Map<String, Object>> all = JsonPath.read(json, "$.data.compare.monthly");
		var lastPoint = all.get(all.size() - 1);
		assertThat(lastPoint.get("to")).isEqualTo(today.toString());
		assertThat(lastPoint.get("inProgress")).isEqualTo(today.lengthOfMonth() != today.getDayOfMonth());
	}

	@Test
	void collectionScopeComparesLikesAndClicksWithPeriodsOfDifferentLength() throws Exception {
		var owner = createUser("pc_owner8");
		var fan = createUser("pc_fan8");
		var stranger = createUser("pc_stranger8");
		em.flush();
		long col = jdbc.queryForObject("""
				insert into collections (owner_user_id, title, summary, visibility, created_by) values (?, '모음', '요약', 'PUBLIC', ?)
				returning collection_id""", Long.class, owner.getId(), owner.getId());
		LocalDate today = LocalDate.now(KST);
		jdbc.update("insert into collection_likes (collection_id, user_id, created_at) values (?, ?, ?)", col, fan.getId(),
				Timestamp.from(at(today.minusDays(3), 10)));
		String json = cmp(owner, "scope=collection&collectionId=" + col + "&" + q(today.minusDays(6), today, today.minusDays(40), today.minusDays(38)))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.compare.base.days").value(3))
			.andExpect(jsonPath("$.data.compare.current.days").value(7)).andReturn().getResponse().getContentAsString();
		var likes = row(json, "컬렉션 좋아요(기간 내 신규, 현재 유지 중인 것)");
		assertThat(likes).containsEntry("cur", 1).containsEntry("prev", 0).containsEntry("changeKind", "BASE_ZERO");
		assertThat(likes.get("curAvg")).isEqualTo(0.1);
		cmp(owner, "scope=collection&collectionId=" + col + "&trendMonths=2").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.compare.monthly.length()").value(2))
			.andExpect(jsonPath("$.data.compare.monthly[1].values.newLikes").exists());
		// 남의 컬렉션은 존재하지 않는 것과 같다
		cmp(stranger, "scope=collection&collectionId=" + col).andExpect(status().isNotFound());
		cmp(owner, "scope=collection").andExpect(status().isBadRequest());
	}

	@Test
	void permissionsLimitsAndInvalidRequestsKeepExistingPolicies() throws Exception {
		var owner = createUser("pc_owner9");
		var member = createUser("pc_member9");
		var stranger = createUser("pc_stranger9");
		long mine = createService(owner, "https://example.com/pc9").getId();
		long team = createTeam(owner, "pc_team9");
		addTeamMember(team, member, "MEMBER");
		long teamSvc = createTeamService(team, owner, "https://example.com/pc9t").getId();
		em.flush();
		LocalDate today = LocalDate.now(KST);
		String range = "from=" + today.minusDays(9) + "&to=" + today;
		mvc.perform(get("/api/creator-analytics/compare?" + range)).andExpect(status().isUnauthorized());
		cmp(stranger, range + "&serviceIds=" + mine).andExpect(status().isNotFound());
		cmp(owner, range + "&serviceIds=" + teamSvc).andExpect(status().isForbidden());
		cmp(member, range + "&serviceIds=" + teamSvc).andExpect(status().isForbidden());
		// 개인 프로필과 알 수 없는 범위에는 새 비교를 적용하지 않는다
		cmp(owner, "scope=profile&" + range).andExpect(status().isBadRequest());
		cmp(owner, "scope=team&" + range).andExpect(status().isBadRequest());
		// 기준 기간은 시작·종료를 함께 줘야 하고, 잘못된 범위·366일 초과·미래 시작·추이 개월 범위를 거절한다
		cmp(owner, range + "&baseFrom=" + today.minusDays(30)).andExpect(status().isBadRequest());
		cmp(owner, "from=" + today + "&to=" + today.minusDays(1)).andExpect(status().isBadRequest());
		cmp(owner, "from=" + today.minusDays(366) + "&to=" + today).andExpect(status().isBadRequest());
		cmp(owner, q(today.minusDays(9), today, today.minusDays(400), today.minusDays(30))).andExpect(status().isBadRequest());
		cmp(owner, "from=" + today.plusDays(1) + "&to=" + today.plusDays(5)).andExpect(status().isBadRequest());
		cmp(owner, range + "&trendMonths=0").andExpect(status().isBadRequest());
		cmp(owner, range + "&trendMonths=25").andExpect(status().isBadRequest());
		cmp(owner, range + "&trendMonths=24").andExpect(status().isOk());
		// 366일 한 기간은 허용
		cmp(owner, "from=" + today.minusDays(365) + "&to=" + today).andExpect(status().isOk());
		// 리포트도 같은 권한·검증
		mvc.perform(get("/api/creator-analytics/report?format=csv&serviceIds=" + teamSvc + "&" + range).with(as(member))).andExpect(status().isForbidden());
		mvc.perform(get("/api/creator-analytics/report?format=csv&serviceIds=" + mine + "&" + range).with(as(stranger))).andExpect(status().isNotFound());
		mvc.perform(get("/api/creator-analytics/report?format=csv&" + range + "&baseFrom=" + today.minusDays(30)).with(as(owner)))
			.andExpect(status().isBadRequest());
	}

	@Test
	void compareRequestsAreRateLimitedPerMember() throws Exception {
		var owner = createUser("pc_owner10");
		var other = createUser("pc_other10");
		createService(owner, "https://example.com/pc10");
		createService(other, "https://example.com/pc10b");
		for (int i = 0; i < 20; i++) {
			cmp(owner, "trendMonths=1").andExpect(status().isOk());
		}
		cmp(owner, "trendMonths=1").andExpect(status().isTooManyRequests());
		// 한도는 회원별이다
		cmp(other, "trendMonths=1").andExpect(status().isOk());
	}

	@Test
	void profileDashboardAndReportAreUnchangedByComparisonParameters() throws Exception {
		var owner = createUser("pc_owner11");
		LocalDate today = LocalDate.now(KST);
		String q = "scope=profile&from=" + today.minusDays(5) + "&to=" + today;
		mvc.perform(get("/api/creator-analytics/dashboard?" + q).with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.scope").value("PROFILE"));
		String csv = new String(mvc.perform(get("/api/creator-analytics/report?format=csv&" + q).with(as(owner))).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(csv).contains("프로필 조회(동의 기반)").contains("비교 기간(직전 동일 길이)").doesNotContain("[월별 전체 성과 추이");
	}

}
