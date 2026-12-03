package com.webter.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.analytics.service.AnalyticsJobs;
import com.webter.domain.user.entity.User;
import com.webter.domain.user.service.AccountService;
import com.webter.global.security.SessionPrincipal;
import java.time.Instant;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// P0-5 자체 분석: 동의·공개 대상·제작자 제외·멱등·집계·보관·권한·컬렉션 인기. 각 테스트는 롤백된다.
@TestPropertySource(properties = "app.analytics.enabled=true")
class AnalyticsApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	AnalyticsJobs jobs;

	@Autowired
	AccountService accounts;

	static final String SESSION = "11111111-1111-4111-8111-111111111111";
	static final String VISITOR = "22222222-2222-4222-8222-222222222222";

	RequestPostProcessor as(User user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()),
				null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	ResultActions send(MockHttpServletRequestBuilder b, User user, String body, String ip) throws Exception {
		b = b.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body).with(r -> {
			r.setRemoteAddr(ip);
			return r;
		});
		if (user != null) {
			b = b.with(as(user));
		}
		return mvc.perform(b);
	}

	static String event(String type, String targetType, String targetId, String extra) {
		return "{\"eventId\":\"" + UUID.randomUUID() + "\",\"type\":\"" + type + "\",\"targetType\":\"" + targetType
				+ "\",\"targetId\":\"" + targetId + "\",\"entrySource\":\"instagram\",\"previousSource\":\"search\"" + extra + "}";
	}

	static String batch(boolean consent, String... events) {
		return batchIn(SESSION, consent, events);
	}

	static String batchIn(String session, boolean consent, String... events) {
		return "{\"consent\":" + consent + ",\"visitorKey\":\"" + VISITOR + "\",\"sessionId\":\"" + session
				+ "\",\"events\":[" + String.join(",", events) + "]}";
	}

	long collection(User owner, Long team, String visibility, String moderation) {
		em.flush();
		Number id = (Number) em.createNativeQuery("""
				insert into collections (owner_user_id, owner_team_id, title, summary, visibility, moderation_status, created_by)
				values (:u, :t, '모음', '요약', :v, :m, :c) returning collection_id""")
			.setParameter("u", team == null ? owner.getId() : null)
			.setParameter("t", team)
			.setParameter("v", visibility)
			.setParameter("m", moderation)
			.setParameter("c", owner.getId())
			.getSingleResult();
		return id.longValue();
	}

	void addItem(long collection, long service) {
		em.createNativeQuery("insert into collection_items (collection_id, service_id, position) values (:c, :s, 0)")
			.setParameter("c", collection)
			.setParameter("s", service)
			.executeUpdate();
	}

	long count(String where) {
		return jdbc.queryForObject("select count(*) from analytics_events where " + where, Long.class);
	}

	@Test
	void rejectsMissingConsentAndInvalidEvents() throws Exception {
		var owner = createUser("an_owner1");
		long col = collection(owner, null, "PUBLIC", "NORMAL");
		send(post("/api/analytics/events"), null, batch(false, event("collection_viewed", "COLLECTION", "" + col, "")), "203.0.113.1")
			.andExpect(status().isBadRequest());
		send(post("/api/analytics/events"), null, batch(true, event("unknown_type", "COLLECTION", "" + col, "")), "203.0.113.1")
			.andExpect(status().isBadRequest());
		// 서비스 전용 이벤트를 컬렉션에 보내면 거부한다
		send(post("/api/analytics/events"), null, batch(true, event("service_impression", "COLLECTION", "" + col, "")),
				"203.0.113.1").andExpect(status().isBadRequest());
		// 공유 이벤트에는 공유 수단이 필요하다
		send(post("/api/analytics/events"), null, batch(true, event("qr_downloaded", "COLLECTION", "" + col, "")), "203.0.113.1")
			.andExpect(status().isBadRequest());
		assertThat(count("true")).isZero();
	}

	@Test
	void storesPublicTargetsOnceAndSkipsPrivateOnes() throws Exception {
		var owner = createUser("an_owner2");
		long pub = collection(owner, null, "PUBLIC", "NORMAL");
		long priv = collection(owner, null, "PRIVATE", "NORMAL");
		long hidden = collection(owner, null, "PUBLIC", "TEMP_HIDDEN");
		String e1 = event("collection_viewed", "COLLECTION", "" + pub, "");
		send(post("/api/analytics/events"), null, batch(true, e1,
				event("collection_viewed", "COLLECTION", "" + priv, ""), event("collection_viewed", "COLLECTION", "" + hidden, "")),
				"203.0.113.2").andExpect(status().isOk()).andExpect(jsonPath("$.data.accepted").value(1));
		// 같은 이벤트 ID를 다시 보내도 한 번만 저장한다
		send(post("/api/analytics/events"), null, batch(true, e1), "203.0.113.2").andExpect(jsonPath("$.data.accepted").value(0));
		assertThat(count("target_type = 'COLLECTION' and target_id = '" + pub + "'")).isEqualTo(1);
		assertThat(count("target_id in ('" + priv + "', '" + hidden + "')")).isZero();
	}

	@Test
	void marksMakersAndTeamMembersExcludedFromOfficialAggregate() throws Exception {
		var owner = createUser("an_owner3");
		var member = createUser("an_member3");
		var other = createUser("an_other3");
		long team = createTeam(owner, "an_team3");
		addTeamMember(team, member, "MEMBER");
		long col = collection(owner, team, "PUBLIC", "NORMAL");
		send(post("/api/analytics/events"), member, batch(true, event("collection_viewed", "COLLECTION", "" + col, "")), "203.0.113.3")
			.andExpect(status().isOk());
		// 한 세션은 한 회원만 쓴다(다른 회원은 자기 세션을 쓴다)
		send(post("/api/analytics/events"), other, batchIn("44444444-4444-4444-8444-444444444444", true,
				event("collection_viewed", "COLLECTION", "" + col, "")), "203.0.113.3")
			.andExpect(status().isOk());
		assertThat(count("excluded and exclusion_reason = 'MAKER'")).isEqualTo(1);
		assertThat(count("not excluded")).isEqualTo(1);
		jobs.aggregateDay(LocalDate.now(java.time.ZoneId.of("Asia/Seoul")));
		assertThat(jdbc.queryForObject(
				"select coalesce(sum(events), 0) from analytics_daily where target_id = ? and metric = 'collection_viewed'",
				Long.class, "" + col)).isEqualTo(1);
	}

	@Test
	void ignoresBotsAndLinksOnlyCurrentSessionOnLogin() throws Exception {
		var owner = createUser("an_owner4");
		var viewer = createUser("an_viewer4");
		long col = collection(owner, null, "PUBLIC", "NORMAL");
		mvc.perform(post("/api/analytics/events").with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.header("User-Agent", "Googlebot/2.1")
			.content(batch(true, event("collection_viewed", "COLLECTION", "" + col, "")))).andExpect(status().isOk());
		assertThat(count("true")).isZero();
		send(post("/api/analytics/events"), null, batch(true, event("collection_viewed", "COLLECTION", "" + col, "")), "203.0.113.4");
		// 다른 세션의 비회원 기록은 로그인해도 연결하지 않는다
		jdbc.update("""
				insert into analytics_events (event_id, event_type, target_type, target_id, occurred_at, visitor_key, session_id,
				  entry_source, previous_source) values (?, 'collection_viewed', 'COLLECTION', ?, now(), ?, ?, 'direct', 'direct')""",
				UUID.randomUUID(), "" + col, VISITOR, "33333333-3333-4333-8333-333333333333");
		send(post("/api/analytics/events"), viewer, batch(true, event("collection_viewed", "COLLECTION", "" + col, "")), "203.0.113.4");
		assertThat(count("user_id = '" + viewer.getId() + "'")).isEqualTo(2);
		assertThat(count("session_id = '33333333-3333-4333-8333-333333333333' and user_id is null")).isEqualTo(1);
	}

	@Test
	void reportPermissionsFollowCurrentRole() throws Exception {
		var owner = createUser("an_owner5");
		var member = createUser("an_member5");
		var stranger = createUser("an_stranger5");
		long team = createTeam(owner, "an_team5");
		addTeamMember(team, member, "MEMBER");
		long col = collection(owner, team, "PUBLIC", "NORMAL");
		long svc = createTeamService(team, owner, "https://example.com/an5").getId();
		String q = "?from=" + LocalDate.now().minusDays(1) + "&to=" + LocalDate.now();
		// P1-Q202: 팀 소유 서비스·컬렉션의 상세 분석은 보류라 소유자·관리자·팀원 모두 대상이 없는 것과 같은 응답을 받는다
		mvc.perform(get("/api/analytics/COLLECTION/" + col + "/daily" + q).with(as(owner))).andExpect(status().isNotFound());
		mvc.perform(get("/api/analytics/COLLECTION/" + col + "/daily" + q).with(as(member))).andExpect(status().isNotFound());
		mvc.perform(get("/api/analytics/SERVICE/" + svc + "/daily" + q).with(as(owner))).andExpect(status().isNotFound());
		mvc.perform(get("/api/analytics/SERVICE/" + svc + "/daily" + q).with(as(member))).andExpect(status().isNotFound());
		mvc.perform(get("/api/analytics/SERVICE/" + svc + "/daily" + q).with(as(stranger))).andExpect(status().isNotFound());
		mvc.perform(get("/api/analytics/SERVICE/" + svc + "/daily" + q)).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/analytics/services/metrics?serviceIds=" + svc + "&from=" + LocalDate.now().minusDays(1) + "&to="
				+ LocalDate.now()).with(as(owner))).andExpect(status().isNotFound());
		mvc.perform(get("/api/analytics/TEAM/" + team + "/daily" + q).with(as(owner))).andExpect(status().isNotFound());
		// 개인 소유 서비스·컬렉션은 소유자만 볼 수 있다
		long personalSvc = createService(owner, "https://example.com/an5-personal").getId();
		mvc.perform(get("/api/analytics/SERVICE/" + personalSvc + "/daily" + q).with(as(owner))).andExpect(status().isOk());
		mvc.perform(get("/api/analytics/SERVICE/" + personalSvc + "/daily" + q).with(as(member))).andExpect(status().isNotFound());
		long personalCol = collection(owner, null, "PUBLIC", "NORMAL");
		mvc.perform(get("/api/analytics/COLLECTION/" + personalCol + "/daily" + q).with(as(owner))).andExpect(status().isOk());
		mvc.perform(get("/api/analytics/COLLECTION/" + personalCol + "/daily" + q).with(as(member))).andExpect(status().isNotFound());
		// 개인 프로필은 본인만, 팀 프로필은 보류라 팀원도 막는다
		mvc.perform(get("/api/analytics/PROFILE/" + owner.getId() + "/daily" + q).with(as(member))).andExpect(status().isNotFound());
		mvc.perform(get("/api/analytics/PROFILE/" + owner.getId() + "/daily" + q).with(as(owner))).andExpect(status().isOk());
	}

	@Test
	void collectionServiceClicksCountOncePerValidMoveAndDrivePopularity() throws Exception {
		var owner = createUser("an_owner6");
		var visitor = createUser("an_visitor6");
		long svc = createService(owner, "https://example.com/an6").getId();
		long a = collection(owner, null, "PUBLIC", "NORMAL");
		long b = collection(owner, null, "PUBLIC", "NORMAL");
		addItem(a, svc);
		addItem(b, svc);
		String body = "{\"serviceId\":" + svc + "}";
		// 제작자의 이동은 점수에서 제외한다
		send(post("/api/collections/" + a + "/service-clicks"), owner, body, "203.0.113.6").andExpect(status().isOk());
		// 컬렉션에 없는 서비스·없는 컬렉션은 거부한다
		send(post("/api/collections/" + a + "/service-clicks"), visitor, "{\"serviceId\":999999}", "203.0.113.6")
			.andExpect(status().isNotFound());
		for (int i = 0; i < 12; i++) {
			send(post("/api/collections/" + b + "/service-clicks"), visitor, body, "203.0.113.6").andExpect(status().isOk());
		}
		// 1분 10회를 넘긴 이동은 제외한다
		assertThat(jdbc.queryForObject("select service_click_count from collections where collection_id = ?", Long.class, b))
			.isEqualTo(10);
		assertThat(jdbc.queryForObject("select service_click_count from collections where collection_id = ?", Long.class, a))
			.isZero();
		mvc.perform(get("/api/collections?sort=POPULAR")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[0].id").value("" + b));
	}

	@Test
	void retentionRemovesExpiredAndOrphanRecordsOnly() {
		var owner = createUser("an_owner7");
		long col = collection(owner, null, "PUBLIC", "NORMAL");
		String insert = """
				insert into analytics_events (event_id, event_type, target_type, target_id, occurred_at, received_at, visitor_key,
				  session_id, entry_source, previous_source) values (?, 'collection_viewed', 'COLLECTION', ?, now(), ?, ?, ?, 'direct', 'direct')""";
		var old = java.sql.Timestamp.from(Instant.now().minusSeconds(14L * 31 * 24 * 3600));
		var fresh = java.sql.Timestamp.from(Instant.now());
		jdbc.update(insert, UUID.randomUUID(), "" + col, old, VISITOR, SESSION);
		jdbc.update(insert, UUID.randomUUID(), "" + col, fresh, VISITOR, SESSION);
		jdbc.update(insert, UUID.randomUUID(), "987654321", fresh, VISITOR, SESSION);
		assertThat(jobs.retain(Instant.now())).isEqualTo(2);
		assertThat(count("true")).isEqualTo(1);
	}

	@Test
	void withdrawalAnonymizesAnalyticsAndRemovesOwnProfileRecords() {
		var owner = createUser("an_owner8");
		var leaver = createUser("an_leaver8");
		long col = collection(owner, null, "PUBLIC", "NORMAL");
		jdbc.update("""
				insert into analytics_events (event_id, event_type, target_type, target_id, occurred_at, visitor_key, user_id,
				  session_id, entry_source, previous_source) values (?, 'collection_viewed', 'COLLECTION', ?, now(), ?, ?, ?, 'direct', 'direct')""",
				UUID.randomUUID(), "" + col, VISITOR, leaver.getId(), SESSION);
		jdbc.update("""
				insert into analytics_events (event_id, event_type, target_type, target_id, occurred_at, session_id, entry_source,
				  previous_source) values (?, 'profile_viewed', 'PROFILE', ?, now(), ?, 'direct', 'direct')""",
				UUID.randomUUID(), leaver.getId().toString(), SESSION);
		flushAndClear();
		accounts.withdraw(leaver.getId());
		assertThat(count("user_id is not null or visitor_key is not null")).isZero();
		assertThat(count("target_type = 'PROFILE'")).isZero();
		assertThat(count("target_type = 'COLLECTION'")).isEqualTo(1);
	}

	@Test
	void malformedEventsGetBadRequestNotServerError() throws Exception {
		var owner = createUser("an_owner9");
		long col = collection(owner, null, "PUBLIC", "NORMAL");
		String noSource = "{\"eventId\":\"" + UUID.randomUUID() + "\",\"type\":\"collection_viewed\",\"targetType\":\"COLLECTION\",\"targetId\":\"" + col + "\"}";
		send(post("/api/analytics/events"), null, batch(true, noSource), "203.0.113.9").andExpect(status().isBadRequest());
		send(post("/api/analytics/events"), null, batch(true, "null"), "203.0.113.9").andExpect(status().isBadRequest());
		// 앞자리 0은 표준 형태로 바꿔 같은 대상으로 저장하고, 부호가 붙은 값은 거부한다
		send(post("/api/analytics/events"), null, batch(true, event("collection_viewed", "COLLECTION", "0" + col, "")), "203.0.113.9")
			.andExpect(status().isOk());
		assertThat(count("target_id = '" + col + "'")).isEqualTo(1);
		send(post("/api/analytics/events"), null, batch(true, event("collection_viewed", "COLLECTION", "+" + col, "")), "203.0.113.9")
			.andExpect(status().isBadRequest());
	}

	@Test
	void loggingInAfterBrowsingOwnAssetMarksEarlierEventsExcluded() throws Exception {
		var owner = createUser("an_owner10");
		long col = collection(owner, null, "PUBLIC", "NORMAL");
		send(post("/api/analytics/events"), null, batch(true, event("collection_viewed", "COLLECTION", "" + col, "")), "203.0.113.10");
		assertThat(count("not excluded")).isEqualTo(1);
		send(post("/api/analytics/events"), owner, batch(true, event("collection_viewed", "COLLECTION", "" + col, "")), "203.0.113.10");
		assertThat(count("not excluded")).isZero();
	}

	@Test
	void sameServiceClicksAreCappedPerHourAndLimitedRowsAreNotStored() throws Exception {
		var owner = createUser("an_owner11");
		var visitor = createUser("an_visitor11");
		long svc = createService(owner, "https://example.com/an11").getId();
		long col = collection(owner, null, "PUBLIC", "NORMAL");
		addItem(col, svc);
		String body = "{\"serviceId\":" + svc + "}";
		for (int i = 0; i < 25; i++) {
			jdbc.update("update collection_service_clicks set created_at = created_at - interval '2 minutes' where collection_id = ?", col);
			send(post("/api/collections/" + col + "/service-clicks"), visitor, body, "203.0.113.11").andExpect(status().isOk());
		}
		assertThat(jdbc.queryForObject("select service_click_count from collections where collection_id = ?", Long.class, col))
			.isEqualTo(20);
		assertThat(jdbc.queryForObject("select count(*) from collection_service_clicks where collection_id = ?", Long.class, col))
			.isEqualTo(20);
	}

	@Test
	void acceptsVerifiedSearchAndAiSourcesAndRejectsUnlistedValuesWithoutStoringUrlsOrQueries() throws Exception {
		var owner = createUser("an_src_owner");
		long col = collection(owner, null, "PUBLIC", "NORMAL");
		int n = 0;
		for (String source : List.of("google", "naver", "bing", "daum", "duckduckgo", "chatgpt", "perplexity", "gemini", "claude", "copilot",
				"instagram", "external", "direct")) {
			String e = event("collection_viewed", "COLLECTION", "" + col, "").replace("\"entrySource\":\"instagram\"",
					"\"entrySource\":\"" + source + "\"");
			send(post("/api/analytics/events"), null, batchIn(UUID.randomUUID().toString(), true, e), "203.0.113." + (100 + n++))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.accepted").value(1));
		}
		assertThat(count("entry_source in ('chatgpt','perplexity','gemini','claude','copilot')")).isEqualTo(5);
		assertThat(count("entry_source in ('google','naver','bing','daum','duckduckgo')")).isEqualTo(5);
		// 목록에 없는 값(전체 URL·검색어 형태 포함)은 저장하지 않고 거절한다
		for (String bad : List.of("https://chatgpt.com/c/abc?q=secret", "chatgpt.com", "ai", "GOOGLE", "google?q=x", "")) {
			String e = event("collection_viewed", "COLLECTION", "" + col, "").replace("\"entrySource\":\"instagram\"",
					"\"entrySource\":\"" + bad + "\"");
			send(post("/api/analytics/events"), null, batchIn(UUID.randomUUID().toString(), true, e), "203.0.113." + (100 + n++))
				.andExpect(status().isBadRequest());
		}
		assertThat(jdbc.queryForObject("select count(*) from analytics_events where entry_source like '%/%' or entry_source like '%?%'",
				Long.class)).isZero();
		// 이전 출처(직전 유입)도 같은 목록만 허용한다
		String e = event("collection_viewed", "COLLECTION", "" + col, "").replace("\"previousSource\":\"search\"", "\"previousSource\":\"chatgpt\"");
		send(post("/api/analytics/events"), null, batchIn(UUID.randomUUID().toString(), true, e), "203.0.113.200").andExpect(status().isOk());
		String bad = event("collection_viewed", "COLLECTION", "" + col, "").replace("\"previousSource\":\"search\"", "\"previousSource\":\"nope\"");
		send(post("/api/analytics/events"), null, batchIn(UUID.randomUUID().toString(), true, bad), "203.0.113.201").andExpect(status().isBadRequest());
	}

	@Test
	void sourceCatalogMatchesTheClassificationContractAndNeverGuessesAi() {
		assertThat(com.webter.domain.analytics.service.SourceCatalog.category("chatgpt")).isEqualTo("AI_SEARCH");
		assertThat(com.webter.domain.analytics.service.SourceCatalog.category("perplexity")).isEqualTo("AI_SEARCH");
		assertThat(com.webter.domain.analytics.service.SourceCatalog.category("google")).isEqualTo("GENERAL_SEARCH");
		assertThat(com.webter.domain.analytics.service.SourceCatalog.category("bing")).isEqualTo("GENERAL_SEARCH");
		assertThat(com.webter.domain.analytics.service.SourceCatalog.category("instagram")).isEqualTo("SNS");
		assertThat(com.webter.domain.analytics.service.SourceCatalog.category("direct")).isEqualTo("DIRECT");
		assertThat(com.webter.domain.analytics.service.SourceCatalog.category("search")).isEqualTo("INTERNAL");
		// 알 수 없거나 과거 값은 AI가 아니라 출처 미확인
		assertThat(com.webter.domain.analytics.service.SourceCatalog.category("unknown")).isEqualTo("UNVERIFIED");
		assertThat(com.webter.domain.analytics.service.SourceCatalog.category("external")).isEqualTo("UNVERIFIED");
		assertThat(com.webter.domain.analytics.service.SourceCatalog.category(null)).isEqualTo("UNVERIFIED");
	}

}
