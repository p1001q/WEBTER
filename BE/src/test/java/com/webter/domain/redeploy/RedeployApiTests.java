package com.webter.domain.redeploy;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 재배포 요청: 대상·권한·주기별 1개·취소·인원만 공개·제작자 알림 1회·재개 완료 알림·새 주기를 확인한다. 각 테스트는 롤백된다.
class RedeployApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	User maker;

	User a;

	User b;

	long sid;

	@BeforeEach
	void setUp() {
		maker = createUser("rd_maker");
		a = createUser("rd_a");
		b = createUser("rd_b");
		sid = createService(maker, "https://rd.example.test").getId();
		em.flush();
		em.clear();
	}

	@Test
	void onlyStoppedPublicServicesAcceptRequestsFromOutsiders() throws Exception {
		// 운영 중인 서비스, 제작자 본인은 요청할 수 없다
		mvc.perform(post(url()).with(as(a)).with(csrf())).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("REDEPLOY_409_01"));
		stop();
		mvc.perform(post(url()).with(as(maker)).with(csrf())).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("REDEPLOY_403_01"));
		mvc.perform(post(url()).with(csrf())).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/services/999999/redeploy-requests").with(as(a)).with(csrf())).andExpect(status().isNotFound());
		// 비공개 서비스는 없는 것처럼 다룬다
		jdbc.update("update services set visibility_status = 'TEMP_HIDDEN' where service_id = ?", sid);
		mvc.perform(post(url()).with(as(a)).with(csrf())).andExpect(status().isNotFound());
		mvc.perform(get(url())).andExpect(status().isNotFound());
	}

	@Test
	void requestsAreOnePerMemberCancelableAndOnlyTheCountIsExposed() throws Exception {
		stop();
		mvc.perform(post(url()).with(as(a)).with(csrf())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.stopped").value(true)).andExpect(jsonPath("$.data.requestCount").value(1))
			.andExpect(jsonPath("$.data.viewerRequested").value(true));
		// 같은 회원의 반복 요청은 1개로 유지된다
		mvc.perform(post(url()).with(as(a)).with(csrf())).andExpect(jsonPath("$.data.requestCount").value(1));
		String body = mvc.perform(post(url()).with(as(b)).with(csrf())).andExpect(jsonPath("$.data.requestCount").value(2))
			.andReturn().getResponse().getContentAsString();
		// 응답 어디에도 요청자 정보가 없다
		assertThat(body).doesNotContain("rd_a").doesNotContain("rd_b").doesNotContain(a.getId().toString());
		// 로그인 없이도 인원은 볼 수 있고 내 요청 여부는 false다
		mvc.perform(get(url())).andExpect(status().isOk()).andExpect(jsonPath("$.data.requestCount").value(2))
			.andExpect(jsonPath("$.data.viewerRequested").value(false));

		// 제작자에게는 최초 요청 때 알림 1회뿐이다(후속 요청은 인원만 갱신)
		assertThat(types(maker)).containsExactly("REDEPLOY_REQUESTED");

		mvc.perform(delete(url()).with(as(a)).with(csrf())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.requestCount").value(1)).andExpect(jsonPath("$.data.viewerRequested").value(false));
		// 취소를 다시 해도 오류가 없고, 같은 주기에서 다시 요청하면 인원이 돌아오지만 제작자 알림은 늘지 않는다
		mvc.perform(delete(url()).with(as(a)).with(csrf())).andExpect(status().isOk());
		mvc.perform(post(url()).with(as(a)).with(csrf())).andExpect(jsonPath("$.data.requestCount").value(2));
		assertThat(types(maker)).hasSize(1);
		assertThat(jdbc.queryForObject("select count(*) from redeploy_requests where service_id = ?", Long.class, sid))
			.isEqualTo(2);
	}

	@Test
	void resumingCompletesActiveRequestsNotifiesOnlyRequestersAndANewStopStartsAFreshCycle() throws Exception {
		stop();
		mvc.perform(post(url()).with(as(a)).with(csrf())).andExpect(status().isOk());
		mvc.perform(post(url()).with(as(b)).with(csrf())).andExpect(status().isOk());
		mvc.perform(delete(url()).with(as(b)).with(csrf())).andExpect(status().isOk());

		resume();
		// 유효한 요청을 유지한 a에게만 완료 알림, 취소한 b와 제작자에게는 완료 알림이 없다
		assertThat(types(a)).containsExactly("REDEPLOY_COMPLETED");
		assertThat(types(b)).isEmpty();
		assertThat(types(maker)).containsExactly("REDEPLOY_REQUESTED");
		mvc.perform(get(url())).andExpect(jsonPath("$.data.stopped").value(false)).andExpect(jsonPath("$.data.requestCount").value(0));
		assertThat(jdbc.queryForObject("select status from redeploy_requests where user_id = ?", String.class, a.getId()))
			.isEqualTo("COMPLETED");

		// 다시 중지하면 새 주기: 이전 요청은 복원되지 않고 새 요청에 제작자 알림이 다시 간다
		stop();
		mvc.perform(get(url())).andExpect(jsonPath("$.data.stopped").value(true)).andExpect(jsonPath("$.data.requestCount").value(0))
			.andExpect(jsonPath("$.data.viewerRequested").value(false));
		mvc.perform(post(url()).with(as(b)).with(csrf())).andExpect(jsonPath("$.data.requestCount").value(1));
		assertThat(types(maker)).containsExactly("REDEPLOY_REQUESTED", "REDEPLOY_REQUESTED");
		// 운영 중지를 사유만 바꿔 다시 저장해도 주기는 그대로다
		stop();
		mvc.perform(get(url())).andExpect(jsonPath("$.data.requestCount").value(1));
		resume();
		assertThat(types(b)).containsExactly("REDEPLOY_COMPLETED");
		assertThat(types(a)).hasSize(1);
	}

	@Test
	void hiddenServicesCompleteRequestsWithoutSendingAnAccessibleLink() throws Exception {
		stop();
		mvc.perform(post(url()).with(as(a)).with(csrf())).andExpect(status().isOk());
		jdbc.update("update services set visibility_status = 'TEMP_HIDDEN' where service_id = ?", sid);
		em.clear();
		resume();
		assertThat(types(a)).isEmpty();
		assertThat(jdbc.queryForObject("select status from redeploy_requests where user_id = ?", String.class, a.getId()))
			.isEqualTo("COMPLETED");
	}

	@Test
	void teamServicesNotifyOwnersAndAdminsAndExcludeAllTeamMembers() throws Exception {
		User owner = createUser("rd_owner");
		User admin = createUser("rd_admin");
		User member = createUser("rd_member");
		long team = createTeam(owner, "rd-team");
		addTeamMember(team, admin, "ADMIN");
		addTeamMember(team, member, "MEMBER");
		long teamService = createTeamService(team, owner, "https://rd-team.example.test").getId();
		jdbc.update("update services set availability_status = 'UNAVAILABLE', unavailable_reason = '점검', stop_cycle = 1 "
				+ "where service_id = ?", teamService);
		em.clear();
		String path = "/api/services/" + teamService + "/redeploy-requests";

		mvc.perform(post(path).with(as(member)).with(csrf())).andExpect(status().isForbidden());
		mvc.perform(post(path).with(as(a)).with(csrf())).andExpect(status().isOk());
		assertThat(types(owner)).containsExactly("REDEPLOY_REQUESTED");
		assertThat(types(admin)).containsExactly("REDEPLOY_REQUESTED");
		assertThat(types(member)).isEmpty();

		// 알림을 누를 때의 접근도 현재 소속 기준이다: 일반 팀원은 열 수 있고 외부인은 열 수 없다
		String ownerNote = JsonPath.read(mvc.perform(get("/api/notifications").with(as(owner))).andReturn().getResponse()
			.getContentAsString(), "$.data.items[0].id");
		mvc.perform(get("/api/notifications/" + ownerNote + "/access").with(as(owner)))
			.andExpect(jsonPath("$.data.accessible").value(true));
		jdbc.update("delete from team_members where team_id = ? and user_id = ?", team, admin.getId());
		String adminNote = JsonPath.read(mvc.perform(get("/api/notifications").with(as(admin))).andReturn().getResponse()
			.getContentAsString(), "$.data.items[0].id");
		mvc.perform(get("/api/notifications/" + adminNote + "/access").with(as(admin)))
			.andExpect(jsonPath("$.data.accessible").value(false));
	}

	@Test
	void requestersWhoJoinTheTeamLoseTheirRequest() throws Exception {
		User owner = createUser("rd_owner2");
		long team = createTeam(owner, "rd-join");
		long teamService = createTeamService(team, owner, "https://rd-join.example.test").getId();
		jdbc.update("update services set availability_status = 'UNAVAILABLE', unavailable_reason = '점검', stop_cycle = 1 "
				+ "where service_id = ?", teamService);
		em.clear();
		String path = "/api/services/" + teamService + "/redeploy-requests";
		mvc.perform(post(path).with(as(a)).with(csrf())).andExpect(status().isOk());
		String code = JsonPath.read(mvc.perform(post("/api/teams/" + team + "/join-code").with(as(owner)).with(csrf()))
			.andReturn().getResponse().getContentAsString(), "$.data.code");
		mvc.perform(post("/api/teams/join").with(as(a)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"" + code + "\"}")).andExpect(status().isOk());
		mvc.perform(get(path)).andExpect(jsonPath("$.data.requestCount").value(0));
	}

	private String url() {
		return "/api/services/" + sid + "/redeploy-requests";
	}

	private void stop() throws Exception {
		mvc.perform(put("/api/services/" + sid + "/availability").with(as(maker)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"UNAVAILABLE\",\"reason\":\"점검\"}"))
			.andExpect(status().isOk());
	}

	private void resume() throws Exception {
		mvc.perform(put("/api/services/" + sid + "/availability").with(as(maker)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"AVAILABLE\"}")).andExpect(status().isOk());
	}

	private List<String> types(User user) throws Exception {
		String body = mvc.perform(get("/api/notifications").param("limit", "100").with(as(user)))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<String> newestFirst = JsonPath.read(body, "$.data.items[*].type");
		return newestFirst.reversed();
	}

	static RequestPostProcessor as(User user) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList("ROLE_USER")));
	}

}
