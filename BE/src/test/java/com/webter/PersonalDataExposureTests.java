package com.webter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.jayway.jsonpath.JsonPath;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * 개인정보 노출 검사. 로그인 계정 이메일(구글 이메일)·계정 상태 같은 값을 눈에 띄는 값으로 넣어 두고,
 * 비회원과 다른 회원이 읽을 수 있는 공개 조회 응답에 그 값이 섞여 나오지 않는지 확인한다.
 */
class PersonalDataExposureTests extends DomainFixtureTest {

	static final String LOGIN_EMAIL = "canary.login.email@leak-check.example";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	RequestPostProcessor as(User user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()), null,
				List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	@Test
	void publicReadsNeverContainLoginEmailOrAccountState() throws Exception {
		User maker = createUser("pii_maker");
		User fan = createUser("pii_fan");
		User viewer = createUser("pii_viewer");
		long team = createTeam(maker, "pii_team");
		addTeamMember(team, fan, "MEMBER");
		var service = createService(maker, "https://pii.example.test");
		em.flush();
		jdbc.update("update users set email = ? where user_id in (?, ?, ?)", LOGIN_EMAIL, maker.getId(), fan.getId(), viewer.getId());
		jdbc.update("update services set visibility_status = 'PUBLIC' where service_id = ?", service.getId());
		em.clear();

		mvc.perform(post("/api/users/" + maker.getId() + "/follow").with(as(fan)).with(csrf())).andReturn();
		String created = mvc.perform(post("/api/community/posts").with(as(maker)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"board\":\"USER\",\"title\":\"제목\",\"body\":\"본문\"}")).andReturn().getResponse().getContentAsString();
		String post = String.valueOf((Object) JsonPath.read(created, "$.data.id"));
		mvc.perform(put("/api/community/posts/" + post + "/opinions/mine").with(as(fan)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"의견\"}")).andReturn();

		List<String> urls = new ArrayList<>(List.of("/api/users/" + maker.getId(), "/api/users/" + maker.getId() + "/followers",
				"/api/users/" + fan.getId() + "/following", "/api/users/" + maker.getId() + "/follow-summary",
				"/api/users/" + maker.getId() + "/teams", "/api/users/" + maker.getId() + "/services",
				"/api/users/search?q=pii", "/api/teams/" + team, "/api/teams/" + team + "/members", "/api/teams/" + team + "/followers",
				"/api/services/" + service.getId(), "/api/services?q=", "/api/community/posts", "/api/community/posts/" + post,
				"/api/community/posts/" + post + "/opinions", "/api/collections", "/api/notices"));
		int nonEmpty = 0;
		for (String url : urls) {
			for (RequestPostProcessor who : new RequestPostProcessor[] { r -> r, as(viewer) }) {
				var res = mvc.perform(get(url).with(who).with(r -> {
					r.setRemoteAddr("198.51.100." + (1 + Math.abs(url.hashCode()) % 200));
					return r;
				})).andReturn().getResponse();
				String body = res.getContentAsString();
				assertThat(body).as(url).doesNotContain(LOGIN_EMAIL).doesNotContainIgnoringCase("accountStatus")
					.doesNotContainIgnoringCase("account_status");
				if (res.getStatus() == 200 && body.length() > 60) {
					nonEmpty++;
				}
			}
		}
		assertThat(nonEmpty).as("실제로 내용이 있는 응답을 검사했는지").isGreaterThan(20);
	}

}
