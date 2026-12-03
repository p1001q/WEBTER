package com.webter.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.analytics.service.AnalyticsConsentService;
import com.webter.domain.analytics.service.AnalyticsJobs;
import com.webter.domain.analytics.service.CampaignAttributionPolicy;
import com.webter.domain.user.entity.User;
import com.webter.domain.webservice.repository.ServiceQueryRepository;
import com.webter.global.security.SessionPrincipal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 분석 데이터 기반(AUD-01~05): 공식 이벤트 연결, 서버 동의·세션 정합성, 중복 제거 UV·수집 상태, 공식 누적 보존, 반응 이력·캠페인 귀속.
@TestPropertySource(properties = { "app.analytics.enabled=true", "app.campaign.enabled=false" })
@Import(AnalyticsBaseContractTests.CampaignPolicy.class)
class AnalyticsBaseContractTests extends DomainFixtureTest {

	static final ZoneId KST = ZoneId.of("Asia/Seoul");

	/** 시험용 캠페인 정책: 77·78번 캠페인만 신규 귀속 허용 */
	@TestConfiguration
	static class CampaignPolicy {

		@Bean
		@Primary
		CampaignAttributionPolicy testCampaignPolicy() {
			return (id, type, target, at) -> id == 77 || id == 78;
		}

	}

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	AnalyticsJobs jobs;

	@Autowired
	AnalyticsConsentService consents;

	@Autowired
	ServiceQueryRepository queries;

	static String id() {
		return UUID.randomUUID().toString();
	}

