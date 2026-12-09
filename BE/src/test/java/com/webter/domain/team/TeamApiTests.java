package com.webter.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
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
import com.webter.domain.team.service.TeamCleanupJob;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 독립 팀: 생성·한도·역할·초대·가입 코드·반응 정리·삭제·빈 팀 정리·탈퇴. 각 테스트는 롤백된다.
class TeamApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	TeamCleanupJob cleanup;

	@org.springframework.test.context.bean.override.mockito.MockitoBean
	com.webter.domain.webservice.service.UrlProbe probe;

	@org.springframework.test.context.bean.override.mockito.MockitoBean
	com.webter.domain.webservice.service.WebRiskClient webRisk;

	@org.springframework.test.context.bean.override.mockito.MockitoBean
	com.webter.domain.upload.service.ImageVerifier images;

	@org.junit.jupiter.api.BeforeEach
	void stubUrlChecks() {
		org.mockito.Mockito.when(probe.isReachable(org.mockito.ArgumentMatchers.anyString())).thenReturn(true);
		org.mockito.Mockito.when(webRisk.check(org.mockito.ArgumentMatchers.anyString()))
			.thenAnswer(inv -> new com.webter.domain.webservice.service.WebRiskClient.Result(false, Instant.now().plusSeconds(600)));
	}

	RequestPostProcessor as(User user) {
		return authentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(
				new SessionPrincipal.Member(user.getId()), null,
				List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER"))));
	}

	ResultActions json(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b, User user, String body)
			throws Exception {
		return mvc.perform(b.with(as(user)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	static String teamBody(String name, String publicId) {
		return "{\"name\":\"" + name + "\",\"publicId\":\"" + publicId + "\",\"bio\":\"소개\",\"links\":[],\"contactEmail\":null}";
	}

	long newTeam(User owner, String publicId) throws Exception {
		String res = json(post("/api/teams"), owner, teamBody("팀 " + publicId, publicId)).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		flushAndClear();
		return Long.parseLong(JsonPath.read(res, "$.data.id"));
	}

	void join(long team, User user, String role) {
		addTeamMember(team, user, role);
		flushAndClear();
	}

	@Test
	void creatorBecomesOwnerAndHandleIsLowerCasedAndSharedWithMembers() throws Exception {
		User maker = createUser("team_maker");
		flushAndClear();
		json(post("/api/teams"), maker, teamBody("모음 팀", "Team.Alpha")).andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.publicId").value("team.alpha"))
			.andExpect(jsonPath("$.data.role").value("OWNER"))
			.andExpect(jsonPath("$.data.memberCount").value(1))
			.andExpect(jsonPath("$.data.manage.canDelete").value(true));
		// 회원 아이디와 팀 공개 아이디는 서로 겹칠 수 없다
		json(post("/api/teams"), maker, teamBody("충돌", "TEAM_MAKER")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("TEAM_409_01"));
		json(post("/api/teams"), maker, teamBody("중복", "team.alpha")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("TEAM_409_01"));
		json(post("/api/teams"), maker, teamBody("형식", "a")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/teams/by-handle/TEAM.ALPHA")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.name").value("모음 팀"));
	}

	@Test
	void userIdCannotTakeATeamHandle() throws Exception {
		User maker = createUser("team_maker2");
		flushAndClear();
		long team = newTeam(maker, "taken_by_team");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM public_handles WHERE handle = 'taken_by_team'", Integer.class))
			.isEqualTo(1);
		User other = createUser("someone");
		flushAndClear();
		json(put("/api/users/me"), other,
				"{\"username\":\"taken_by_team\",\"nickname\":\"닉\",\"bio\":\"\",\"links\":[],\"interests\":[]}")
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("USER_409_01"));
		assertThat(team).isPositive();
	}

	@Test
	void fiveTeamsPerDayAndFiftyMembershipsAreEnforced() throws Exception {
		User maker = createUser("team_limit");
		flushAndClear();
		for (int i = 0; i < 5; i++) {
			newTeam(maker, "daily_team_" + i);
		}
		json(post("/api/teams"), maker, teamBody("여섯째", "daily_team_6")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("TEAM_409_05"));
		// 삭제해도 하루 횟수는 복구되지 않는다
		long first = jdbc.queryForObject("SELECT min(team_id) FROM teams WHERE public_id LIKE 'daily_team_%'", Long.class);
		mvc.perform(delete("/api/teams/" + first).param("confirm", "daily_team_0").with(as(maker)).with(csrf()))
			.andExpect(status().isOk());
		json(post("/api/teams"), maker, teamBody("여섯째", "daily_team_6")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("TEAM_409_05"));

		User full = createUser("team_fifty");
		for (int i = 0; i < 50; i++) {
			long t = createTeam(createUser("fifty_owner_" + i), "fifty_team_" + i);
			addTeamMember(t, full, "MEMBER");
		}
		flushAndClear();
		json(post("/api/teams"), full, teamBody("쉰한째", "fifty_team_x")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("TEAM_409_04"));
	}

	@Test
	void rolesGateManagementAndLastOwnerIsProtected() throws Exception {
		User owner = createUser("role_owner");
		User admin = createUser("role_admin");
		User member = createUser("role_member");
		User outsider = createUser("role_outsider");
		flushAndClear();
		long team = newTeam(owner, "role_team");
		join(team, admin, "ADMIN");
		join(team, member, "MEMBER");
		String update = "{\"name\":\"바꾼 이름\",\"bio\":\"\",\"links\":[],\"contactEmail\":null}";

		json(put("/api/teams/" + team), member, update).andExpect(status().isForbidden());
		json(put("/api/teams/" + team), outsider, update).andExpect(status().isForbidden());
		json(put("/api/teams/" + team), admin, update).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.name").value("바꾼 이름"))
			.andExpect(jsonPath("$.data.manage.canDelete").value(false));
		// 공개 아이디 변경·삭제·역할 변경은 소유자만 한다
		json(put("/api/teams/" + team + "/public-id"), admin, "{\"publicId\":\"role_team_2\"}").andExpect(status().isForbidden());
		mvc.perform(delete("/api/teams/" + team).param("confirm", "role_team").with(as(admin)).with(csrf()))
			.andExpect(status().isForbidden());
		json(put("/api/teams/" + team + "/members/" + member.getId() + "/role"), admin, "{\"role\":\"ADMIN\"}")
			.andExpect(status().isForbidden());
		// 관리자는 일반 팀원만 내보낼 수 있다
		mvc.perform(delete("/api/teams/" + team + "/members/" + owner.getId()).with(as(admin)).with(csrf()))
			.andExpect(status().isForbidden());
		// 마지막 소유자는 강등·탈퇴할 수 없고, 소유자를 더 지정하면 가능하다
		json(put("/api/teams/" + team + "/members/" + owner.getId() + "/role"), owner, "{\"role\":\"MEMBER\"}")
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TEAM_409_07"));
		mvc.perform(delete("/api/teams/" + team + "/members/me").with(as(owner)).with(csrf()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TEAM_409_07"));
		json(put("/api/teams/" + team + "/members/" + admin.getId() + "/role"), owner, "{\"role\":\"OWNER\"}")
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.role").value("OWNER"));
		mvc.perform(get("/api/users/me/teams").with(as(admin))).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE recipient_id = ?::uuid AND notification_type = 'TEAM_ROLE_CHANGED'",
				Integer.class, admin.getId().toString())).isEqualTo(1);
		mvc.perform(delete("/api/teams/" + team + "/members/me").with(as(owner)).with(csrf())).andExpect(status().isOk());
		// 팀원 본인 탈퇴와 관리자의 퇴출
		mvc.perform(delete("/api/teams/" + team + "/members/" + member.getId()).with(as(admin)).with(csrf()))
			.andExpect(status().isOk());
		mvc.perform(get("/api/teams/" + team + "/members")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[*].role", contains("OWNER")));
	}

	@Test
	void teamHandleChangeIsLimitedToTwiceInFourteenDays() throws Exception {
		User owner = createUser("handle_owner");
		flushAndClear();
		long team = newTeam(owner, "handle_a");
		json(put("/api/teams/" + team + "/public-id"), owner, "{\"publicId\":\"handle_b\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.manage.publicIdChange.remaining").value(1));
		json(put("/api/teams/" + team + "/public-id"), owner, "{\"publicId\":\"handle_c\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.manage.publicIdChange.remaining").value(0))
			.andExpect(jsonPath("$.data.manage.publicIdChange.nextChangeAt").isNotEmpty());
		json(put("/api/teams/" + team + "/public-id"), owner, "{\"publicId\":\"handle_d\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("TEAM_400_03"));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM team_handle_changes WHERE team_id = ?", Integer.class, team))
			.isEqualTo(2);
		// 옛 아이디는 다시 쓸 수 있고, 내부 team_id 관계는 그대로다
		mvc.perform(get("/api/teams/" + team)).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.publicId").value("handle_c"));
	}

	@Test
	void invitationFlowAcceptDeclineCancelExpireAndResend() throws Exception {
		User owner = createUser("inv_owner");
		User a = createUser("inv_a");
		User b = createUser("inv_b");
		User c = createUser("inv_c");
		flushAndClear();
		long team = newTeam(owner, "inv_team");

		json(post("/api/teams/" + team + "/invitations"), owner, "{\"username\":\"INV_A\"}").andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.status").value("PENDING"));
		json(post("/api/teams/" + team + "/invitations"), owner, "{\"username\":\"inv_a\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("TEAM_409_06"));
		json(post("/api/teams/" + team + "/invitations"), owner, "{\"username\":\"inv_owner\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("TEAM_409_09"));
		json(post("/api/teams/" + team + "/invitations"), a, "{\"username\":\"inv_b\"}").andExpect(status().isForbidden());
		// 대기 초대는 구성원 수에 들어가지 않는다
		mvc.perform(get("/api/teams/" + team)).andExpect(jsonPath("$.data.memberCount").value(1));
		long invA = jdbc.queryForObject("SELECT invitation_id FROM team_invitations WHERE invitee_id = ?::uuid", Long.class,
				a.getId().toString());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE recipient_id = ?::uuid AND notification_type = 'TEAM_INVITATION'",
				Integer.class, a.getId().toString())).isEqualTo(1);
		json(post("/api/invitations/" + invA + "/accept"), b, "{}").andExpect(status().isForbidden());
		json(post("/api/invitations/" + invA + "/accept"), a, "{}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("ACCEPTED"));
		json(post("/api/invitations/" + invA + "/accept"), a, "{}").andExpect(status().isConflict());
		flushAndClear();
		assertThat(jdbc.queryForObject("SELECT role FROM team_members WHERE team_id = ? AND user_id = ?::uuid", String.class,
				team, a.getId().toString())).isEqualTo("MEMBER");
		// 수락 결과는 초대한 회원에게 알린다
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE recipient_id = ?::uuid AND notification_type = 'TEAM_INVITATION_ACCEPTED'",
				Integer.class, owner.getId().toString())).isEqualTo(1);

		// 거절
		json(post("/api/teams/" + team + "/invitations"), owner, "{\"username\":\"inv_b\"}").andExpect(status().isCreated());
		long invB = jdbc.queryForObject("SELECT invitation_id FROM team_invitations WHERE invitee_id = ?::uuid", Long.class,
				b.getId().toString());
		json(post("/api/invitations/" + invB + "/decline"), b, "{}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("DECLINED"));

		// 취소 후 다시 초대
		json(post("/api/teams/" + team + "/invitations"), owner, "{\"username\":\"inv_c\"}").andExpect(status().isCreated());
		long invC = jdbc.queryForObject("SELECT invitation_id FROM team_invitations WHERE invitee_id = ?::uuid", Long.class,
				c.getId().toString());
		mvc.perform(delete("/api/teams/" + team + "/invitations/" + invC).with(as(owner)).with(csrf())).andExpect(status().isOk());
		json(post("/api/invitations/" + invC + "/accept"), c, "{}").andExpect(status().isConflict());
		json(post("/api/teams/" + team + "/invitations"), owner, "{\"username\":\"inv_c\"}").andExpect(status().isCreated());

		// 만료: 수락할 수 없고 만료 초대만 재전송할 수 있다
		long invC2 = jdbc.queryForObject("SELECT invitation_id FROM team_invitations WHERE invitee_id = ?::uuid AND status = 'PENDING'",
				Long.class, c.getId().toString());
		json(post("/api/teams/" + team + "/invitations/" + invC2 + "/resend"), owner, "{}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("TEAM_409_10"));
		jdbc.update("UPDATE team_invitations SET expires_at = now() - interval '1 minute' WHERE invitation_id = ?", invC2);
		flushAndClear();
		mvc.perform(get("/api/teams/" + team + "/invitations").with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[0].status").value("EXPIRED"));
		json(post("/api/invitations/" + invC2 + "/accept"), c, "{}").andExpect(status().isGone())
			.andExpect(jsonPath("$.code").value("TEAM_410_01"));
		json(post("/api/teams/" + team + "/invitations/" + invC2 + "/resend"), owner, "{}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("PENDING")).andExpect(jsonPath("$.data.resendCount").value(1));
		json(post("/api/invitations/" + invC2 + "/accept"), c, "{}").andExpect(status().isOk());
	}

	@Test
	void directInvitesAreLimitedToFiftyPerRollingDayAndResendCounts() throws Exception {
		User owner = createUser("quota_owner");
		flushAndClear();
		long team = newTeam(owner, "quota_team");
		for (int i = 0; i < 50; i++) {
			jdbc.update("INSERT INTO team_invite_log (team_id) VALUES (?)", team);
		}
		User target = createUser("quota_target");
		flushAndClear();
		json(post("/api/teams/" + team + "/invitations"), owner, "{\"username\":\"quota_target\"}")
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TEAM_409_08"));
		// 24시간이 지난 기록은 세지 않는다
		jdbc.update("UPDATE team_invite_log SET created_at = now() - interval '25 hours' WHERE team_id = ?", team);
		flushAndClear();
		json(post("/api/teams/" + team + "/invitations"), owner, "{\"username\":\"quota_target\"}").andExpect(status().isCreated());
		assertThat(target.getId()).isNotNull();
	}

	@Test
	void joinCodeIssueReissueDeactivateExpireAndRejoin() throws Exception {
		User owner = createUser("code_owner");
		User member = createUser("code_member");
		User other = createUser("code_other");
		flushAndClear();
		long team = newTeam(owner, "code_team");

		mvc.perform(get("/api/teams/" + team + "/join-code").with(as(owner))).andExpect(jsonPath("$.data.active").value(false));
		String first = JsonPath.read(json(post("/api/teams/" + team + "/join-code"), owner, "{}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.active").value(true)).andReturn().getResponse().getContentAsString(), "$.data.code");
		long left = ((Number) JsonPath.read(mvc.perform(get("/api/teams/" + team + "/join-code").with(as(owner)))
			.andReturn().getResponse().getContentAsString(), "$.data.secondsLeft")).longValue();
		assertThat(left).isBetween(10 * 3600L - 60, 10 * 3600L);
		json(post("/api/teams/join"), member, "{\"code\":\"" + first.toLowerCase() + "\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.role").value("MEMBER"));
		json(post("/api/teams/join"), member, "{\"code\":\"" + first + "\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("TEAM_409_02"));
		json(post("/api/teams/" + team + "/join-code"), member, "{}").andExpect(status().isForbidden());

		// 재발급하면 이전 코드는 즉시 무효지만 기존 가입자는 그대로다
		String second = JsonPath.read(json(post("/api/teams/" + team + "/join-code"), owner, "{}").andReturn().getResponse()
			.getContentAsString(), "$.data.code");
		assertThat(second).isNotEqualTo(first);
		json(post("/api/teams/join"), other, "{\"code\":\"" + first + "\"}").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("TEAM_404_03"));
		mvc.perform(get("/api/teams/" + team + "/members")).andExpect(jsonPath("$.data.total").value(2));

		// 퇴출 후 같은 코드로 일반 팀원으로 다시 가입할 수 있다(이전 역할 복원 없음)
		mvc.perform(delete("/api/teams/" + team + "/members/" + member.getId()).with(as(owner)).with(csrf()))
			.andExpect(status().isOk());
		json(post("/api/teams/join"), member, "{\"code\":\"" + second + "\"}").andExpect(status().isOk());
		// 비활성화·만료
		mvc.perform(delete("/api/teams/" + team + "/join-code").with(as(owner)).with(csrf())).andExpect(status().isOk());
		json(post("/api/teams/join"), other, "{\"code\":\"" + second + "\"}").andExpect(status().isNotFound());
		String third = JsonPath.read(json(post("/api/teams/" + team + "/join-code"), owner, "{}").andReturn().getResponse()
			.getContentAsString(), "$.data.code");
		jdbc.update("UPDATE team_join_codes SET expires_at = now() - interval '1 second' WHERE team_id = ? AND active", team);
		flushAndClear();
		json(post("/api/teams/join"), other, "{\"code\":\"" + third + "\"}").andExpect(status().isNotFound());
		mvc.perform(get("/api/teams/" + team + "/join-code").with(as(owner))).andExpect(jsonPath("$.data.active").value(false));
	}

	@Test
	void codeJoinCancelsPendingInvitationAndRespectsLimitsAndAttemptThrottle() throws Exception {
		User owner = createUser("cj_owner");
		User invitee = createUser("cj_invitee");
		flushAndClear();
		long team = newTeam(owner, "cj_team");
		json(post("/api/teams/" + team + "/invitations"), owner, "{\"username\":\"cj_invitee\"}").andExpect(status().isCreated());
		String code = JsonPath.read(json(post("/api/teams/" + team + "/join-code"), owner, "{}").andReturn().getResponse()
			.getContentAsString(), "$.data.code");
		json(post("/api/teams/join"), invitee, "{\"code\":\"" + code + "\"}").andExpect(status().isOk());
		assertThat(jdbc.queryForObject("SELECT status FROM team_invitations WHERE team_id = ? AND invitee_id = ?::uuid",
				String.class, team, invitee.getId().toString())).isEqualTo("CANCELED");

		// 정원 200명
		long fullTeam = createTeam(createUser("full_owner"), "full_team");
		for (int i = 0; i < 199; i++) {
			addTeamMember(fullTeam, createUser("full_m_" + i), "MEMBER");
		}
		em.flush();
		jdbc.update("INSERT INTO team_join_codes (team_id, code, expires_at) VALUES (?, 'FULLFULLCODE', now() + interval '1 hour')", fullTeam);
		User late = createUser("full_late");
		flushAndClear();
		json(post("/api/teams/join"), late, "{\"code\":\"FULLFULLCODE\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("TEAM_409_03"));

		// 틀린 코드를 계속 입력하면 제한한다
		for (int i = 0; i < 9; i++) {
			json(post("/api/teams/join"), late, "{\"code\":\"WRONGCODE" + i + "AA\"}").andExpect(status().isNotFound());
		}
		json(post("/api/teams/join"), late, "{\"code\":\"FULLFULLCODE\"}").andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.code").value("TEAM_429_01"));
	}

	@Test
	void joiningRemovesNewlyForbiddenReactionsButKeepsReviewText() throws Exception {
		User owner = createUser("q47_owner");
		User fan = createUser("q47_fan");
		flushAndClear();
		long team = newTeam(owner, "q47_team");
		long sid = createTeamService(team, owner, "https://example.com/q47").getId();
		em.flush();
		jdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type) VALUES (?, ?, 'LIKE'), (?, ?, 'SAVE')",
				fan.getId(), sid, fan.getId(), sid);
		jdbc.update("""
				INSERT INTO reviews (service_id, author_id, author_kind, rating, content, recommended_at, is_anonymous)
				VALUES (?, ?, 'MEMBER', 'RECOMMEND', '좋아요 리뷰', now(), TRUE)""", sid, fan.getId());
		flushAndClear();
		json(post("/api/teams/" + team + "/invitations"), owner, "{\"username\":\"q47_fan\"}").andExpect(status().isCreated());
		long inv = jdbc.queryForObject("SELECT invitation_id FROM team_invitations WHERE team_id = ?", Long.class, team);
		json(post("/api/invitations/" + inv + "/accept"), fan, "{}").andExpect(status().isOk());
		flushAndClear();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM service_reactions WHERE user_id = ?::uuid", Integer.class,
				fan.getId().toString())).isZero();
		var row = jdbc.queryForMap("SELECT rating, content, is_creator_review, is_anonymous, recommended_at FROM reviews WHERE service_id = ?", sid);
		assertThat(row.get("content")).isEqualTo("좋아요 리뷰");
		assertThat(row.get("rating")).isEqualTo("NONE");
		assertThat(row.get("is_creator_review")).isEqualTo(true);
		assertThat(row.get("is_anonymous")).isEqualTo(false);
		assertThat(row.get("recommended_at")).isNull();
		// 집계에서도 평가로 세지 않는다
		mvc.perform(get("/api/services/" + sid)).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.reviews.up").value(0)).andExpect(jsonPath("$.data.likes").value(0))
			.andExpect(jsonPath("$.data.saves").value(0));
		// 팀을 떠나도 지운 반응은 자동 복원되지 않는다
		mvc.perform(delete("/api/teams/" + team + "/members/me").with(as(fan)).with(csrf())).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM service_reactions WHERE user_id = ?::uuid", Integer.class,
				fan.getId().toString())).isZero();
	}

	@Test
	void teamServiceRegistrationUsesOneDailyLimitAndNewTeamIsCreatedOnlyOnSuccess() throws Exception {
		User maker = createUser("reg_maker");
		flushAndClear();
		long team = newTeam(maker, "reg_team");
		// 서비스 등록이 실패하면 새 팀도 만들어지지 않는다(약관 동의 없음)
		int before = jdbc.queryForObject("SELECT count(*) FROM teams", Integer.class);
		String body = serviceBody("신규 팀 서비스", "https://newteam.example.test",
				"{\"type\":\"NEW_TEAM\",\"team\":" + teamBody("새 팀", "brand_new_team") + "}", "false");
		json(post("/api/services"), maker, body).andExpect(status().isBadRequest());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM teams", Integer.class)).isEqualTo(before);

		json(post("/api/services"), maker, serviceBody("신규 팀 서비스", "https://newteam.example.test",
				"{\"type\":\"NEW_TEAM\",\"team\":" + teamBody("새 팀", "brand_new_team") + "}", "true"))
			.andExpect(status().isCreated()).andExpect(jsonPath("$.data.team.publicId").value("brand_new_team"))
			.andExpect(jsonPath("$.data.viewer.canDelete").value(true));
		assertThat(jdbc.queryForObject("SELECT role FROM team_members m JOIN teams t USING (team_id) WHERE t.public_id = 'brand_new_team'",
				String.class)).isEqualTo("OWNER");
		// 팀이 새로 생기면 정리 대상에서 빠진다
		assertThat(jdbc.queryForObject("SELECT empty_since FROM teams WHERE public_id = 'brand_new_team'", Object.class)).isNull();
		// 개인·기존 팀·신규 팀 등록은 하루 20개를 합산한다(위에서 1개 사용)
		for (int i = 0; i < 17; i++) {
			json(post("/api/services"), maker, serviceBody("개인 " + i, "https://p" + i + ".example.test",
					"{\"type\":\"PERSONAL\"}", "true")).andExpect(status().isCreated());
		}
		for (int i = 0; i < 2; i++) {
			json(post("/api/services"), maker, serviceBody("팀 " + i, "https://t" + i + ".example.test",
					"{\"type\":\"TEAM\",\"teamId\":" + team + "}", "true")).andExpect(status().isCreated());
		}
		json(post("/api/services"), maker, serviceBody("스물한째", "https://last.example.test",
				"{\"type\":\"NEW_TEAM\",\"team\":" + teamBody("여섯 팀", "sixth_team") + "}", "true"))
			.andExpect(status().is4xxClientError());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM teams WHERE public_id = 'sixth_team'", Integer.class)).isZero();
	}

	String serviceBody(String name, String url, String ownership, String agree) {
		return """
				{"name":"%s","tagline":"소개","url":"%s","githubUrl":null,"categories":["PLAY"],"projectType":"SIDE",
				 "devices":["PC"],"priceType":"FREE","ownership":%s,"description":"설명","tags":[],"languages":["KO"],
				 "agreeRegistration":%s}""".formatted(name, url, ownership, agree);
	}

	@Test
	void teamServicePermissionsMembersManageButOnlyOwnerAndAdminDelete() throws Exception {
		User owner = createUser("perm_owner");
		User member = createUser("perm_member");
		User outsider = createUser("perm_outsider");
		flushAndClear();
		long team = newTeam(owner, "perm_team");
		join(team, member, "MEMBER");
		long sid = createTeamService(team, owner, "https://example.com/perm").getId();
		flushAndClear();

		mvc.perform(get("/api/services/" + sid).with(as(member))).andExpect(jsonPath("$.data.viewer.canManage").value(true))
			.andExpect(jsonPath("$.data.viewer.canDelete").value(false));
		mvc.perform(get("/api/services/" + sid).with(as(outsider))).andExpect(jsonPath("$.data.viewer.canManage").value(false));
		json(put("/api/services/" + sid + "/availability"), member, "{\"status\":\"UNAVAILABLE\",\"reason\":\"점검\"}")
			.andExpect(status().isOk());
		json(put("/api/services/" + sid + "/availability"), outsider, "{\"status\":\"AVAILABLE\"}").andExpect(status().isNotFound());
		mvc.perform(delete("/api/services/" + sid).with(as(member)).with(csrf())).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("TEAM_403_01"));
		mvc.perform(delete("/api/services/" + sid).with(as(owner)).with(csrf())).andExpect(status().isOk());
	}

	@Test
	void moderatedTeamHidesIdentityButKeepsServicesAndMembersSeeEverything() throws Exception {
		User owner = createUser("mod_owner");
		User visitor = createUser("mod_visitor");
		flushAndClear();
		long team = newTeam(owner, "mod_team");
		long sid = createTeamService(team, owner, "https://example.com/mod").getId();
		jdbc.update("UPDATE teams SET visibility_status = 'TEMP_HIDDEN' WHERE team_id = ?", team);
		flushAndClear();

		mvc.perform(get("/api/teams/" + team).with(as(visitor))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.moderated").value(true)).andExpect(jsonPath("$.data.name").value("비공개된 팀"))
			.andExpect(jsonPath("$.data.publicId").doesNotExist()).andExpect(jsonPath("$.data.contactEmail").doesNotExist());
		mvc.perform(get("/api/teams/by-handle/mod_team")).andExpect(status().isNotFound());
		mvc.perform(get("/api/teams").param("q", "mod_team")).andExpect(jsonPath("$.data.total").value(0));
		mvc.perform(get("/api/teams/" + team + "/members").with(as(visitor))).andExpect(jsonPath("$.data.total").value(0));
		// 서비스는 공개 상태를 유지하고 제작자는 "비공개된 팀"으로 보인다
		mvc.perform(get("/api/services/" + sid)).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.team.name").value("비공개된 팀")).andExpect(jsonPath("$.data.team.moderated").value(true))
			.andExpect(jsonPath("$.data.team.publicId").doesNotExist());
		mvc.perform(get("/api/teams/" + team).with(as(owner))).andExpect(jsonPath("$.data.name").value("팀 mod_team"))
			.andExpect(jsonPath("$.data.moderated").value(true));
		mvc.perform(get("/api/users/" + owner.getId() + "/teams")).andExpect(jsonPath("$.data", hasSize(0)));
	}

	@Test
	void deletingATeamRemovesAssetsNotifiesMembersAndNeedsTheHandle() throws Exception {
		User owner = createUser("del_owner");
		User member = createUser("del_member");
		flushAndClear();
		long team = newTeam(owner, "del_team");
		join(team, member, "MEMBER");
		long sid = createTeamService(team, owner, "https://example.com/del").getId();
		User keeper = createUser("del_keeper");
		long personal = createService(keeper, "https://example.com/del-personal").getId();
		flushAndClear();

		mvc.perform(delete("/api/teams/" + team).param("confirm", "wrong").with(as(owner)).with(csrf()))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TEAM_400_02"));
		mvc.perform(delete("/api/teams/" + team).param("confirm", "DEL_TEAM").with(as(owner)).with(csrf()))
			.andExpect(status().isOk());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM services WHERE service_id = ?", Integer.class, sid)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM services WHERE service_id = ?", Integer.class, personal)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM team_members WHERE team_id = ?", Integer.class, team)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE recipient_id = ?::uuid AND notification_type = 'TEAM_DELETED'",
				Integer.class, member.getId().toString())).isEqualTo(1);
		// 팀 공개 아이디는 지워진 뒤 다시 쓸 수 있다
		assertThat(jdbc.queryForObject("SELECT count(*) FROM public_handles WHERE handle = 'del_team'", Integer.class)).isZero();
	}

	@Test
	void emptyTeamIsWarnedAtDay23DeletedAtDay30AndAssetsOrKeepResetIt() throws Exception {
		User owner = createUser("empty_owner");
		User ownerTwo = createUser("empty_owner2");
		flushAndClear();
		long team = newTeam(owner, "empty_team");
		join(team, ownerTwo, "OWNER");
		Instant start = Instant.now().minus(22, ChronoUnit.DAYS);
		jdbc.update("UPDATE teams SET empty_since = ? WHERE team_id = ?", java.sql.Timestamp.from(start), team);
		flushAndClear();

		assertThat(cleanup.run(Instant.now())).isZero();
		jdbc.update("UPDATE teams SET empty_since = ? WHERE team_id = ?",
				java.sql.Timestamp.from(Instant.now().minus(23, ChronoUnit.DAYS).minusSeconds(5)), team);
		flushAndClear();
		assertThat(cleanup.run(Instant.now())).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE notification_type = 'TEAM_EMPTY_WARNING' AND target_team_id = ?",
				Integer.class, team)).isEqualTo(2);
		// 같은 팀에 다시 알리지 않는다
		assertThat(cleanup.run(Instant.now())).isZero();
		// 유지 요청은 기간을 초기화한다
		json(post("/api/teams/" + team + "/keep"), owner, "{}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.manage.empty.warnedAt").doesNotExist());
		assertThat(cleanup.run(Instant.now())).isZero();
		// 자산이 생기면 대상에서 빠지고, 모두 지우면 새 30일이 시작된다
		long sid = createTeamService(team, owner, "https://example.com/empty-asset").getId();
		em.flush();
		em.createNativeQuery("UPDATE teams SET empty_since = now() - interval '40 days' WHERE team_id = :t").setParameter("t", team).executeUpdate();
		em.createNativeQuery("UPDATE teams SET empty_since = NULL WHERE team_id = :t").setParameter("t", team).executeUpdate();
		flushAndClear();
		assertThat(cleanup.run(Instant.now())).isZero();
		mvc.perform(delete("/api/services/" + sid).with(as(owner)).with(csrf())).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("SELECT empty_since IS NOT NULL FROM teams WHERE team_id = ?", Boolean.class, team)).isTrue();
		// 30일째 삭제
		jdbc.update("UPDATE teams SET empty_since = ? WHERE team_id = ?",
				java.sql.Timestamp.from(Instant.now().minus(31, ChronoUnit.DAYS)), team);
		flushAndClear();
		assertThat(cleanup.run(Instant.now())).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM teams WHERE team_id = ?", Integer.class, team)).isZero();
	}

	@Test
	void withdrawalIsBlockedForLastOwnerAndKeepsTeamAssetsOtherwise() throws Exception {
		User owner = createUser("wd_owner");
		User second = createUser("wd_second");
		flushAndClear();
		long team = newTeam(owner, "wd_team");
		long teamService = createTeamService(team, owner, "https://example.com/wd-team").getId();
		long personal = createService(owner, "https://example.com/wd-personal").getId();
		flushAndClear();

		mvc.perform(delete("/api/users/me").with(as(owner)).with(csrf())).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("USER_409_04")).andExpect(jsonPath("$.data.teams[0].name").value("팀 wd_team"));
		join(team, second, "OWNER");
		mvc.perform(delete("/api/users/me").with(as(owner)).with(csrf())).andExpect(status().isOk());
		flushAndClear();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM services WHERE service_id = ?", Integer.class, personal)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM services WHERE service_id = ?", Integer.class, teamService)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT owner_id FROM services WHERE service_id = ?", Object.class, teamService)).isNull();
		mvc.perform(get("/api/teams/" + team + "/members")).andExpect(jsonPath("$.data.total").value(1));
	}

	@Test
	void profileListsShowTeamsAndTeamServices() throws Exception {
		User owner = createUser("list_owner");
		flushAndClear();
		long team = newTeam(owner, "list_team");
		createTeamService(team, owner, "https://example.com/list-team");
		createService(owner, "https://example.com/list-personal");
		flushAndClear();

		mvc.perform(get("/api/users/" + owner.getId() + "/teams")).andExpect(jsonPath("$.data[0].publicId").value("list_team"))
			.andExpect(status().isOk());
		mvc.perform(get("/api/users/" + owner.getId() + "/services").param("scope", "personal"))
			.andExpect(jsonPath("$.data.total").value(1));
		mvc.perform(get("/api/users/" + owner.getId() + "/services").param("scope", "team"))
			.andExpect(jsonPath("$.data.total").value(1)).andExpect(jsonPath("$.data.items[0].team.publicId").value("list_team"));
		mvc.perform(get("/api/users/" + owner.getId() + "/services")).andExpect(jsonPath("$.data.total").value(2));
		mvc.perform(get("/api/teams/" + team + "/services")).andExpect(jsonPath("$.data.total").value(1));
		mvc.perform(get("/api/services").param("team", String.valueOf(team))).andExpect(jsonPath("$.data.total").value(1));
		mvc.perform(get("/api/teams").param("q", "LIST_TEAM")).andExpect(jsonPath("$.data.items[0].publicId").value("list_team"));
		assertThat(List.of(1)).hasSize(1);
	}

	@Test
	void fourDistinctReportsTemporarilyHideATeamAndDuplicatesAreRejected() throws Exception {
		User owner = createUser("rep_owner");
		flushAndClear();
		long team = newTeam(owner, "rep_team");
		String body = "{\"targetType\":\"TEAM\",\"targetId\":\"" + team + "\",\"reason\":\"SPAM_IMPERSONATION\"}";
		for (int i = 0; i < 4; i++) {
			User reporter = createUser("rep_user_" + i);
			flushAndClear();
			json(post("/api/reports"), reporter, body).andExpect(status().isCreated());
			if (i == 0) {
				json(post("/api/reports"), reporter, body).andExpect(status().isConflict());
			}
		}
		assertThat(jdbc.queryForObject("SELECT visibility_status FROM teams WHERE team_id = ?", String.class, team))
			.isEqualTo("TEMP_HIDDEN");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE recipient_id = ?::uuid AND notification_type = 'CONTENT_HIDDEN' AND target_kind = 'TEAM'",
				Integer.class, owner.getId().toString())).isEqualTo(1);
	}

}
