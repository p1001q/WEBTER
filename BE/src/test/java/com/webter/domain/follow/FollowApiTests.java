package com.webter.domain.follow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.webter.DomainFixtureTest;
import com.webter.domain.upload.service.ImageVerifier;
import com.webter.domain.user.entity.User;
import com.webter.domain.webservice.service.UrlProbe;
import com.webter.domain.webservice.service.WebRiskClient;
import com.webter.global.security.SessionPrincipal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 팔로우 관계 규칙, 공개 목록, 팀 가입 시 관계 제거, 신규 서비스 최초 공개 알림을 확인한다. 각 테스트는 롤백된다.
class FollowApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@MockitoBean
	UrlProbe probe;

	@MockitoBean
	WebRiskClient webRisk;

	@MockitoBean
	ImageVerifier images;

	User maker;

	User fan;

	User other;

	@BeforeEach
	void setUp() {
		maker = createUser("fw_maker");
		fan = createUser("fw_fan");
		other = createUser("fw_other");
		em.flush();
		when(probe.isReachable(anyString())).thenReturn(true);
		when(webRisk.check(anyString())).thenAnswer(inv -> new WebRiskClient.Result(false, Instant.now().plusSeconds(600)));
	}

	@Test
	void followingIsImmediateIdempotentPublicAndRejectsSelf() throws Exception {
		mvc.perform(post("/api/users/" + maker.getId() + "/follow").with(as(fan)).with(csrf()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.followerCount").value(1))
			.andExpect(jsonPath("$.data.viewerFollowing").value(true));
		// 같은 요청을 다시 해도 관계는 하나다
		mvc.perform(post("/api/users/" + maker.getId() + "/follow").with(as(fan)).with(csrf()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.followerCount").value(1));
		assertThat(jdbc.queryForObject("select count(*) from user_follows", Long.class)).isEqualTo(1);
		// 자기 자신은 불가
		mvc.perform(post("/api/users/" + fan.getId() + "/follow").with(as(fan)).with(csrf()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FOLLOW_409_01"));
		// 없는 회원
		mvc.perform(post("/api/users/" + java.util.UUID.randomUUID() + "/follow").with(as(fan)).with(csrf()))
			.andExpect(status().isNotFound());
		// 비로그인은 팔로우할 수 없다
		mvc.perform(post("/api/users/" + maker.getId() + "/follow").with(csrf())).andExpect(status().isUnauthorized());

		// 팔로워·팔로잉 목록과 인원은 로그인 없이 볼 수 있다
		mvc.perform(get("/api/users/" + maker.getId() + "/follow-summary"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.followerCount").value(1))
			.andExpect(jsonPath("$.data.followingCount").value(0))
			.andExpect(jsonPath("$.data.viewerFollowing").value(false));
		mvc.perform(get("/api/users/" + maker.getId() + "/followers"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[0].kind").value("USER"))
			.andExpect(jsonPath("$.data.items[0].handle").value("fw_fan"));
		mvc.perform(get("/api/users/" + fan.getId() + "/following"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[0].handle").value("fw_maker"));

		// 새로 팔로우하면 상대에게 새 팔로워 알림이 한 건 간다(같은 요청을 반복해도 한 건)
		assertThat(jdbc.queryForObject("select count(*) from notifications where notification_type = 'NEW_FOLLOWER' and recipient_id = ? and actor_id = ?",
			Long.class, maker.getId(), fan.getId())).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from notifications where recipient_id = ?", Long.class, fan.getId())).isZero();

		mvc.perform(delete("/api/users/" + maker.getId() + "/follow").with(as(fan)).with(csrf()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.followerCount").value(0));
		// 이미 해제한 뒤 다시 해제해도 오류가 없다
		mvc.perform(delete("/api/users/" + maker.getId() + "/follow").with(as(fan)).with(csrf())).andExpect(status().isOk());
		// 해제 후 다시 팔로우해도 알림은 늘지 않는다
		mvc.perform(post("/api/users/" + maker.getId() + "/follow").with(as(fan)).with(csrf())).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select count(*) from notifications where notification_type = 'NEW_FOLLOWER'", Long.class)).isEqualTo(1);
		// 알림을 끈 회원에게는 가지 않는다
		mvc.perform(put("/api/notifications/settings/NEW_FOLLOWER").with(as(other)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isOk());
		mvc.perform(post("/api/users/" + other.getId() + "/follow").with(as(fan)).with(csrf())).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select count(*) from notifications where recipient_id = ?", Long.class, other.getId())).isZero();
	}

	@Test
	void followListsPageByCursor() throws Exception {
		for (User u : List.of(fan, other)) {
			mvc.perform(post("/api/users/" + maker.getId() + "/follow").with(as(u)).with(csrf())).andExpect(status().isOk());
		}
		String first = mvc.perform(get("/api/users/" + maker.getId() + "/followers").param("limit", "1"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.items.length()").value(1)).andReturn().getResponse()
			.getContentAsString();
		String cursor = JsonPath.read(first, "$.data.nextCursor");
		mvc.perform(get("/api/users/" + maker.getId() + "/followers").param("limit", "1").param("cursor", cursor))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.nextCursor").doesNotExist());
	}

	@Test
	void teamsCanBeFollowedButNotByMembersAndJoiningRemovesTheRelationWithoutRestoringIt() throws Exception {
		long team = createTeam(maker, "fw-team");
		mvc.perform(post("/api/teams/" + team + "/follow").with(as(maker)).with(csrf()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FOLLOW_409_02"));
		mvc.perform(post("/api/teams/" + team + "/follow").with(as(fan)).with(csrf()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.followerCount").value(1))
			.andExpect(jsonPath("$.data.followingCount").doesNotExist());
		mvc.perform(get("/api/teams/" + team + "/followers"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].handle").value("fw_fan"));
		mvc.perform(get("/api/users/" + fan.getId() + "/following"))
			.andExpect(jsonPath("$.data.items[0].kind").value("TEAM"))
			.andExpect(jsonPath("$.data.items[0].handle").value("fw-team"));

		// 팔로우한 팀에 가입하면 관계가 사라지고, 탈퇴해도 되살아나지 않는다
		String joined = mvc.perform(post("/api/teams/" + team + "/join-code").with(as(maker)).with(csrf()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String code = JsonPath.read(joined, "$.data.code");
		mvc.perform(post("/api/teams/join").with(as(fan)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"" + code + "\"}")).andExpect(status().isOk());
		mvc.perform(get("/api/teams/" + team + "/follow-summary").with(as(fan)))
			.andExpect(jsonPath("$.data.followerCount").value(0)).andExpect(jsonPath("$.data.viewerFollowing").value(false));
		mvc.perform(delete("/api/teams/" + team + "/members/me").with(as(fan)).with(csrf())).andExpect(status().isOk());
		mvc.perform(get("/api/teams/" + team + "/follow-summary").with(as(fan)))
			.andExpect(jsonPath("$.data.followerCount").value(0)).andExpect(jsonPath("$.data.viewerFollowing").value(false));

		// 팀을 지우면 관계도 정리된다
		mvc.perform(post("/api/teams/" + team + "/follow").with(as(other)).with(csrf())).andExpect(status().isOk());
		jdbc.update("delete from teams where team_id = ?", team);
		assertThat(jdbc.queryForObject("select count(*) from user_follows", Long.class)).isZero();
	}

	@Test
	void newServicesNotifyOnlyTheRightFollowersOnFirstPublishAndNeverRetroactively() throws Exception {
		long team = createTeam(maker, "fw-pub");
		// 서비스가 이미 있는 상태에서 팔로우해도 과거 서비스 알림은 가지 않는다
		var old = createService(maker, "https://old.example.test");
		em.flush();
		follow(fan, "/api/users/" + maker.getId());
		follow(other, "/api/teams/" + team);
		assertThat(types(fan)).isEmpty();

		// 개인 명의 서비스: 개인 팔로워에게만
		long personal = create(maker, "https://personal.example.test", "{\"type\":\"PERSONAL\"}");
		assertThat(types(fan)).containsExactly("FOLLOWED_MAKER_SERVICE");
		assertThat(types(other)).isEmpty();
		mvc.perform(get("/api/notifications").with(as(fan)))
			.andExpect(jsonPath("$.data.items[0].serviceId").value(String.valueOf(personal)))
			.andExpect(jsonPath("$.data.items[0].actor.username").value("fw_maker"));

		// 팀 명의 서비스: 그 팀의 팔로워에게만
		long teamService = create(maker, "https://team.example.test", "{\"type\":\"TEAM\",\"teamId\":" + team + "}");
		assertThat(types(other)).containsExactly("FOLLOWED_MAKER_SERVICE");
		assertThat(types(fan)).hasSize(1);
		mvc.perform(get("/api/notifications").with(as(other)))
			.andExpect(jsonPath("$.data.items[0].serviceId").value(String.valueOf(teamService)))
			.andExpect(jsonPath("$.data.items[0].team.id").value(String.valueOf(team)));

		// 수정·운영 상태 변경은 알림이 아니다
		mvc.perform(put("/api/services/" + personal + "/availability").with(as(maker)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"UNAVAILABLE\",\"reason\":\"점검\"}"))
			.andExpect(status().isOk());
		mvc.perform(put("/api/services/" + personal + "/availability").with(as(maker)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"AVAILABLE\"}")).andExpect(status().isOk());
		assertThat(types(fan)).hasSize(1);
		assertThat(old.getId()).isNotNull();
	}

	@Test
	void turningTheSettingOffBlocksNewNotificationsButKeepsOldOnesAndDoesNotBackfill() throws Exception {
		follow(fan, "/api/users/" + maker.getId());
		create(maker, "https://before.example.test", "{\"type\":\"PERSONAL\"}");
		assertThat(types(fan)).hasSize(1);

		mvc.perform(put("/api/notifications/settings/FOLLOWED_MAKER_SERVICE").with(as(fan)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isOk());
		create(maker, "https://while-off.example.test", "{\"type\":\"PERSONAL\"}");
		assertThat(types(fan)).hasSize(1);

		mvc.perform(put("/api/notifications/settings/FOLLOWED_MAKER_SERVICE").with(as(fan)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isOk());
		// 다시 켜도 꺼져 있던 동안의 알림은 소급되지 않는다
		assertThat(types(fan)).hasSize(1);
		create(maker, "https://after.example.test", "{\"type\":\"PERSONAL\"}");
		assertThat(types(fan)).hasSize(2);
	}

	private void follow(User user, String base) throws Exception {
		mvc.perform(post(base + "/follow").with(as(user)).with(csrf())).andExpect(status().isOk());
	}

	private long create(User user, String url, String ownership) throws Exception {
		String json = """
				{"name":"서비스","tagline":"한 줄","url":"%s","categories":["TOOLS"],"projectType":"SIDE","devices":["PC"],
				 "priceType":"FREE","ownership":%s,"tags":[],"languages":["KO"],"agreeRegistration":true}"""
			.formatted(url, ownership);
		String response = mvc.perform(post("/api/services").with(as(user)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isCreated()).andReturn()
			.getResponse().getContentAsString();
		return Long.parseLong(JsonPath.<String>read(response, "$.data.id"));
	}

	private List<String> types(User user) throws Exception {
		String body = mvc.perform(get("/api/notifications").param("limit", "100").with(as(user)))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.items[*].type");
	}

	static RequestPostProcessor as(User user) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList("ROLE_USER")));
	}

}