	ResultActions send(MockHttpServletRequestBuilder b, User user, String body, String ip, String... headers)
			throws Exception {
		b = b.with(csrf()).contentType(MediaType.APPLICATION_JSON).with(r -> {
			r.setRemoteAddr(ip);
			return r;
		});
		if (body != null) {
			b = b.content(body);
		}
		for (int i = 0; i < headers.length; i += 2) {
			b = b.header(headers[i], headers[i + 1]);
		}
		if (user != null) {
			b = b.with(authentication(UsernamePasswordAuthenticationToken.authenticated(
					new SessionPrincipal.Member(user.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER")))));
		}
		return mvc.perform(b);
	}

	String ctx(String session, String placement) {
		return "{\"sessionId\":\"" + session + "\",\"visitorKey\":\"" + id() + "\""
				+ (placement == null ? "" : ",\"placement\":\"" + placement + "\"") + "}";
	}

	ResultActions official(long service, String type, User user, String body, String ip) throws Exception {
		return send(post("/api/services/" + service + "/events/" + type), user, body, ip);
	}

	String batch(String session, String... events) {
		return "{\"consent\":true,\"visitorKey\":\"" + id() + "\",\"sessionId\":\"" + session + "\",\"events\":["
				+ String.join(",", events) + "]}";
	}

	String event(String type, String targetType, String targetId, String extra) {
		return "{\"eventId\":\"" + id() + "\",\"type\":\"" + type + "\",\"targetType\":\"" + targetType + "\",\"targetId\":\""
				+ targetId + "\",\"entrySource\":\"instagram\",\"previousSource\":\"search\"" + extra + "}";
	}

	long scalar(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	long officialRow(long service, String type, Instant at, boolean counted) {
		return jdbc.queryForObject("""
				insert into service_events (service_id, actor_key, event_type, is_counted, excluded_reason, occurred_at)
				values (?, ?, ?, ?, ?, ?) returning service_event_id""", Long.class, service, "ip:" + id(), type, counted,
				counted ? null : "LAUNCH_RATE_LIMIT", Timestamp.from(at));
	}

	void context(long eventId, long service, String type, Instant at, String session, String visitor, String path,
			Boolean prior, boolean first) {
		jdbc.update("""
				insert into service_event_contexts (service_event_id, service_id, event_type, occurred_at, session_id, visitor_key,
				  entry_source, click_placement, prior_detail_visit, usage_path, first_valid_in_session)
				values (?, ?, ?, ?, ?, ?, 'direct', null, ?, ?, ?)""", eventId, service, type, Timestamp.from(at), session, visitor,
				prior, path, first);
	}

	// AUD-01
	@Test
	void officialLaunchesAreClassifiedByPathWithoutChangingOfficialCounts() throws Exception {
		var owner = createUser("ab_owner1");
		long svc = createService(owner, "https://example.com/ab1").getId();
		String s1 = id(), s2 = id(), s3 = id(), s4 = id(), s5 = id();
		official(svc, "VIEW", null, ctx(s1, null), "198.51.100.1").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.analytics").value("ok"));
		// 상세 방문 뒤 목록 복귀 카드 클릭은 상세 경유
		official(svc, "LAUNCH", null, ctx(s1, "card"), "198.51.100.1").andExpect(status().isOk());
		official(svc, "LAUNCH", null, ctx(s1, "card"), "198.51.100.1").andExpect(status().isOk());
		official(svc, "LAUNCH", null, ctx(s2, "card"), "198.51.100.2");
		official(svc, "LAUNCH", null, ctx(s3, "detail"), "198.51.100.3");
		official(svc, "LAUNCH", null, ctx(s4, "other"), "198.51.100.4");
		official(svc, "LAUNCH", null, ctx(s5, null), "198.51.100.5");
		// 분석 정보 없이 보낸 공식 이벤트도 그대로 센다
		official(svc, "LAUNCH", null, null, "198.51.100.6").andExpect(jsonPath("$.data.analytics").value("none"));
		// 제작자 본인 클릭은 공식·분석 모두 제외
		official(svc, "LAUNCH", owner, ctx(id(), "card"), "198.51.100.7");

		assertThat(scalar("select count(*) from service_events where service_id = ? and event_type = 'LAUNCH' and is_counted", svc))
			.isEqualTo(7);
		assertThat(scalar("select count(*) from service_event_contexts where event_type = 'LAUNCH'")).isEqualTo(6);
		assertThat(scalar("select count(*) from service_event_contexts where first_valid_in_session")).isEqualTo(5);
		String q = "select count(*) from service_event_contexts where first_valid_in_session and usage_path = ?";
		assertThat(scalar(q, "VIA_DETAIL")).isEqualTo(2);
		assertThat(scalar(q, "CARD_DIRECT")).isEqualTo(1);
		assertThat(scalar(q, "OTHER")).isEqualTo(1);
		assertThat(scalar(q, "UNKNOWN")).isEqualTo(1);
		assertThat(scalar("select count(*) from service_event_contexts where session_id = ? and event_type = 'LAUNCH' and not first_valid_in_session", s1))
			.isEqualTo(1);
		assertThat(scalar("select count(*) from service_event_contexts where prior_detail_visit and session_id = ?", s1))
			.isEqualTo(2);
		// 같은 공식 기록 수가 인기 집계에도 그대로 쓰인다(이중 가산 없음)
		assertThat(queries.counts(List.of(svc), Instant.now()).get(svc).clicks()).isEqualTo(7);
	}

	// AUD-04
	@Test
	void revokedConsentStopsLinkingButNotOfficialEventsAndSessionsCannotBeReconnected() throws Exception {
		var owner = createUser("ab_owner2");
		var member = createUser("ab_member2");
		long svc = createService(owner, "https://example.com/ab2").getId();
		long col = collectionId(owner);
		consents.grant(member.getId());
		String old = id();
		send(post("/api/analytics/events"), member, batch(old, event("collection_viewed", "COLLECTION", "" + col, "")), "198.51.100.20")
			.andExpect(jsonPath("$.data.accepted").value(1)).andExpect(jsonPath("$.data.status").value("ok"));
		official(svc, "VIEW", member, ctx(old, null), "198.51.100.20").andExpect(jsonPath("$.data.analytics").value("ok"));

		consents.revoke(member.getId());
		// 철회 전 기록은 식별 정보가 지워지고 세션 id도 바뀌어 다시 연결할 수 없다
		assertThat(scalar("select count(*) from analytics_events where session_id = ? or user_id is not null or visitor_key is not null", old))
			.isZero();
		assertThat(scalar("select count(*) from service_event_contexts where session_id = ? or user_id is not null or visitor_key is not null", old))
			.isZero();
		assertThat(scalar("select count(*) from analytics_events")).isEqualTo(1);
		// 철회 뒤 늦게 도착한 이벤트: 회원은 철회 상태로, 비회원은 철회된 세션으로 거부한다
		send(post("/api/analytics/events"), member, batch(old, event("collection_viewed", "COLLECTION", "" + col, "")), "198.51.100.20")
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.accepted").value(0))
			.andExpect(jsonPath("$.data.status").value("consent_revoked"));
		send(post("/api/analytics/events"), null, batch(old, event("collection_viewed", "COLLECTION", "" + col, "")), "198.51.100.21")
			.andExpect(jsonPath("$.data.status").value("session_revoked"));
		assertThat(scalar("select count(*) from analytics_events")).isEqualTo(1);
		// 공식 이벤트는 철회와 무관하게 계속 기록하되 분석 연결은 하지 않는다
		official(svc, "LAUNCH", member, ctx(old, "card"), "198.51.100.20").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.analytics").value("consent_revoked"));
		assertThat(scalar("select count(*) from service_events where service_id = ? and is_counted", svc)).isEqualTo(2);
		assertThat(scalar("select count(*) from service_event_contexts where event_type = 'LAUNCH'")).isZero();
		// 재동의 후에는 새 세션으로만 다시 수집한다
		consents.grant(member.getId());
		send(post("/api/analytics/events"), member, batch(old, event("collection_viewed", "COLLECTION", "" + col, "")), "198.51.100.20")
			.andExpect(jsonPath("$.data.status").value("session_revoked"));
		send(post("/api/analytics/events"), member, batch(id(), event("collection_viewed", "COLLECTION", "" + col, "")), "198.51.100.20")
			.andExpect(jsonPath("$.data.accepted").value(1));
	}

	// AUD-04
	@Test
	void aSessionBelongsToOneMemberAndCannotContinueAsGuestOrAnotherMember() throws Exception {
		var owner = createUser("ab_owner3");
		var a = createUser("ab_a3");
		var b = createUser("ab_b3");
		long col = collectionId(owner);
		String s = id();
		String e = event("collection_viewed", "COLLECTION", "" + col, "");
		send(post("/api/analytics/events"), null, batch(s, e), "198.51.100.30").andExpect(jsonPath("$.data.status").value("ok"));
		send(post("/api/analytics/events"), a, batch(s, event("collection_viewed", "COLLECTION", "" + col, "")), "198.51.100.30")
			.andExpect(jsonPath("$.data.status").value("ok"));
		send(post("/api/analytics/events"), b, batch(s, event("collection_viewed", "COLLECTION", "" + col, "")), "198.51.100.30")
			.andExpect(jsonPath("$.data.status").value("session_conflict"));
		send(post("/api/analytics/events"), null, batch(s, event("collection_viewed", "COLLECTION", "" + col, "")), "198.51.100.30")
			.andExpect(jsonPath("$.data.status").value("session_conflict"));
		assertThat(scalar("select count(*) from analytics_events where session_id = ?", s)).isEqualTo(2);
		assertThat(scalar("select count(*) from analytics_events where session_id = ? and user_id = ?", s, a.getId())).isEqualTo(2);
	}

	// AUD-02
	@Test
	void uniqueVisitorsAreDeduplicatedAcrossDaysAndServicesAndStatusesAreDistinguished() throws Exception {
		var owner = createUser("ab_owner4");
		long s1 = createService(owner, "https://example.com/ab4a").getId();
		long s2 = createService(owner, "https://example.com/ab4b").getId();
		LocalDate today = LocalDate.now(KST);
		LocalDate d1 = today.minusDays(3), d2 = today.minusDays(2);
		Instant t1 = d1.atTime(10, 0).atZone(KST).toInstant(), t2 = d2.atTime(10, 0).atZone(KST).toInstant();
		String visitor = id(), sessA = id(), sessB = id();
		context(officialRow(s1, "VIEW", t1, true), s1, "VIEW", t1, sessA, visitor, null, null, false);
		context(officialRow(s2, "VIEW", t1, true), s2, "VIEW", t1, sessA, visitor, null, null, false);
		context(officialRow(s1, "VIEW", t2, true), s1, "VIEW", t2, sessB, visitor, null, null, false);
		long launch = officialRow(s1, "LAUNCH", t2.plusSeconds(60), true);
		context(launch, s1, "LAUNCH", t2.plusSeconds(60), sessB, visitor, "VIA_DETAIL", true, true);
		for (LocalDate d : List.of(d1, d2, d2.plusDays(1))) {
			jdbc.update("insert into analytics_coverage_days (day) values (?)", java.sql.Date.valueOf(d));
		}
		jobs.aggregateDay(d1);
		jobs.aggregateDay(d2);
		// 일별 고유 방문자는 날짜마다 1명이지만 기간 전체로는 1명이다(합산 2 아님)
		assertThat(scalar("select coalesce(sum(visitors), 0) from analytics_period_uv where period_type = 'DAY' and target_id = ? and metric = 'service_detail_visit'",
				"" + s1)).isEqualTo(2);
		var owned = authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(owner.getId()),
				null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
		String q = "?serviceIds=" + s1 + "," + s2 + "&from=" + d1 + "&to=" + d2;
		mvc.perform(get("/api/analytics/services/metrics" + q).with(owned)).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.coverage.status").value("READY"))
			.andExpect(jsonPath("$.data.detail.detailVisitors.value").value(1))
			.andExpect(jsonPath("$.data.detail.uvMethod").value("EXACT"))
			.andExpect(jsonPath("$.data.detail.detailVisitSessions.value").value(2))
			.andExpect(jsonPath("$.data.detail.launchSessions.value").value(1))
			.andExpect(jsonPath("$.data.official.views").value(3))
			.andExpect(jsonPath("$.data.official.launches").value(1))
			// 분모 (세션,서비스) 3쌍 중 상세 방문 뒤 최초 이용 1쌍. 분자는 항상 분모의 부분집합이다
			.andExpect(jsonPath("$.data.detail.viaDetailConversion.numerator").value(1))
			.andExpect(jsonPath("$.data.detail.viaDetailConversion.denominator").value(3))
			.andExpect(jsonPath("$.data.detail.firstValidLaunchPairsByPath.VIA_DETAIL.value").value(1))
			.andExpect(jsonPath("$.data.detail.firstValidLaunchPairsByPath.CARD_DIRECT.value").value(0));
		// 수집하지 않은 기간은 0이 아니라 값이 없다
		mvc.perform(get("/api/analytics/services/metrics?serviceIds=" + s1 + "&from=" + today.minusDays(40) + "&to="
				+ today.minusDays(30)).with(owned)).andExpect(jsonPath("$.data.coverage.status").value("NOT_COLLECTED"))
			.andExpect(jsonPath("$.data.detail.detailVisitors.value").doesNotExist())
			.andExpect(jsonPath("$.data.detail.detailVisitors.status").value("NOT_COLLECTED"));
		// 수집·집계가 끝난 날의 실제 0건은 0이다
		jobs.aggregateDay(d2.plusDays(1));
		mvc.perform(get("/api/analytics/services/metrics?serviceIds=" + s1 + "&from=" + d2.plusDays(1) + "&to=" + d2.plusDays(1))
			.with(owned)).andExpect(jsonPath("$.data.coverage.status").value("READY"))
			.andExpect(jsonPath("$.data.detail.detailVisitors.value").value(0));
		// 일부 날짜만 수집했으면 PARTIAL
		mvc.perform(get("/api/analytics/services/metrics?serviceIds=" + s1 + "&from=" + d1.minusDays(1) + "&to=" + d1).with(owned))
			.andExpect(jsonPath("$.data.coverage.status").value("PARTIAL"));
		// 권한이 없으면 존재하지 않는 것과 같다
		var stranger = createUser("ab_stranger4");
		send(get("/api/analytics/services/metrics" + q), stranger, null, "198.51.100.40").andExpect(status().isNotFound());
	}

	// AUD-02/AUD-05
	@Test
	void expiredRawIsOnlyPurgedAfterFixedPeriodsAreClosedAndLongRangeUvIsLimitedToFixedPeriods() throws Exception {
		var owner = createUser("ab_owner5");
		long svc = createService(owner, "https://example.com/ab5").getId();
		LocalDate today = LocalDate.now(KST);
		LocalDate month = today.minusMonths(14).withDayOfMonth(1);
		Instant a = month.plusDays(9).atTime(9, 0).atZone(KST).toInstant();
		Instant b = a.plusSeconds(86400);
		String va = id(), vb = id();
		context(officialRow(svc, "VIEW", a, true), svc, "VIEW", a, id(), va, null, null, false);
		context(officialRow(svc, "VIEW", a, true), svc, "VIEW", a, id(), vb, null, null, false);
		context(officialRow(svc, "VIEW", b, true), svc, "VIEW", b, id(), va, null, null, false);
		for (LocalDate d = month; d.isBefore(month.plusMonths(1)); d = d.plusDays(1)) {
			jdbc.update("insert into analytics_coverage_days (day, aggregated_at) values (?, now())", java.sql.Date.valueOf(d));
		}
		jobs.retain(Instant.now());
		// 원본 연결은 파기됐지만 고정 기간 집계는 남고, 공식 원본(service_events)은 기본 설정에서 지우지 않는다
		assertThat(scalar("select count(*) from service_event_contexts")).isZero();
		assertThat(scalar("select count(*) from service_events where service_id = ?", svc)).isEqualTo(3);
		assertThat(scalar("select visitors from analytics_period_uv where period_type = 'MONTH' and period_start = ? and target_id = ? and metric = 'service_detail_visit'",
				java.sql.Date.valueOf(month), "" + svc)).isEqualTo(2);
		var owned = authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(owner.getId()),
				null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
		LocalDate last = month.plusMonths(1).minusDays(1);
		mvc.perform(get("/api/analytics/services/metrics?serviceIds=" + svc + "&from=" + month + "&to=" + last).with(owned))
			.andExpect(jsonPath("$.data.detail.detailVisitors.value").value(2))
			.andExpect(jsonPath("$.data.detail.uvMethod").value("FIXED_PERIOD"));
		// 고정 기간이 아닌 임의 구간은 일별 합산으로 대신하지 않고 계산하지 않는다
		mvc.perform(get("/api/analytics/services/metrics?serviceIds=" + svc + "&from=" + month.plusDays(9) + "&to=" + month.plusDays(10))
			.with(owned)).andExpect(jsonPath("$.data.detail.detailVisitors.status").value("UNAVAILABLE"))
			.andExpect(jsonPath("$.data.detail.detailVisitors.value").doesNotExist());
	}

	// AUD-05
	@Test
	void officialTotalsSurviveArchivingAndNothingIsArchivedByDefault() {
		var owner = createUser("ab_owner6");
		long svc = createService(owner, "https://example.com/ab6").getId();
		Instant old = Instant.now().minusSeconds(14L * 31 * 24 * 3600);
		officialRow(svc, "VIEW", old, true);
		officialRow(svc, "VIEW", old.plusSeconds(5), true);
		officialRow(svc, "LAUNCH", old, true);
		officialRow(svc, "LAUNCH", old.plusSeconds(1), true);
		officialRow(svc, "LAUNCH", old.plusSeconds(2), true);
		officialRow(svc, "LAUNCH", old.plusSeconds(3), false);
		officialRow(svc, "LAUNCH", Instant.now().minusSeconds(60), true);
		var before = queries.counts(List.of(svc), Instant.now()).get(svc);
		assertThat(before.views()).isEqualTo(2);
		assertThat(before.clicks()).isEqualTo(4);
		// 기본 설정의 정리 작업은 공식 원본을 지우지 않는다
		jobs.retain(Instant.now());
		assertThat(scalar("select count(*) from service_events where service_id = ?", svc)).isEqualTo(7);
		// 롤업 후 파기해도 누적 수·전체 기간 인기 점수는 줄지 않는다
		LocalDate cutoff = LocalDate.now(KST).minusMonths(13);
		assertThat(jobs.archiveOfficialEvents(cutoff)).isEqualTo(6);
		assertThat(scalar("select count(*) from service_events where service_id = ?", svc)).isEqualTo(1);
		var after = queries.counts(List.of(svc), Instant.now()).get(svc);
		assertThat(after.views()).isEqualTo(2);
		assertThat(after.clicks()).isEqualTo(4);
		assertThat(scalar("select counted_total from service_event_archive where service_id = ? and event_type = 'LAUNCH'", svc))
			.isEqualTo(3);
		assertThat(scalar("select excluded_total from service_event_archive where service_id = ? and event_type = 'LAUNCH'", svc))
			.isEqualTo(1);
		assertThat(scalar("select coalesce(sum(counted_events), 0) from service_event_daily where service_id = ? and event_type = 'LAUNCH'", svc))
			.isEqualTo(3);
		// 최근 기간 점수에는 파기된 오래된 클릭이 들어가지 않는다
		assertThat(after.scoreMonth()).isEqualTo(1);
	}

	// AUD-03
	@Test
	void reactionHistoryKeepsAddAndCancelAndAttributesOnlySameSessionCampaignTouches() throws Exception {
		var owner = createUser("ab_owner7");
		var viewer = createUser("ab_viewer7");
		long svc = createService(owner, "https://example.com/ab7").getId();
		String session = id();
		String now1 = Instant.now().minusSeconds(120).toString();
		String now2 = Instant.now().minusSeconds(60).toString();
		send(post("/api/analytics/events"), viewer, batch(session,
				event("shared_content_viewed", "SERVICE", "" + svc,
						",\"shareMethod\":\"link\",\"campaignId\":77,\"campaignPath\":\"link\",\"occurredAt\":\"" + now1 + "\""),
				event("shared_content_viewed", "SERVICE", "" + svc,
						",\"shareMethod\":\"qr\",\"campaignId\":78,\"campaignPath\":\"qr\",\"occurredAt\":\"" + now2 + "\""),
				// 정책이 허용하지 않은 캠페인은 일반 공유 유입으로만 남는다
				event("shared_content_viewed", "SERVICE", "" + svc, ",\"shareMethod\":\"link\",\"campaignId\":99,\"campaignPath\":\"link\"")),
				"198.51.100.70").andExpect(jsonPath("$.data.accepted").value(3));
		assertThat(scalar("select count(*) from analytics_events where campaign_id is not null")).isEqualTo(2);
		// 캠페인 필드는 공유 방문 이벤트에서만, ID와 경로가 함께일 때만 받는다
		send(post("/api/analytics/events"), viewer, batch(session,
				event("service_impression", "SERVICE", "" + svc, ",\"campaignId\":77,\"campaignPath\":\"link\"")), "198.51.100.70")
			.andExpect(status().isBadRequest());

		send(put("/api/services/" + svc + "/reactions/SAVE"), viewer, null, "198.51.100.70", "X-Analytics-Session", session)
			.andExpect(status().isOk());
		send(delete("/api/services/" + svc + "/reactions/SAVE"), viewer, null, "198.51.100.70").andExpect(status().isOk());
		// 헤더 없이 다시 저장하면 귀속 없이 신규 이력만 남는다
		send(put("/api/services/" + svc + "/reactions/SAVE"), viewer, null, "198.51.100.70").andExpect(status().isOk());
		send(put("/api/services/" + svc + "/rating"), viewer, "{\"rate\":\"RECOMMEND\"}", "198.51.100.70",
				"X-Analytics-Session", session).andExpect(status().isOk());
		send(put("/api/services/" + svc + "/rating"), viewer, "{\"rate\":\"NOT_RECOMMEND\"}", "198.51.100.70").andExpect(status().isOk());
		send(delete("/api/services/" + svc + "/rating"), viewer, null, "198.51.100.70").andExpect(status().isOk());

		em.flush();
		String q = "select count(*) from reaction_events where service_id = ? and kind = ? and action = ?";
		assertThat(scalar(q, svc, "SAVE", "ADD")).isEqualTo(2);
		assertThat(scalar(q, svc, "SAVE", "CANCEL")).isEqualTo(1);
		assertThat(scalar(q, svc, "RECOMMEND", "ADD")).isEqualTo(1);
		assertThat(scalar(q, svc, "RECOMMEND", "CANCEL")).isEqualTo(1);
		assertThat(scalar(q, svc, "NOT_RECOMMEND", "ADD")).isEqualTo(1);
		assertThat(scalar(q, svc, "NOT_RECOMMEND", "CANCEL")).isEqualTo(1);
		// 같은 세션에서 최초 유입(77)과 직전 유입(78)을 구분해 귀속한다
		var row = jdbc.queryForMap("""
				select first_campaign_id, first_campaign_path, last_campaign_id, last_campaign_path, analytics_session_id
				from reaction_events where service_id = ? and kind = 'SAVE' and action = 'ADD' order by reaction_event_id limit 1""", svc);
		assertThat(row.get("first_campaign_id")).isEqualTo(77L);
		assertThat(row.get("first_campaign_path")).isEqualTo("link");
		assertThat(row.get("last_campaign_id")).isEqualTo(78L);
		assertThat(row.get("last_campaign_path")).isEqualTo("qr");
		assertThat(row.get("analytics_session_id")).isEqualTo(session);
		assertThat(scalar("select count(*) from reaction_events where analytics_session_id is null and service_id = ? and action = 'ADD' and kind = 'SAVE'", svc))
			.isEqualTo(1);
		// 철회하면 반응 이력은 남기고 세션·캠페인 연결만 지운다
		consents.revoke(viewer.getId());
		assertThat(scalar("select count(*) from reaction_events where service_id = ? and (analytics_session_id is not null or first_campaign_id is not null)", svc))
			.isZero();
		assertThat(scalar("select count(*) from reaction_events where service_id = ?", svc)).isEqualTo(7);
	}

	// AUD-03
	@Test
	void reviewTextAndOtherMembersReactionsAreLoggedWithoutBreakingCascades() throws Exception {
		var owner = createUser("ab_owner8");
		var viewer = createUser("ab_viewer8");
		long svc = createService(owner, "https://example.com/ab8").getId();
		send(post("/api/services/" + svc + "/reviews"), viewer, "{\"rate\":\"RECOMMEND\",\"text\":\"좋아요\",\"anon\":false}", "198.51.100.80")
			.andExpect(status().isOk());
		assertThat(scalar("select count(*) from reaction_events where service_id = ? and kind = 'REVIEW' and action = 'ADD'", svc)).isEqualTo(1);
		assertThat(scalar("select count(*) from reaction_events where service_id = ? and kind = 'RECOMMEND' and action = 'ADD'", svc)).isEqualTo(1);
		em.flush();
		em.clear();
		// 회원이 사라져도 이력은 익명으로 남고, 서비스가 삭제되면 함께 사라진다
		jdbc.update("delete from users where user_id = ?", viewer.getId());
		assertThat(scalar("select count(*) from reaction_events where service_id = ? and user_id is null", svc)).isGreaterThanOrEqualTo(2);
		jdbc.update("delete from services where service_id = ?", svc);
		assertThat(scalar("select count(*) from reaction_events where service_id = ?", svc)).isZero();
	}

	long collectionId(User owner) {
		em.flush();
		Number id = (Number) em.createNativeQuery("""
				insert into collections (owner_user_id, title, summary, visibility, moderation_status, created_by)
				values (:u, '모음', '요약', 'PUBLIC', 'NORMAL', :u) returning collection_id""")
			.setParameter("u", owner.getId())
			.getSingleResult();
		return id.longValue();
	}

	// AUD-04: 수집이 켜진 날을 기록해 미수집과 실제 0건을 구분한다
	@Test
	void ingestRecordsCollectionCoverageForToday() throws Exception {
		var owner = createUser("ab_owner9");
		long col = collectionId(owner);
		assertThat(scalar("select count(*) from analytics_coverage_days where day = ?", java.sql.Date.valueOf(LocalDate.now(KST)))).isZero();
		send(post("/api/analytics/events"), null, batch(id(), event("collection_viewed", "COLLECTION", "" + col, "")), "198.51.100.90");
		assertThat(scalar("select count(*) from analytics_coverage_days where day = ?", java.sql.Date.valueOf(LocalDate.now(KST)))).isEqualTo(1);
	}

}
