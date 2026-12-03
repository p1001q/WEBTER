package com.webter.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.webter.DomainFixtureTest;
import com.webter.domain.upload.service.ImageVerifier;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 수요조사·출시 후 성과: 출시 당시 집계 스냅샷(신규 발송만), 현재 집계와 구분, 재시도 멱등, 과거 발송은 복원 불가 표시,
// 개인 투표·실제 이용 연결 없음, 권한. 각 테스트는 롤백된다.
@TestPropertySource(properties = "app.analytics.enabled=true")
class LaunchPerformanceTests extends DomainFixtureTest {

	static final java.time.ZoneId KST = java.time.ZoneId.of("Asia/Seoul");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@MockitoBean
	ImageVerifier images;

	User author;

	User s1;

	User s2;

	User s3;

	@BeforeEach
	void setUp() {
		author = createUser("lp_author");
		s1 = createUser("lp_s1");
		s2 = createUser("lp_s2");
		s3 = createUser("lp_s3");
		em.flush();
		when(images.isOwnUrl(anyString())).thenReturn(false);
	}

	static RequestPostProcessor as(User user) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList("ROLE_USER")));
	}

	ResultActions send(MockHttpServletRequestBuilder b, User by) throws Exception {
		return mvc.perform(b.with(as(by)).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	long devPost(User by, String title) throws Exception {
		String res = send(post("/api/community/posts").content("{\"board\":\"DEVELOPER\",\"title\":\"" + title + "\",\"body\":\"본문\"}"), by)
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return Long.parseLong(JsonPath.read(res, "$.data.id"));
	}

	long count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	void vote(long post, User u, String choice) throws Exception {
		send(put("/api/community/posts/" + post + "/vote").content("{\"choice\":\"" + choice + "\"}"), u).andExpect(status().isOk());
	}

	void subscribe(long post, User u) throws Exception {
		send(put("/api/community/posts/" + post + "/launch-subscription"), u).andExpect(status().isOk());
	}

	void opinion(long post, User u, String text) throws Exception {
		send(put("/api/community/posts/" + post + "/opinions/mine").content("{\"content\":\"" + text + "\"}"), u).andExpect(status().isOk());
	}

	ResultActions perf(User u, String query) throws Exception {
		return mvc.perform(get("/api/creator-analytics/launch-performance" + query).with(as(u)));
	}

	@Test
	void sendingStoresOneSnapshotAtomicallyAndLaterChangesNeverRewriteIt() throws Exception {
		var service = createService(author, "https://example.com/lp1");
		em.flush();
		long post = devPost(author, "곧 출시");
		vote(post, s1, "YES");
		vote(post, s2, "CONDITIONAL");
		vote(post, s3, "NO");
		subscribe(post, s1);
		subscribe(post, s2);
		opinion(post, s2, "기대돼요");
		String launch = "/api/community/posts/" + post + "/launch";
		String body = "{\"serviceId\":" + service.getId() + ",\"message\":\"출시했어요\",\"expectedRecipients\":2}";
		send(post(launch).content(body), author).andExpect(status().isOk());
		var snap = jdbc.queryForMap("select * from community_launch_snapshots where post_id = ?", post);
		assertThat(snap).containsEntry("voter_count", 3).containsEntry("yes_count", 1).containsEntry("conditional_count", 1)
			.containsEntry("no_count", 1).containsEntry("subscriber_count", 2).containsEntry("opinion_count", 1);
		Timestamp captured = (Timestamp) snap.get("captured_at");

		// 발송 뒤 현재 집계가 바뀌어도(투표 취소·의견 추가) 출시 당시 값은 그대로다
		jdbc.update("delete from community_votes where post_id = ? and user_id = ?", post, s1.getId());
		opinion(post, s3, "저도 의견");
		// 같은 요청 재시도(응답을 못 받은 경우)는 스냅샷을 다시 만들거나 바꾸지 않는다
		send(post(launch).content(body), author).andExpect(status().isOk());
		assertThat(count("select count(*) from community_launch_snapshots where post_id = ?", post)).isEqualTo(1);
		var again = jdbc.queryForMap("select * from community_launch_snapshots where post_id = ?", post);
		assertThat(again).containsEntry("voter_count", 3).containsEntry("opinion_count", 1);
		assertThat(again.get("captured_at")).isEqualTo(captured);

		// 거절된 발송(확인 인원 불일치)은 발송 기록도 스냅샷도 남기지 않는다
		long rejected = devPost(author, "거절 시험");
		var other = createService(author, "https://example.com/lp1b");
		em.flush();
		subscribe(rejected, s1);
		send(post("/api/community/posts/" + rejected + "/launch")
			.content("{\"serviceId\":" + other.getId() + ",\"expectedRecipients\":5}"), author).andExpect(status().isConflict());
		assertThat(count("select count(*) from community_launch_snapshots where post_id = ?", rejected)).isZero();
		assertThat(count("select count(*) from community_launches where post_id = ?", rejected)).isZero();

		// 화면 값: 출시 당시(보존된) 집계. 현재 집계(투표 2·의견 2)가 아니다
		perf(author, "").andExpect(status().isOk()).andExpect(jsonPath("$.data.windowDays").value(30))
			.andExpect(jsonPath("$.data.launches.length()").value(1))
			.andExpect(jsonPath("$.data.launches[0].postId").value(post))
			.andExpect(jsonPath("$.data.launches[0].serviceId").value(service.getId()))
			.andExpect(jsonPath("$.data.launches[0].before.state").value("RECORDED"))
			.andExpect(jsonPath("$.data.launches[0].before.voters").value(3))
			.andExpect(jsonPath("$.data.launches[0].before.yes").value(1))
			.andExpect(jsonPath("$.data.launches[0].before.conditional").value(1))
			.andExpect(jsonPath("$.data.launches[0].before.no").value(1))
			.andExpect(jsonPath("$.data.launches[0].before.yesRate").value(org.hamcrest.Matchers.closeTo(1.0 / 3, 1e-9)))
			.andExpect(jsonPath("$.data.launches[0].before.subscribers").value(2))
			.andExpect(jsonPath("$.data.launches[0].before.opinions").value(1))
			.andExpect(jsonPath("$.data.launches[0].before.notifiedRecipients").value(2))
			// 발송 다음 날부터가 출시 후 구간이라 오늘 발송이면 아직 시작 전이다(값을 만들지 않는다)
			.andExpect(jsonPath("$.data.launches[0].state").value("NOT_STARTED"))
			.andExpect(jsonPath("$.data.launches[0].after").value(org.hamcrest.Matchers.nullValue()));
	}

	@Test
	void legacyLaunchWithoutSnapshotIsNotRecordedAndNeverBackfilledFromCurrentCounts() throws Exception {
		var service = createService(author, "https://example.com/lp2");
		em.flush();
		long post = devPost(author, "과거 출시");
		vote(post, s1, "YES");
		subscribe(post, s1);
		// 이 기능 이전의 발송 기록(스냅샷 없음)
		jdbc.update("insert into community_launches (post_id, service_id, message, recipient_count, sent_by, created_at) values (?, ?, null, 1, ?, ?)",
				post, service.getId(), author.getId(), Timestamp.from(Instant.now().minusSeconds(10L * 86_400)));
		// 같은 요청 재시도 경로도 현재 집계로 과거 스냅샷을 만들지 않는다
		send(post("/api/community/posts/" + post + "/launch").content("{\"serviceId\":" + service.getId() + ",\"expectedRecipients\":1}"), author)
			.andExpect(status().isOk());
		assertThat(count("select count(*) from community_launch_snapshots")).isZero();
		perf(author, "").andExpect(status().isOk()).andExpect(jsonPath("$.data.launches[0].before.state").value("NOT_RECORDED"))
			.andExpect(jsonPath("$.data.launches[0].before.voters").value(org.hamcrest.Matchers.nullValue()))
			.andExpect(jsonPath("$.data.launches[0].before.subscribers").value(org.hamcrest.Matchers.nullValue()))
			.andExpect(jsonPath("$.data.launches[0].before.yesRate").value(org.hamcrest.Matchers.nullValue()))
			// 발송 당시 알림 수신 인원은 V28부터 기록돼 있어 그대로 보여 준다
			.andExpect(jsonPath("$.data.launches[0].before.notifiedRecipients").value(1))
			.andExpect(jsonPath("$.data.launches[0].state").value("READY"));
	}

	@Test
	void afterLaunchUsesExistingValidMetricsFromTheDayAfterSendingOnly() throws Exception {
		var service = createService(author, "https://example.com/lp3");
		em.flush();
		long post = devPost(author, "출시 후");
		subscribe(post, s1);
		send(post("/api/community/posts/" + post + "/launch").content("{\"serviceId\":" + service.getId() + ",\"expectedRecipients\":1}"), author)
			.andExpect(status().isOk());
		Instant sent = Instant.now().minusSeconds(10L * 86_400);
		jdbc.update("update community_launches set created_at = ? where post_id = ?", Timestamp.from(sent), post);
		LocalDate sentDay = sent.atZone(KST).toLocalDate();
		// 발송일 당일(제외)·다음 날(포함)·발송 후 31일째(7일 창 밖)
		view(service.getId(), sentDay.atTime(10, 0).atZone(KST).toInstant(), true);
		view(service.getId(), sentDay.plusDays(1).atTime(10, 0).atZone(KST).toInstant(), true);
		view(service.getId(), sentDay.plusDays(2).atTime(10, 0).atZone(KST).toInstant(), true);
		view(service.getId(), sentDay.plusDays(9).atTime(10, 0).atZone(KST).toInstant(), true);
		perf(author, "?days=7").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.windowDays").value(7))
			.andExpect(jsonPath("$.data.launches[0].state").value("READY"))
			.andExpect(jsonPath("$.data.launches[0].afterPeriod.from").value(sentDay.plusDays(1).toString()))
			.andExpect(jsonPath("$.data.launches[0].afterPeriod.to").value(sentDay.plusDays(7).toString()))
			.andExpect(jsonPath("$.data.launches[0].afterComplete").value(true))
			.andExpect(jsonPath("$.data.launches[0].after.metrics.official.views").value(2))
			.andExpect(jsonPath("$.data.launches[0].after.reactions.save.added").value(0))
			// 상세 분석 수집이 없던 구간의 순방문자는 0이 아니라 미수집이다
			.andExpect(jsonPath("$.data.launches[0].after.metrics.detail.detailVisitors.status").value("NOT_COLLECTED"));
		perf(author, "?days=14").andExpect(jsonPath("$.data.launches[0].after.metrics.official.views").value(3))
			.andExpect(jsonPath("$.data.launches[0].afterComplete").value(false));
		perf(author, "?days=5").andExpect(status().isBadRequest());
	}

	void view(long service, Instant at, boolean counted) {
		jdbc.update("""
				insert into service_events (service_id, actor_key, event_type, is_counted, occurred_at)
				values (?, ?, 'VIEW', ?, ?)""", service, "ip:" + UUID.randomUUID(), counted, Timestamp.from(at));
	}

	@Test
	void onlyTheSenderSeesTheirLaunchesAndNoPersonalVoteOrUsageLinkExists() throws Exception {
		var service = createService(author, "https://example.com/lp4");
		var teamOwner = createUser("lp_teamowner");
		long team = createTeam(teamOwner, "lp_team");
		var teamService = createTeamService(team, teamOwner, "https://example.com/lp4t");
		em.flush();
		long post = devPost(author, "개인 출시");
		subscribe(post, s1);
		send(post("/api/community/posts/" + post + "/launch").content("{\"serviceId\":" + service.getId() + ",\"expectedRecipients\":1}"), author)
			.andExpect(status().isOk());
		mvc.perform(get("/api/creator-analytics/launch-performance")).andExpect(status().isUnauthorized());
		// 다른 회원(투표자 포함)에게는 이 출시 성과가 보이지 않는다
		perf(s1, "").andExpect(status().isOk()).andExpect(jsonPath("$.data.launches.length()").value(0));
		perf(createUser("lp_stranger"), "").andExpect(jsonPath("$.data.launches.length()").value(0));
		// 팀 소유 서비스를 연결한 출시는 상세 분석을 보류한다(사후 소유 변경 포함)
		jdbc.update("update community_launches set service_id = ? where post_id = ?", teamService.getId(), post);
		perf(author, "").andExpect(jsonPath("$.data.launches[0].state").value("TEAM_SERVICE_HELD"))
			.andExpect(jsonPath("$.data.launches[0].after").value(org.hamcrest.Matchers.nullValue()))
			.andExpect(jsonPath("$.data.launches[0].before.state").value("RECORDED"));
		jdbc.update("update community_launches set service_id = null where post_id = ?", post);
		perf(author, "").andExpect(jsonPath("$.data.launches[0].state").value("SERVICE_REMOVED"));
		// 스냅샷은 합계만 저장한다: 사용자·선택·세션 열이 없다
		List<String> cols = jdbc.queryForList(
				"select column_name from information_schema.columns where table_name = 'community_launch_snapshots'", String.class);
		assertThat(cols).containsExactlyInAnyOrder("post_id", "voter_count", "yes_count", "conditional_count", "no_count",
				"subscriber_count", "opinion_count", "captured_at");
		// 응답에도 개인 식별자·외부 이용 추적 필드가 없다
		String json = perf(author, "").andReturn().getResponse().getContentAsString();
		assertThat(json).doesNotContain(s1.getId().toString()).doesNotContain("userId").doesNotContain("sessionId")
			.doesNotContain("visitorKey");
	}

}
