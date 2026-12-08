package com.webter.domain.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 운영진 한도 변경: 권한, 검증, 즉시 반영, 변경 이력(AdminAudit). 각 테스트는 롤백된다.
class AiAdminApiTests extends DomainFixtureTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;

	User admin;
	User member;

	@BeforeEach
	void setUp() {
		admin = createUser("ai_admin");
		member = createUser("ai_member");
		em.flush();
		jdbc.update("update users set role = 'ADMIN' where user_id = ?", admin.getId());
		jdbc.update("update ai_settings set autofill_daily_limit = 5, launch_check_daily_limit = 5, nubi_daily_limit = 20");
		em.clear();
	}

	static RequestPostProcessor as(User user, String role) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList(role)));
	}

	static final String BODY = "{\"autofill\":%d,\"launchCheck\":%d,\"nubi\":%d}";

	@Test
	void defaultsAreFiveFiveTwentyAndOnlyAdminsCanReadOrChange() throws Exception {
		mvc.perform(get("/api/admin/ai/settings")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/admin/ai/settings").with(as(member, "ROLE_USER"))).andExpect(status().isForbidden());
		mvc.perform(put("/api/admin/ai/settings").with(as(member, "ROLE_USER")).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content(BODY.formatted(1, 1, 1))).andExpect(status().isForbidden());
		mvc.perform(get("/api/admin/ai/settings").with(as(admin, "ROLE_ADMIN")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.limits.autofill").value(5))
			.andExpect(jsonPath("$.data.limits.launchCheck").value(5))
			.andExpect(jsonPath("$.data.limits.nubi").value(20))
			.andExpect(jsonPath("$.data.budget.budgetKrw").value(20000));
	}

	@Test
	void adminChangeIsValidatedAppliedAndAudited() throws Exception {
		for (String bad : new String[] { BODY.formatted(-1, 5, 20), BODY.formatted(101, 5, 20), BODY.formatted(5, 5, 201),
				"{\"autofill\":5}" }) {
			mvc.perform(put("/api/admin/ai/settings").with(as(admin, "ROLE_ADMIN")).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content(bad)).andExpect(status().isBadRequest());
		}
		mvc.perform(put("/api/admin/ai/settings").with(as(admin, "ROLE_ADMIN")).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content(BODY.formatted(3, 0, 30)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.limits.autofill").value(3))
			.andExpect(jsonPath("$.data.limits.launchCheck").value(0));
		assertThat(jdbc.queryForObject("select autofill_daily_limit || '/' || launch_check_daily_limit || '/' || nubi_daily_limit from ai_settings", String.class))
			.isEqualTo("3/0/30");
		var audit = jdbc.queryForMap("select action_type, actor_id, before_state::text b, after_state::text a from moderation_actions where target_type = 'AI_SETTINGS'");
		assertThat(audit.get("action_type")).isEqualTo("UPDATE_LIMITS");
		assertThat(audit.get("actor_id")).isEqualTo(admin.getId());
		assertThat(audit.get("b").toString()).contains("\"autofill\":5");
		assertThat(audit.get("a").toString()).contains("\"autofill\":3").contains("\"nubi\":30");
	}

	@Test
	void aiIsOffByDefaultAndAccessSettingsAndAllowListAreAdminOnlyAndAudited() throws Exception {
		jdbc.update("update ai_settings set ai_enabled = false, allowlist_only = true");
		mvc.perform(get("/api/admin/ai/settings").with(as(admin, "ROLE_ADMIN")))
			.andExpect(jsonPath("$.data.access.enabled").value(false))
			.andExpect(jsonPath("$.data.access.allowlistOnly").value(true));
		String body = "{\"enabled\":true,\"allowlistOnly\":true}";
		mvc.perform(put("/api/admin/ai/access").with(as(member, "ROLE_USER")).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
		mvc.perform(put("/api/admin/ai/access").with(as(admin, "ROLE_ADMIN")).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.access.enabled").value(true));
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/admin/ai/allowed-users")
			.with(as(admin, "ROLE_ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"" + member.getUsername() + "\"}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.access.allowedUsers[0].username").value(member.getUsername()));
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/admin/ai/allowed-users")
			.with(as(admin, "ROLE_ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"nobody_here\"}")).andExpect(status().isNotFound());
		assertThat(jdbc.queryForObject("select count(*) from moderation_actions where target_type = 'AI_SETTINGS' and action_type in ('UPDATE_ACCESS','ALLOW_USER')", Integer.class)).isEqualTo(2);
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/admin/ai/allowed-users/" + member.getId())
			.with(as(admin, "ROLE_ADMIN")).with(csrf())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.access.allowedUsers").isEmpty());
	}

	@Test
	void membersSeeTheirOwnTodayUsage() throws Exception {
		jdbc.update("update ai_settings set autofill_daily_limit = 4");
		mvc.perform(get("/api/ai/usage")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/ai/usage").with(as(member, "ROLE_USER")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.autofill.limit").value(4))
			.andExpect(jsonPath("$.data.autofill.remaining").value(4))
			.andExpect(jsonPath("$.data.launchCheck.limit").value(5));
	}

}
