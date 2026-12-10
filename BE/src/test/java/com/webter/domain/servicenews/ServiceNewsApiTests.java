package com.webter.domain.servicenews;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 서비스별 새소식 알림: 구독 권한·제작 일지 신규 공개·버전 추가 알림, 중복 방지, 알림 설정을 확인한다. 각 테스트는 롤백된다.
class ServiceNewsApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	User maker;

	User fan;

	User other;

	long sid;

	@BeforeEach
	void setUp() {
		maker = createUser("sn_maker");
		fan = createUser("sn_fan");
		other = createUser("sn_other");
		sid = createService(maker, "https://sn.example.test").getId();
		em.flush();
		em.clear();
	}

	@Test
	void membersSubscribeAndUnsubscribeButMakersAndGuestsCannot() throws Exception {
		mvc.perform(get(url())).andExpect(status().isOk()).andExpect(jsonPath("$.data.subscribed").value(false));
		mvc.perform(put(url()).with(csrf())).andExpect(status().isUnauthorized());
		mvc.perform(put(url()).with(as(maker)).with(csrf())).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("SERVICE_NEWS_403_01"));
		mvc.perform(put(url()).with(as(fan)).with(csrf())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.subscribed").value(true));
		// 반복해도 하나다
		mvc.perform(put(url()).with(as(fan)).with(csrf())).andExpect(status().isOk());
		assertThat(count("select count(*) from service_news_subscriptions where service_id = ?", sid)).isEqualTo(1);
		mvc.perform(get(url()).with(as(fan))).andExpect(jsonPath("$.data.subscribed").value(true));
		mvc.perform(get(url()).with(as(other))).andExpect(jsonPath("$.data.subscribed").value(false));
		mvc.perform(delete(url()).with(as(fan)).with(csrf())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.subscribed").value(false));
		mvc.perform(delete(url()).with(as(fan)).with(csrf())).andExpect(status().isOk());
		jdbc.update("update services set visibility_status = 'TEMP_HIDDEN' where service_id = ?", sid);
		mvc.perform(put(url()).with(as(other)).with(csrf())).andExpect(status().isNotFound());
	}

	@Test
	void publishingAReflectionNotifiesSubscribersOnceAndOnlyWhenPublic() throws Exception {
		subscribe(fan);
		// 비공개 일지는 알리지 않는다
		String id = createReflection("PRIVATE", "첫 일지");
		assertThat(news(fan)).isZero();
		// 처음 공개될 때 알린다
		updateReflection(id, "PUBLIC", "첫 일지");
		assertThat(news(fan)).isEqualTo(1);
		assertThat(count("select count(*) from notifications where notification_type = 'SERVICE_NEWS' and target_kind = 'REFLECTION' and recipient_id = ? and actor_id is not null", fan.getId()))
			.isEqualTo(1);
		// 본문 수정·비공개 후 재공개로는 다시 알리지 않는다
		updateReflection(id, "PUBLIC", "수정한 일지");
		updateReflection(id, "PRIVATE", "수정한 일지");
		updateReflection(id, "PUBLIC", "수정한 일지");
		assertThat(news(fan)).isEqualTo(1);
		// 제작자와 구독하지 않은 회원에게는 가지 않는다
		assertThat(news(maker)).isZero();
		assertThat(news(other)).isZero();
		// 새 공개 일지는 따로 알린다
		createReflection("PUBLIC", "둘째 일지");
		assertThat(news(fan)).isEqualTo(2);
	}

	@Test
	void addingAVersionNotifiesButEditingOrResavingDoesNot() throws Exception {
		subscribe(fan);
		String first = "[{\"version\":\"v1.0\",\"title\":\"첫 출시\",\"content\":\"내용\"}]";
		mvc.perform(put("/api/services/" + sid + "/versions").with(as(maker)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content(first)).andExpect(status().isOk());
		assertThat(news(fan)).isEqualTo(1);
		long versionId = jdbc.queryForObject("select service_version_id from service_versions where service_id = ?", Long.class, sid);
		// id를 붙여 다시 저장하거나 고치는 것은 알리지 않는다
		String resave = "[{\"id\":\"" + versionId + "\",\"version\":\"v1.0\",\"title\":\"첫 출시(수정)\",\"content\":\"내용\"}]";
		mvc.perform(put("/api/services/" + sid + "/versions").with(as(maker)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content(resave)).andExpect(status().isOk());
		assertThat(news(fan)).isEqualTo(1);
		// 새 버전을 더하면 알린다
		String more = "[{\"id\":\"" + versionId + "\",\"version\":\"v1.0\",\"title\":\"첫 출시(수정)\",\"content\":\"내용\"},"
				+ "{\"version\":\"v1.1\",\"title\":\"개선\",\"content\":\"내용2\"}]";
		mvc.perform(put("/api/services/" + sid + "/versions").with(as(maker)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content(more)).andExpect(status().isOk());
		assertThat(news(fan)).isEqualTo(2);
	}

	@Test
	void turnedOffPreferenceAndPrivateServicesAreNotNotified() throws Exception {
		subscribe(fan);
		subscribe(other);
		mvc.perform(put("/api/notifications/settings/SERVICE_NEWS").with(as(other)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isOk());
		createReflection("PUBLIC", "공개 일지");
		assertThat(news(fan)).isEqualTo(1);
		assertThat(news(other)).isZero();
		jdbc.update("update services set visibility_status = 'TEMP_HIDDEN' where service_id = ?", sid);
		createReflection("PUBLIC", "비공개 서비스 일지");
		assertThat(news(fan)).isEqualTo(1);
	}

	private void subscribe(User user) throws Exception {
		mvc.perform(put(url()).with(as(user)).with(csrf())).andExpect(status().isOk());
	}

	private String createReflection(String visibility, String title) throws Exception {
		String body = mvc.perform(post("/api/users/me/reflections").with(as(maker)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"serviceId\":" + sid + ",\"title\":\"" + title + "\",\"body\":\"본문\",\"visibility\":\"" + visibility + "\"}"))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.id");
	}

	private void updateReflection(String id, String visibility, String title) throws Exception {
		String current = mvc.perform(get("/api/users/me/reflections/" + id).with(as(maker))).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		String revision = JsonPath.read(current, "$.data.revision");
		mvc.perform(put("/api/users/me/reflections/" + id).with(as(maker)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"revision\":\"" + revision + "\",\"serviceId\":" + sid + ",\"title\":\"" + title
					+ "\",\"body\":\"본문\",\"visibility\":\"" + visibility + "\"}")).andExpect(status().isOk());
	}

	private long news(User user) {
		return count("select count(*) from notifications where notification_type = 'SERVICE_NEWS' and recipient_id = ?",
				user.getId());
	}

	private long count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	private String url() {
		return "/api/services/" + sid + "/news-subscription";
	}

	static RequestPostProcessor as(User user) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList("ROLE_USER")));
	}

}
