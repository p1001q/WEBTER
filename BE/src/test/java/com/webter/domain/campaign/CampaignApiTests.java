package com.webter.domain.campaign;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.webter.DomainFixtureTest;
import com.webter.domain.analytics.service.AnalyticsConsentService;
import com.webter.domain.analytics.service.CampaignMetricsService;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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

// P1-4: 캠페인 규칙, 귀속 정책, 단축 링크·관리형 QR 코드, 성과 읽기, 운영진 강제 비활성화, 보안(Open Redirect·IDOR·팀 차단).
@TestPropertySource(properties = "app.analytics.enabled=true")
class CampaignApiTests extends DomainFixtureTest {

	static final ZoneId KST = ZoneId.of("Asia/Seoul");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	CampaignMetricsService metrics;

	@Autowired
	AnalyticsConsentService consents;

	static String id() {
		return UUID.randomUUID().toString();
	}

	ResultActions send(MockHttpServletRequestBuilder b, User user, String body, boolean admin) throws Exception {
		b = b.with(csrf()).contentType(MediaType.APPLICATION_JSON).with(r -> {
			r.setRemoteAddr("198.51.100." + (1 + Math.abs(System.identityHashCode(body)) % 200));
			return r;
		});
		if (body != null) {
			b = b.content(body);
		}
		if (user != null) {
			var roles = admin ? List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_ADMIN"))
					: List.of(new SimpleGrantedAuthority("ROLE_USER"));
			b = b.with(authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()), null, roles)));
		}
		return mvc.perform(b);
	}

	ResultActions send(MockHttpServletRequestBuilder b, User user, String body) throws Exception {
		return send(b, user, body, false);
	}

	long createCampaign(User owner, String type, long target, String name, String channel) throws Exception {
		String res = send(post("/api/campaigns"), owner,
				"{\"targetType\":\"" + type + "\",\"targetId\":\"" + target + "\",\"name\":\"" + name + "\",\"channel\":\"" + channel + "\"}")
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(res, "$.data.id")).longValue();
	}

	String code(long campaign, String kind) {
		return jdbc.queryForObject("select code from short_links where campaign_id = ? and kind = ?", String.class, campaign, kind);
	}

	String resolve(String code) throws Exception {
		return mvc.perform(get("/api/short-links/" + code + "/resolve")).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();
	}

	String resolveStatus(String code) throws Exception {
		return JsonPath.read(resolve(code), "$.data.status");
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

	String batch(String session, String... events) {
		return "{\"consent\":true,\"visitorKey\":\"" + id() + "\",\"sessionId\":\"" + session + "\",\"events\":["
				+ String.join(",", events) + "]}";
	}

	String shared(String type, long target, String method, Long campaign, String path) {
		return "{\"eventId\":\"" + id() + "\",\"type\":\"shared_content_viewed\",\"targetType\":\"" + type + "\",\"targetId\":\"" + target
				+ "\",\"entrySource\":\"instagram\",\"previousSource\":\"search\",\"shareMethod\":\"" + method + "\""
				+ (campaign == null ? "" : ",\"campaignId\":" + campaign + ",\"campaignPath\":\"" + path + "\"") + "}";
	}

	long storedCampaignEvents(long campaign) {
		return jdbc.queryForObject("select count(*) from analytics_events where campaign_id = ?", Long.class, campaign);
	}

	// Q245~255
	@Test
	void creationRulesLimitOwnershipAndImmutableTarget() throws Exception {
		var owner = createUser("cp_owner1");
		var other = createUser("cp_other1");
		long svc = createService(owner, "https://example.com/cp1").getId();
		long col = collectionId(owner);

		String longName = "가".repeat(51);
		send(post("/api/campaigns"), owner, "{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc + "\",\"name\":\"" + longName + "\",\"channel\":\"SNS\"}")
			.andExpect(status().isBadRequest());
		send(post("/api/campaigns"), owner, "{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc + "\",\"name\":\"x\",\"channel\":\"TIKTOK\"}")
			.andExpect(status().isBadRequest());
		send(post("/api/campaigns"), owner, "{\"targetType\":\"PROFILE\",\"targetId\":\"" + svc + "\",\"name\":\"x\",\"channel\":\"SNS\"}")
			.andExpect(status().isBadRequest());
		send(post("/api/campaigns"), null, "{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc + "\",\"name\":\"x\",\"channel\":\"SNS\"}")
			.andExpect(status().isUnauthorized());

		send(post("/api/campaigns"), owner, "{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc + "\",\"name\":\"" + "가".repeat(50) + "\",\"channel\":\"COMMUNITY\"}")
			.andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("ACTIVE"))
			.andExpect(jsonPath("$.data.link.path").value(org.hamcrest.Matchers.startsWith("/c/")))
			.andExpect(jsonPath("$.data.qr.status").value("ACTIVE")).andExpect(jsonPath("$.data.qr.expiresAt").doesNotExist());
		long first = jdbc.queryForObject("select min(campaign_id) from campaigns where service_id = ?", Long.class, svc);
		// 링크와 QR 코드는 서로 다른 고유 코드
		assertThat(code(first, "CAMPAIGN_LINK")).isNotEqualTo(code(first, "CAMPAIGN_QR"));

		// 다른 회원의 서비스·존재하지 않는 서비스에는 만들 수 없고 존재 여부도 같은 응답
		send(post("/api/campaigns"), other, "{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc + "\",\"name\":\"x\",\"channel\":\"SNS\"}")
			.andExpect(status().isNotFound());
		send(post("/api/campaigns"), owner, "{\"targetType\":\"SERVICE\",\"targetId\":\"99999999\",\"name\":\"x\",\"channel\":\"SNS\"}")
			.andExpect(status().isNotFound());

		// 자산당 최대 20개(진행 중 기준). 종료하면 한도에서 빠지고 기록은 남는다
		for (int i = 1; i < 20; i++) {
			createCampaign(owner, "SERVICE", svc, "c" + i, "SNS");
		}
		send(post("/api/campaigns"), owner, "{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc + "\",\"name\":\"넘침\",\"channel\":\"SNS\"}")
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CAMPAIGN_409_01"));
		send(post("/api/campaigns/" + first + "/end"), owner, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("ENDED"));
		createCampaign(owner, "SERVICE", svc, "다시", "OTHER");
		assertThat(jdbc.queryForObject("select count(*) from campaigns where service_id = ?", Long.class, svc)).isEqualTo(21);
		// 다른 자산은 따로 센다
		createCampaign(owner, "COLLECTION", col, "컬렉션 캠페인", "OFFLINE");

		// 이름·채널만 수정되고 연결 자산은 요청으로 바꿀 수 없다
		long second = jdbc.queryForObject("select min(campaign_id) from campaigns where service_id = ? and ended_at is null", Long.class, svc);
		send(put("/api/campaigns/" + second), owner, "{\"name\":\"새 이름\",\"channel\":\"MESSENGER\",\"targetId\":\"1\",\"serviceId\":1}")
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("새 이름"))
			.andExpect(jsonPath("$.data.channel").value("MESSENGER")).andExpect(jsonPath("$.data.targetId").value("" + svc));
		send(put("/api/campaigns/" + second), owner, "{\"name\":\"  \",\"channel\":\"SNS\"}").andExpect(status().isBadRequest());
		send(put("/api/campaigns/" + second), other, "{\"name\":\"탈취\",\"channel\":\"SNS\"}").andExpect(status().isNotFound());
		assertThat(jdbc.queryForObject("select service_id from campaigns where campaign_id = ?", Long.class, second)).isEqualTo(svc);

		// 활성·비활성 전환, 종료 후에는 되돌릴 수 없다
		send(put("/api/campaigns/" + second + "/active"), owner, "{\"active\":false}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("INACTIVE"));
		send(put("/api/campaigns/" + second + "/active"), owner, "{\"active\":true}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("ACTIVE"));
		send(put("/api/campaigns/" + first + "/active"), owner, "{\"active\":true}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CAMPAIGN_409_02"));
		// 목록은 본인 것만
		send(get("/api/campaigns?targetType=SERVICE&targetId=" + svc), other, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.length()").value(0));
		send(get("/api/campaigns?targetType=SERVICE&targetId=" + svc), owner, null).andExpect(jsonPath("$.data.length()").value(21));
	}

	// Q245 / 팀 캠페인 보류: 팀 소유 자산은 소유자·소속원 모두 차단
	@Test
	void teamOwnedAssetsAreBlocked() throws Exception {
		var owner = createUser("cp_team_owner");
		var member = createUser("cp_team_member");
		var outsider = createUser("cp_team_out");
		long team = createTeam(owner, "cpteam1");
		addTeamMember(team, member, "MEMBER");
		long svc = createTeamService(team, owner, "https://example.com/cpt").getId();
		long col = ((Number) em.createNativeQuery("""
				insert into collections (owner_team_id, title, summary, visibility, moderation_status, created_by)
				values (:t, '팀 모음', '요약', 'PUBLIC', 'NORMAL', :u) returning collection_id""")
			.setParameter("t", team).setParameter("u", owner.getId()).getSingleResult()).longValue();
		for (User u : List.of(owner, member)) {
			send(post("/api/campaigns"), u, "{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc + "\",\"name\":\"x\",\"channel\":\"SNS\"}")
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CAMPAIGN_403_01"));
			send(post("/api/campaigns"), u, "{\"targetType\":\"COLLECTION\",\"targetId\":\"" + col + "\",\"name\":\"x\",\"channel\":\"SNS\"}")
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CAMPAIGN_403_01"));
		}
		send(post("/api/campaigns"), outsider, "{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc + "\",\"name\":\"x\",\"channel\":\"SNS\"}")
			.andExpect(status().isNotFound());
		assertThat(jdbc.queryForObject("select count(*) from campaigns", Long.class)).isZero();
	}

	// Q250~255·Q257·Q259: 서버 귀속 정책(활성·종료·대상 일치·QR 코드 경로)
	@Test
	void attributionPolicyGatesNewAttributionOnly() throws Exception {
		var owner = createUser("cp_owner3");
		long svc = createService(owner, "https://example.com/cp3").getId();
		long otherSvc = createService(createUser("cp_owner3b"), "https://example.com/cp3b").getId();
		long col = collectionId(owner);
		long c = createCampaign(owner, "SERVICE", svc, "봄 홍보", "SNS");
		long cc = createCampaign(owner, "COLLECTION", col, "모음 홍보", "SNS");
		String s = id();
		// 활성: 링크·QR 코드 모두 귀속
		send(post("/api/analytics/events"), null, batch(s, shared("SERVICE", svc, "link", c, "link"), shared("SERVICE", svc, "qr", c, "qr")))
			.andExpect(jsonPath("$.data.accepted").value(2));
		assertThat(storedCampaignEvents(c)).isEqualTo(2);
		// 존재하지 않는 캠페인·다른 서비스·다른 종류 대상은 귀속하지 않고 일반 공유 유입으로만 남는다
		send(post("/api/analytics/events"), null, batch(s, shared("SERVICE", svc, "link", 987654L, "link"),
				shared("SERVICE", otherSvc, "link", c, "link"), shared("COLLECTION", col, "link", c, "link"),
				shared("SERVICE", svc, "link", cc, "link"), shared("COLLECTION", col, "link", cc, "link")))
			.andExpect(jsonPath("$.data.accepted").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
		assertThat(storedCampaignEvents(987654L)).isZero();
		assertThat(storedCampaignEvents(c)).isEqualTo(2);
		assertThat(storedCampaignEvents(cc)).isEqualTo(1);

		// QR 코드만 끄면 QR 코드 경로는 귀속하지 않고 링크 경로는 계속 귀속한다
		send(put("/api/campaigns/" + c + "/qr"), owner, "{\"active\":false}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.qr.status").value("INACTIVE")).andExpect(jsonPath("$.data.status").value("ACTIVE"));
		send(post("/api/analytics/events"), null, batch(s, shared("SERVICE", svc, "qr", c, "qr"), shared("SERVICE", svc, "link", c, "link")));
		assertThat(storedCampaignEvents(c)).isEqualTo(3);
		// 같은 QR 코드 주소로 재활성화하면 다시 귀속
		String qrCode = code(c, "CAMPAIGN_QR");
		send(put("/api/campaigns/" + c + "/qr"), owner, "{\"active\":true}").andExpect(status().isOk());
		assertThat(code(c, "CAMPAIGN_QR")).isEqualTo(qrCode);
		send(post("/api/analytics/events"), null, batch(s, shared("SERVICE", svc, "qr", c, "qr")));
		assertThat(storedCampaignEvents(c)).isEqualTo(4);

		// 캠페인을 끄면 둘 다 중단. 켜면 재개. 종료하면 영구 중단하지만 이미 저장된 성과는 그대로
		send(put("/api/campaigns/" + c + "/active"), owner, "{\"active\":false}");
		send(post("/api/analytics/events"), null, batch(s, shared("SERVICE", svc, "link", c, "link"), shared("SERVICE", svc, "qr", c, "qr")));
		assertThat(storedCampaignEvents(c)).isEqualTo(4);
		send(put("/api/campaigns/" + c + "/active"), owner, "{\"active\":true}");
		send(post("/api/campaigns/" + c + "/end"), owner, null);
		send(post("/api/analytics/events"), null, batch(s, shared("SERVICE", svc, "link", c, "link")));
		assertThat(storedCampaignEvents(c)).isEqualTo(4);

		// 종료 시각이 지난 캠페인도 신규 귀속 중단
		long timed = createCampaign(owner, "SERVICE", svc, "기한", "OTHER");
		jdbc.update("update campaigns set ends_at = now() - interval '1 minute' where campaign_id = ?", timed);
		send(post("/api/analytics/events"), null, batch(s, shared("SERVICE", svc, "link", timed, "link")));
		assertThat(storedCampaignEvents(timed)).isZero();
		assertThat(resolveStatus(code(timed, "CAMPAIGN_LINK"))).isEqualTo("ENDED");
	}

	// Q266~269·Q270: 관리형 QR 코드 수명주기와 안내 상태, 단축 링크 리다이렉트 안전성
	@Test
	void managedQrLifecycleAndResolveNeverLeavesTheSite() throws Exception {
		var owner = createUser("cp_owner4");
		long svc = createService(owner, "https://example.com/cp4").getId();
		long c = createCampaign(owner, "SERVICE", svc, "QR 코드 시험", "OFFLINE");
		String link = code(c, "CAMPAIGN_LINK");
		String qr = code(c, "CAMPAIGN_QR");
		assertThat(JsonPath.<String>read(resolve(link), "$.data.path")).isEqualTo("/services/" + svc + "?ref=share&cid=" + c);
		assertThat(JsonPath.<String>read(resolve(qr), "$.data.path")).isEqualTo("/services/" + svc + "?ref=qr&cid=" + c);

		// 만료일: 미래는 허용, 과거 만료일로 켜기는 거절. 지난 뒤에는 EXPIRED 안내이고 링크는 영향 없음
		String future = Instant.now().plus(3, ChronoUnit.DAYS).toString();
		send(put("/api/campaigns/" + c + "/qr"), owner, "{\"active\":true,\"expiresAt\":\"" + future + "\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.qr.expiresAt").exists());
		send(put("/api/campaigns/" + c + "/qr"), owner, "{\"active\":true,\"expiresAt\":\"" + Instant.now().minusSeconds(60) + "\"}")
			.andExpect(status().isBadRequest());
		jdbc.update("update short_links set expires_at = now() - interval '1 second' where code = ?", qr);
		assertThat(resolveStatus(qr)).isEqualTo("EXPIRED");
		assertThat(resolveStatus(link)).isEqualTo("OK");
		// 만료일을 없애면(무기한) 같은 주소가 다시 열린다
		send(put("/api/campaigns/" + c + "/qr"), owner, "{\"active\":true}").andExpect(status().isOk());
		assertThat(resolveStatus(qr)).isEqualTo("OK");

		// QR 코드만 비활성
		send(put("/api/campaigns/" + c + "/qr"), owner, "{\"active\":false}");
		assertThat(resolveStatus(qr)).isEqualTo("INACTIVE");
		assertThat(resolveStatus(link)).isEqualTo("OK");
		send(put("/api/campaigns/" + c + "/qr"), owner, "{\"active\":true}");
		// 캠페인 비활성: 링크·QR 코드 모두 안내, 종료: ENDED
		send(put("/api/campaigns/" + c + "/active"), owner, "{\"active\":false}");
		assertThat(resolveStatus(link)).isEqualTo("INACTIVE");
		assertThat(resolveStatus(qr)).isEqualTo("INACTIVE");
		send(put("/api/campaigns/" + c + "/active"), owner, "{\"active\":true}");
		send(post("/api/campaigns/" + c + "/end"), owner, null);
		assertThat(resolveStatus(link)).isEqualTo("ENDED");
		assertThat(resolveStatus(qr)).isEqualTo("ENDED");
		// 종료 뒤 QR 코드 설정 변경으로 되살릴 수 없다
		send(put("/api/campaigns/" + c + "/qr"), owner, "{\"active\":true}").andExpect(status().isOk());
		assertThat(resolveStatus(qr)).isEqualTo("ENDED");

		// 비공개 자산은 어떤 주소로도 열리지 않고 이유도 구분하지 않는다
		long c2 = createCampaign(owner, "SERVICE", svc, "비공개 시험", "SNS");
		String hiddenLink = code(c2, "CAMPAIGN_LINK");
		assertThat(resolveStatus(hiddenLink)).isEqualTo("OK");
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", svc);
		assertThat(resolveStatus(hiddenLink)).isEqualTo("UNAVAILABLE");
		assertThat(JsonPath.<Object>read(resolve(hiddenLink), "$.data.path")).isNull();
		jdbc.update("update services set visibility_status = 'PUBLIC' where service_id = ?", svc);
		jdbc.update("delete from services where service_id = ?", svc);
		assertThat(resolveStatus(hiddenLink)).isEqualTo("UNAVAILABLE");

		// 임의 문자열·외부 주소는 해석되지 않고 경로는 항상 서버가 만든 내부 경로
		for (String bad : List.of("aaaaaaaaaa", "..%2f..", "https%3A%2F%2Fevil.example", "A".repeat(10), "short")) {
			String res = mvc.perform(get("/api/short-links/" + bad + "/resolve")).andReturn().getResponse().getContentAsString();
			assertThat(res).doesNotContain("evil");
			assertThat(res).doesNotContain("\"path\":\"http");
		}
	}

	@Test
	void defaultShortLinksOnlyForPublicInternalTargetsAndAreIdempotent() throws Exception {
		var owner = createUser("cp_owner5");
		var viewer = createUser("cp_viewer5");
		long svc = createService(owner, "https://example.com/cp5").getId();
		long col = collectionId(owner);
		long team = createTeam(owner, "cpteam5");
		String body = "{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc + "\"}";
		String a = send(post("/api/short-links"), viewer, body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String b = send(post("/api/short-links"), viewer, body).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<String>read(a, "$.data.code")).isEqualTo(JsonPath.<String>read(b, "$.data.code"));
		assertThat(JsonPath.<String>read(resolve(JsonPath.read(a, "$.data.code")), "$.data.path")).isEqualTo("/services/" + svc + "?ref=share");
		send(post("/api/short-links"), viewer, "{\"targetType\":\"COLLECTION\",\"targetId\":\"" + col + "\"}").andExpect(status().isOk());
		send(post("/api/short-links"), viewer, "{\"targetType\":\"PROFILE\",\"targetId\":\"" + owner.getId() + "\"}").andExpect(status().isOk());
		String t = send(post("/api/short-links"), viewer, "{\"targetType\":\"TEAM\",\"targetId\":\"" + team + "\"}").andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<String>read(resolve(JsonPath.read(t, "$.data.code")), "$.data.path")).isEqualTo("/teams/" + team + "?ref=share");
		// 외부 주소·비정상 대상 거절, 비로그인 거절, 비공개 대상 거절
		send(post("/api/short-links"), viewer, "{\"targetType\":\"SERVICE\",\"targetId\":\"https://evil.example\"}").andExpect(status().isBadRequest());
		send(post("/api/short-links"), viewer, "{\"targetType\":\"URL\",\"targetId\":\"1\"}").andExpect(status().isBadRequest());
		send(post("/api/short-links"), null, body).andExpect(status().isUnauthorized());
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", svc);
		send(post("/api/short-links"), viewer, body).andExpect(status().isNotFound());
		assertThat(resolveStatus(JsonPath.read(a, "$.data.code"))).isEqualTo("UNAVAILABLE");
		assertThat(jdbc.queryForObject("select count(*) from short_links where target_type = 'SERVICE' and target_id = ?", Long.class, "" + svc))
			.isEqualTo(1);
	}

	// Q333~335·운영진 우선
	@Test
	void adminDisableOverridesOwnerAndDoesNotTouchDefaultSharing() throws Exception {
		var owner = createUser("cp_owner6");
		var admin = createUser("cp_admin6");
		// 운영진 권한은 서버의 DB 현재 값으로 확인한다(세션 역할만으로는 통과하지 못한다)
		em.flush();
		em.createNativeQuery("update users set role = 'ADMIN' where user_id = :u").setParameter("u", admin.getId()).executeUpdate();
		em.clear();
		long svc = createService(owner, "https://example.com/cp6").getId();
		long c = createCampaign(owner, "SERVICE", svc, "악성 의심", "COMMUNITY");
		String link = code(c, "CAMPAIGN_LINK");
		String qr = code(c, "CAMPAIGN_QR");
		String def = JsonPath.read(send(post("/api/short-links"), owner, "{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc + "\"}")
			.andReturn().getResponse().getContentAsString(), "$.data.code");

		// 일반 회원은 관리자 API를 쓸 수 없다
		send(post("/api/admin/campaigns/" + c + "/disable"), owner, "{\"reason\":\"x\"}").andExpect(status().isForbidden());
		send(get("/api/admin/campaigns"), owner, null).andExpect(status().isForbidden());

		// QR 코드만 강제 비활성화: 제작자가 켤 수 없고 링크는 영향 없음
		send(post("/api/admin/campaigns/" + c + "/qr/disable"), admin, "{\"reason\":\"스팸\"}", true).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.qrAdminDisabled").value(true));
		assertThat(resolveStatus(qr)).isEqualTo("UNAVAILABLE");
		assertThat(resolveStatus(link)).isEqualTo("OK");
		send(put("/api/campaigns/" + c + "/qr"), owner, "{\"active\":true}").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("CAMPAIGN_403_02"));
		send(post("/api/analytics/events"), null, batch(id(), shared("SERVICE", svc, "qr", c, "qr")));
		assertThat(storedCampaignEvents(c)).isZero();

		// 캠페인 전체 강제 비활성화: 활성화·QR 코드 재활성화 우회 불가, 링크도 막힘, 귀속 중단. 응답에는 사유를 싣지 않는다
		send(post("/api/admin/campaigns/" + c + "/disable"), admin, "{\"reason\":\"악성\"}", true).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("ADMIN_DISABLED"));
		send(put("/api/campaigns/" + c + "/active"), owner, "{\"active\":true}").andExpect(status().isForbidden());
		send(put("/api/campaigns/" + c + "/qr"), owner, "{\"active\":true}").andExpect(status().isForbidden());
		send(get("/api/campaigns/" + c), owner, null).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("ADMIN_DISABLED"))
			.andExpect(jsonPath("$.data.adminDisabledReason").doesNotExist());
		assertThat(resolveStatus(link)).isEqualTo("UNAVAILABLE");
		send(post("/api/analytics/events"), null, batch(id(), shared("SERVICE", svc, "link", c, "link")));
		assertThat(storedCampaignEvents(c)).isZero();
		// 기본 공유 주소와 연결 자산은 그대로
		assertThat(resolveStatus(def)).isEqualTo("OK");

		// 운영진이 해제하면 제작자가 꺼 둔 상태가 아니므로 다시 열린다(QR 코드는 별도로 해제)
		send(post("/api/admin/campaigns/" + c + "/enable"), admin, null, true).andExpect(status().isOk());
		assertThat(resolveStatus(link)).isEqualTo("OK");
		assertThat(resolveStatus(qr)).isEqualTo("UNAVAILABLE");
		send(post("/api/admin/campaigns/" + c + "/qr/enable"), admin, null, true).andExpect(status().isOk());
		assertThat(resolveStatus(qr)).isEqualTo("OK");
		send(get("/api/admin/campaigns?campaignId=" + c), admin, null, true).andExpect(status().isOk())
			.andExpect(jsonPath("$.data[0].ownerId").value(owner.getId().toString()))
			.andExpect(jsonPath("$.data[0].targetId").value("" + svc));
		assertThat(jdbc.queryForObject("select count(*) from campaign_admin_actions where campaign_id = ?", Long.class, c)).isEqualTo(4);
		send(post("/api/admin/campaigns/999999/disable"), admin, null, true).andExpect(status().isNotFound());
	}

	// Q256~260: 성과 읽기. 소유자만, 링크·QR 코드 구분, 한 행동은 한 캠페인에만, 공식 성과에 더하지 않는다
	@Test
	void metricsAreOwnerOnlySplitByPathAndNeverInflateOfficialCounts() throws Exception {
		var owner = createUser("cp_owner7");
		var other = createUser("cp_other7");
		var visitor = createUser("cp_visitor7");
		long svc = createService(owner, "https://example.com/cp7").getId();
		long a = createCampaign(owner, "SERVICE", svc, "A", "SNS");
		long b = createCampaign(owner, "SERVICE", svc, "B", "COMMUNITY");
		consents.grant(visitor.getId());
		String s1 = id(), s2 = id(), s3 = id();
		// s1: A 링크 → B QR 코드 순으로 유입(최초 유입 A에 귀속) 뒤 이용하기·저장, s2: A QR 코드 유입만, s3: 캠페인 없이 방문
		Instant t0 = Instant.now().minusSeconds(300);
		send(post("/api/analytics/events"), visitor, batch(s1,
				withTime(shared("SERVICE", svc, "link", a, "link"), t0), withTime(shared("SERVICE", svc, "qr", b, "qr"), t0.plusSeconds(10))));
		send(post("/api/analytics/events"), null, batch(s2, withTime(shared("SERVICE", svc, "qr", a, "qr"), t0.plusSeconds(20))));
		send(post("/api/analytics/events"), null, batch(s3, shared("SERVICE", svc, "link", null, null)));
		String ctx1 = "{\"sessionId\":\"" + s1 + "\",\"visitorKey\":\"" + id() + "\",\"placement\":\"detail\"}";
		send(post("/api/services/" + svc + "/events/LAUNCH"), visitor, ctx1).andExpect(status().isOk());
		send(post("/api/services/" + svc + "/events/LAUNCH"), visitor, ctx1).andExpect(status().isOk());
		send(put("/api/services/" + svc + "/reactions/SAVE").header("X-Analytics-Session", s1), visitor, null).andExpect(status().isOk());
		em.flush();

		long viewsBefore = jdbc.queryForObject("select count(*) from service_events where service_id = ? and event_type = 'VIEW'", Long.class, svc);
		long launchesBefore = jdbc.queryForObject("select count(*) from service_events where service_id = ? and event_type = 'LAUNCH' and is_counted", Long.class, svc);
		LocalDate today = LocalDate.now(KST);
		String qs = "?from=" + today + "&to=" + today;
		String ra = send(get("/api/campaigns/" + a + "/metrics" + qs), owner, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<String>read(ra, "$.data.source")).isEqualTo("RAW");
		assertThat(JsonPath.<Number>read(ra, "$.data.paths.link.inflowEvents.value").longValue()).isEqualTo(1);
		assertThat(JsonPath.<Number>read(ra, "$.data.paths.qr.inflowEvents.value").longValue()).isEqualTo(1);
		assertThat(JsonPath.<Number>read(ra, "$.data.total.inflowEvents.value").longValue()).isEqualTo(2);
		assertThat(JsonPath.<Number>read(ra, "$.data.total.inflowSessions.value").longValue()).isEqualTo(2);
		assertThat(JsonPath.<Number>read(ra, "$.data.total.visitors.value").longValue()).isEqualTo(2);
		// 이용하기 클릭은 같은 서비스·세션의 최초 유효 1건, 최초 유입 캠페인 A의 링크 경로에 귀속
		assertThat(JsonPath.<Number>read(ra, "$.data.paths.link.launches.value").longValue()).isEqualTo(1);
		assertThat(JsonPath.<Number>read(ra, "$.data.paths.qr.launches.value").longValue()).isZero();
		assertThat(JsonPath.<Number>read(ra, "$.data.total.reactions.value").longValue()).isEqualTo(1);
		assertThat(JsonPath.<Number>read(ra, "$.data.total.conversion.numerator").longValue()).isEqualTo(1);
		assertThat(JsonPath.<Number>read(ra, "$.data.total.conversion.denominator").longValue()).isEqualTo(2);
		// B는 같은 세션의 두 번째 유입이라 이용하기·반응이 귀속되지 않는다(중복 가산 없음)
		String rb = send(get("/api/campaigns/" + b + "/metrics" + qs), owner, null).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<Number>read(rb, "$.data.total.inflowEvents.value").longValue()).isEqualTo(1);
		assertThat(JsonPath.<Number>read(rb, "$.data.total.launches.value").longValue()).isZero();
		assertThat(JsonPath.<Number>read(rb, "$.data.total.reactions.value").longValue()).isZero();
		// 공식 성과는 캠페인과 무관하게 그대로
		assertThat(jdbc.queryForObject("select count(*) from service_events where service_id = ? and event_type = 'VIEW'", Long.class, svc)).isEqualTo(viewsBefore);
		assertThat(jdbc.queryForObject("select count(*) from service_events where service_id = ? and event_type = 'LAUNCH' and is_counted", Long.class, svc)).isEqualTo(launchesBefore);

		// 소유자가 아닌 회원·팀 소속원·비로그인은 접근할 수 없다(존재 여부도 숨김)
		send(get("/api/campaigns/" + a + "/metrics" + qs), other, null).andExpect(status().isNotFound());
		send(get("/api/campaigns/" + a + "/metrics" + qs), null, null).andExpect(status().isUnauthorized());
		send(get("/api/campaigns/" + a), other, null).andExpect(status().isNotFound());
		send(get("/api/campaigns/" + a + "/metrics?from=" + today.plusDays(1) + "&to=" + today.plusDays(1)), owner, null).andExpect(status().isBadRequest());
	}

	String withTime(String event, Instant at) {
		return event.substring(0, event.length() - 1) + ",\"occurredAt\":\"" + at + "\"}";
	}

	@Test
	void modelCampaignHasNoLaunchOrReactionMetricsAndRollupKeepsHistory() throws Exception {
		var owner = createUser("cp_owner8");
		long col = collectionId(owner);
		long c = createCampaign(owner, "COLLECTION", col, "모음 홍보", "SNS");
		send(post("/api/analytics/events"), null, batch(id(), shared("COLLECTION", col, "link", c, "link"))).andExpect(status().isOk());
		LocalDate today = LocalDate.now(KST);
		String r = send(get("/api/campaigns/" + c + "/metrics?from=" + today + "&to=" + today), owner, null).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<Number>read(r, "$.data.total.inflowEvents.value").longValue()).isEqualTo(1);
		assertThat(JsonPath.<String>read(r, "$.data.total.launches.status")).isEqualTo("NOT_APPLICABLE");
		assertThat(JsonPath.<String>read(r, "$.data.total.conversion.status")).isEqualTo("NOT_APPLICABLE");

		// 일별 집계는 원본을 다시 계산해 같은 값을 만들고, 원본 보관 범위를 벗어난 기간은 집계 값만 돌려준다
		metrics.aggregateDay(today);
		metrics.aggregateDay(today);
		assertThat(jdbc.queryForObject("select sum(inflow_events) from campaign_daily where campaign_id = ? and day = ?", Long.class, c, Date.valueOf(today)))
			.isEqualTo(1);
		LocalDate old = today.minusMonths(14);
		jdbc.update("insert into campaign_daily (day, campaign_id, path, inflow_events, launches, reactions) values (?, ?, 'qr', 7, 3, 2)", Date.valueOf(old), c);
		for (LocalDate d : List.of(old, old.plusDays(1))) {
			jdbc.update("insert into analytics_coverage_days (day, aggregated_at) values (?, now()) on conflict (day) do update set aggregated_at = now()", Date.valueOf(d));
		}
		String old1 = send(get("/api/campaigns/" + c + "/metrics?from=" + old + "&to=" + old.plusDays(1)), owner, null).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<String>read(old1, "$.data.source")).isEqualTo("ROLLUP");
		assertThat(JsonPath.<Number>read(old1, "$.data.paths.qr.inflowEvents.value").longValue()).isEqualTo(7);
		assertThat(JsonPath.<String>read(old1, "$.data.paths.qr.visitors.status")).isEqualTo("UNAVAILABLE");
		assertThat(JsonPath.<Object>read(old1, "$.data.paths.qr.visitors.value")).isNull();
		// 수집하지 않은 기간은 0이 아니라 값 없음
		String none = send(get("/api/campaigns/" + c + "/metrics?from=" + today.minusDays(40) + "&to=" + today.minusDays(39)), owner, null)
			.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<String>read(none, "$.data.source")).isEqualTo("NONE");
		assertThat(JsonPath.<Object>read(none, "$.data.total.inflowEvents.value")).isNull();
	}

}
