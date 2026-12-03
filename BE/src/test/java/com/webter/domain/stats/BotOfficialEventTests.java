package com.webter.domain.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 식별 가능한 검색로봇·미리보기 요청은 공식 VIEW·LAUNCH, 상세 분석 연결, 모음터 이동 집계를 만들지 않고, 일반 사용자 집계는 그대로다.
@TestPropertySource(properties = "app.analytics.enabled=true")
class BotOfficialEventTests extends DomainFixtureTest {

	static final List<String> BOTS = List.of("Googlebot/2.1 (+http://www.google.com/bot.html)", "Mozilla/5.0 (compatible; bingbot/2.0)",
			"Mozilla/5.0 AppleWebKit/537.36 (compatible; GPTBot/1.1)", "Mozilla/5.0 (compatible; PerplexityBot/1.0)",
			"Mozilla/5.0 AppleWebKit/537.36 (KHTML, like Gecko; compatible; ChatGPT-User/1.0)", "Perplexity-User/1.0",
			"facebookexternalhit/1.1", "Mozilla/5.0 (compatible; Yeti/1.1; +http://naver.me/spd) crawler", "Mozilla/5.0 HeadlessChrome/120.0",
			"Mozilla/5.0 Chrome-Lighthouse");

	static final String SESSION = "55555555-5555-4555-8555-555555555555";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	static RequestPostProcessor as(User user) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList("ROLE_USER")));
	}

	ResultActions record(long sid, String type, String ua, String ip, User user, boolean withContext) throws Exception {
		var b = post("/api/services/{sid}/events/{type}", sid, type).with(csrf()).with(r -> {
			r.setRemoteAddr(ip);
			return r;
		});
		if (ua != null) {
			b = b.header("User-Agent", ua);
		}
		if (user != null) {
			b = b.with(as(user));
		}
		if (withContext) {
			b = b.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sessionId\":\"" + SESSION + "\",\"visitorKey\":\"66666666-6666-4666-8666-666666666666\",\"placement\":\"card\"}");
		}
		return mvc.perform(b);
	}

	long count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	@Test
	void identifiableBotsNeverCreateOfficialEventsContextsOrCountBlocks() throws Exception {
		var owner = createUser("bot_owner");
		var member = createUser("bot_member");
		long sid = createService(owner, "https://example.com/bot1").getId();
		em.flush();
		int i = 0;
		for (String ua : BOTS) {
			String ip = "203.0.113." + (10 + i++);
			record(sid, "VIEW", ua, ip, null, true).andExpect(status().isOk()).andExpect(jsonPath("$.data.analytics").value("bot"));
			record(sid, "LAUNCH", ua, ip, null, true).andExpect(status().isOk()).andExpect(jsonPath("$.data.analytics").value("bot"));
			// 로그인한 상태의 로봇 요청도 같다
			record(sid, "VIEW", ua, ip, member, false).andExpect(status().isOk());
		}
		assertThat(count("select count(*) from service_events where service_id = ?", sid)).isZero();
		assertThat(count("select count(*) from service_event_contexts where service_id = ?", sid)).isZero();
		assertThat(count("select count(*) from service_count_blocks where service_id = ?", sid)).isZero();
		// 봇이 많이 호출해도 이용하기 한도·차단 상태가 만들어지지 않아 같은 주소의 일반 사용자가 정상 집계된다
		record(sid, "LAUNCH", "Mozilla/5.0 (Macintosh) AppleWebKit/605.1.15 Safari/605.1.15", "203.0.113.10", null, false)
			.andExpect(jsonPath("$.data.analytics").value("none"));
		assertThat(count("select count(*) from service_events where service_id = ? and is_counted and event_type = 'LAUNCH'", sid))
			.isEqualTo(1);
	}

	@Test
	void normalUsersAndRequestsWithoutUserAgentStillCountAsBefore() throws Exception {
		var owner = createUser("bot_owner2");
		var member = createUser("bot_member2");
		long sid = createService(owner, "https://example.com/bot2").getId();
		em.flush();
		String browser = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Safari/604.1";
		record(sid, "VIEW", browser, "203.0.113.50", null, false).andExpect(status().isOk()).andExpect(jsonPath("$.data.analytics").value("none"));
		record(sid, "VIEW", null, "203.0.113.51", null, false).andExpect(status().isOk());
		record(sid, "VIEW", browser, "203.0.113.52", member, false).andExpect(status().isOk());
		record(sid, "LAUNCH", browser, "203.0.113.50", member, false).andExpect(status().isOk());
		// 소유자 본인은 기존대로 SELF로 제외된다(봇과 무관)
		record(sid, "VIEW", browser, "203.0.113.53", owner, false).andExpect(status().isOk());
		assertThat(count("select count(*) from service_events where service_id = ? and is_counted and event_type = 'VIEW'", sid)).isEqualTo(3);
		assertThat(count("select count(*) from service_events where service_id = ? and is_counted and event_type = 'LAUNCH'", sid)).isEqualTo(1);
		assertThat(count("select count(*) from service_events where service_id = ? and excluded_reason = 'SELF'", sid)).isEqualTo(1);
	}

	@Test
	void botsDoNotRecordCollectionServiceClicks() throws Exception {
		var owner = createUser("bot_owner3");
		long sid = createService(owner, "https://example.com/bot3").getId();
		em.flush();
		long col = jdbc.queryForObject("""
				insert into collections (owner_user_id, title, summary, visibility, created_by) values (?, '모음', '요약', 'PUBLIC', ?)
				returning collection_id""", Long.class, owner.getId(), owner.getId());
		jdbc.update("insert into collection_items (collection_id, service_id, position) values (?, ?, 0)", col, sid);
		String body = "{\"serviceId\":" + sid + "}";
		mvc.perform(post("/api/collections/{id}/service-clicks", col).with(csrf()).header("User-Agent", "Googlebot/2.1")
			.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
		assertThat(count("select count(*) from collection_service_clicks where collection_id = ?", col)).isZero();
		mvc.perform(post("/api/collections/{id}/service-clicks", col).with(csrf())
			.header("User-Agent", "Mozilla/5.0 (Macintosh) AppleWebKit/605.1.15 Safari/605.1.15")
			.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
		assertThat(count("select count(*) from collection_service_clicks where collection_id = ? and counted", col)).isEqualTo(1);
	}

}
