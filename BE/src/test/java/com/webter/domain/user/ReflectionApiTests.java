package com.webter.domain.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import com.webter.domain.webservice.entity.WebService;
import com.webter.global.security.SessionPrincipal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

class ReflectionApiTests extends DomainFixtureTest {

	static final String PATH = "/api/users/me/reflections";
	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired JsonMapper json;
	@Autowired com.webter.global.validation.ProfanityFilter profanity;
	User owner;
	User other;
	WebService service;
	WebService otherService;

	@BeforeEach void setUp() {
		owner = createUser("reflection_owner"); other = createUser("reflection_other");
		service = createService(owner, "https://reflection-owner.example.test");
		otherService = createService(other, "https://reflection-other.example.test"); em.flush();
	}
	RequestPostProcessor as(User user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()),
				null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}
	String create(User user, long serviceId, String title) throws Exception {
		return mvc.perform(post(PATH).with(as(user)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(java.util.Map.of("serviceId", serviceId, "title", title, "visibility", "PRIVATE", "body", "    const learned = true;\n\n## 배운 점\n\n**비공개 기록**\n\n"))))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}
	String field(String response, String path) { return com.jayway.jsonpath.JsonPath.read(response, "$.data." + path); }
	String update(String revision, long serviceId, String title) {
		return json.writeValueAsString(java.util.Map.of("revision", revision, "serviceId", serviceId, "title", title, "body", "# 변경 내용"));
	}

	@Test void serviceLinkedMarkdownIsStoredPrivatelyAndCanBeReadByItsAuthor() throws Exception {
		String saved = create(owner, service.getId(), "첫 개발 일지");
		String id = field(saved, "id");
		mvc.perform(get(PATH + "/" + id).with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.title").value("첫 개발 일지"))
			.andExpect(jsonPath("$.data.body").value("    const learned = true;\n\n## 배운 점\n\n**비공개 기록**\n\n"))
			.andExpect(jsonPath("$.data.serviceId").value(service.getId().intValue()));
		mvc.perform(get("/api/users/" + owner.getId())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.reflections").doesNotExist());
		mvc.perform(get("/api/services/" + service.getId())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.reflections").doesNotExist());
	}

	@Test void otherMembersCannotReadEditOrDeleteAnAuthorsNote() throws Exception {
		String saved = create(owner, service.getId(), "개인 개발 일지");
		String id = field(saved, "id"), revision = field(saved, "revision");
		mvc.perform(get(PATH + "/" + id).with(as(other))).andExpect(status().isNotFound());
		mvc.perform(put(PATH + "/" + id).with(as(other)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(update(revision, otherService.getId(), "수정 시도"))).andExpect(status().isNotFound());
		mvc.perform(delete(PATH + "/" + id).with(as(other)).with(csrf()).param("revision", revision)).andExpect(status().isNotFound());
		mvc.perform(get(PATH).with(as(other))).andExpect(jsonPath("$.data.total").value(0));
		mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
		mvc.perform(get(PATH + "/" + id)).andExpect(status().isUnauthorized());
	}

	@Test void notesCanOnlyBeNewlyAttachedToServicesRegisteredByTheAuthor() throws Exception {
		mvc.perform(post(PATH).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"serviceId\":" + otherService.getId() + ",\"title\":\"개발 일지\",\"body\":\"내용\",\"visibility\":\"PRIVATE\"}"))
			.andExpect(status().isNotFound());
		String saved = create(owner, service.getId(), "정상 개발 일지");
		mvc.perform(put(PATH + "/" + field(saved, "id")).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(update(field(saved, "revision"), otherService.getId(), "연결 변경"))).andExpect(status().isNotFound());
	}

	@Test void updateAndDeleteRequireTheCurrentRevision() throws Exception {
		String saved = create(owner, service.getId(), "첫 개발 일지");
		String id = field(saved, "id"), first = field(saved, "revision");
		String changed = mvc.perform(put(PATH + "/" + id).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(update(first, service.getId(), "수정 개발 일지"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.title").value("수정 개발 일지")).andReturn().getResponse().getContentAsString();
		mvc.perform(put(PATH + "/" + id).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(update(first, service.getId(), "늦은 응답"))).andExpect(status().isConflict());
		mvc.perform(delete(PATH + "/" + id).with(as(owner)).with(csrf()).param("revision", first)).andExpect(status().isConflict());
		mvc.perform(delete(PATH + "/" + id).with(as(owner)).with(csrf()).param("revision", field(changed, "revision"))).andExpect(status().isOk());
		mvc.perform(get(PATH + "/" + id).with(as(owner))).andExpect(status().isNotFound());
	}

	@Test void serviceFiltersAndPaginationOnlyListTheCurrentMembersNotes() throws Exception {
		WebService second = createService(owner, "https://reflection-second.example.test"); em.flush();
		create(owner, service.getId(), "첫째"); create(owner, second.getId(), "둘째"); create(other, otherService.getId(), "남의 개발 일지");
		mvc.perform(get(PATH).with(as(owner)).param("size", "1").param("page", "1"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2)).andExpect(jsonPath("$.data.items", hasSize(1)));
		mvc.perform(get(PATH).with(as(owner)).param("serviceId", String.valueOf(second.getId())))
			.andExpect(jsonPath("$.data.items[0].title").value("둘째")).andExpect(jsonPath("$.data.total").value(1));
	}

	@Test void deletingServicePreservesThePrivateHistoryAndWithdrawalRemovesIt() throws Exception {
		String saved = create(owner, service.getId(), "남기는 기록");
		jdbc.update("DELETE FROM services WHERE service_id = ?", service.getId());
		mvc.perform(get(PATH + "/" + field(saved, "id")).with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.serviceName").value(service.getName()));
		jdbc.update("DELETE FROM users WHERE user_id = ?", owner.getId());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM user_reflections", Integer.class)).isZero();
	}

	@Test void invalidContentPaginationAndMissingCsrfAreRejected() throws Exception {
		mvc.perform(post(PATH).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"serviceId\":" + service.getId() + ",\"title\":\"  \",\"body\":\"내용\",\"visibility\":\"PRIVATE\"}"))
			.andExpect(status().isBadRequest());
		// 공개 여부는 작성 때마다 직접 골라야 한다(기본값 없음)
		mvc.perform(post(PATH).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"serviceId\":" + service.getId() + ",\"title\":\"일지\",\"body\":\"내용\"}"))
			.andExpect(status().isBadRequest());
		mvc.perform(post(PATH).with(as(owner)).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isForbidden());
		mvc.perform(get(PATH).with(as(owner)).param("page", "-1")).andExpect(status().isBadRequest());
		mvc.perform(get(PATH).with(as(owner)).param("size", "101")).andExpect(status().isBadRequest());
	}

	String createWith(User user, long serviceId, String title, String visibility) throws Exception {
		return mvc.perform(post(PATH).with(as(user)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(java.util.Map.of("serviceId", serviceId, "title", title, "visibility", visibility,
				"body", "## 배운 점\n\n본문"))))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	@Test void onlyPublicReflectionsAppearOnThePublicServiceTabWithoutViewCountsOrReactions() throws Exception {
		String open = createWith(owner, service.getId(), "공개 일지", "PUBLIC");
		String closed = createWith(owner, service.getId(), "비공개 일지", "PRIVATE");
		String list = "/api/services/" + service.getId() + "/reflections";
		mvc.perform(get(list)).andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1))
			.andExpect(jsonPath("$.data.items[0].title").value("공개 일지"))
			.andExpect(jsonPath("$.data.items[0].author.username").value("reflection_owner"))
			.andExpect(jsonPath("$.data.canWrite").value(false))
			.andExpect(jsonPath("$.data.items[0].viewCount").doesNotExist())
			.andExpect(jsonPath("$.data.items[0].likeCount").doesNotExist());
		mvc.perform(get(list).with(as(owner))).andExpect(jsonPath("$.data.canWrite").value(true))
			.andExpect(jsonPath("$.data.total").value(1));
		mvc.perform(get(list).with(as(other))).andExpect(jsonPath("$.data.canWrite").value(false));
		mvc.perform(get(list + "/" + field(open, "id"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.body").value("## 배운 점\n\n본문")).andExpect(jsonPath("$.data.canManage").value(false));
		// 비공개는 직접 주소로도 열리지 않는다. 작성자에게만 열린다
		mvc.perform(get(list + "/" + field(closed, "id"))).andExpect(status().isNotFound());
		mvc.perform(get(list + "/" + field(closed, "id")).with(as(other))).andExpect(status().isNotFound());
		mvc.perform(get(list + "/" + field(closed, "id")).with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.canManage").value(true));
		// 다른 서비스 주소로 본문을 열 수 없다
		mvc.perform(get("/api/services/" + otherService.getId() + "/reflections/" + field(open, "id")))
			.andExpect(status().isNotFound());
	}

	@Test void switchingVisibilityHidesOrShowsAndOldReflectionsStayPrivate() throws Exception {
		String saved = createWith(owner, service.getId(), "일지", "PRIVATE");
		String id = field(saved, "id");
		String list = "/api/services/" + service.getId() + "/reflections";
		mvc.perform(get(list)).andExpect(jsonPath("$.data.total").value(0));
		String opened = mvc.perform(put(PATH + "/" + id).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(java.util.Map.of("revision", field(saved, "revision"), "serviceId", service.getId(),
				"title", "일지", "body", "내용", "visibility", "PUBLIC")))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.visibility").value("PUBLIC")).andReturn().getResponse().getContentAsString();
		mvc.perform(get(list)).andExpect(jsonPath("$.data.total").value(1));
		// visibility를 생략한 수정은 현재 공개 상태를 유지한다
		mvc.perform(put(PATH + "/" + id).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(update(field(opened, "revision"), service.getId(), "제목만 수정"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.visibility").value("PUBLIC"));
		// 서비스를 비공개/숨김으로 돌리면 공개 목록에서도 열리지 않는다
		jdbc.update("UPDATE services SET visibility_status = 'HIDDEN' WHERE service_id = ?", service.getId());
		mvc.perform(get(list)).andExpect(status().isNotFound());
	}

	@Test void teamServiceReflectionsAreManagedByTeamOwnersAndAdminsNotPlainMembers() throws Exception {
		User admin = createUser("refl_admin"), member = createUser("refl_member");
		long team = createTeam(owner, "reflection-team");
		addTeamMember(team, admin, "ADMIN"); addTeamMember(team, member, "MEMBER");
		WebService teamService = createTeamService(team, owner, "https://reflection-team.example.test"); em.flush();
		// 일반 팀원은 쓸 수 없고, 소유자·관리자는 쓸 수 있다
		mvc.perform(post(PATH).with(as(member)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"serviceId\":" + teamService.getId() + ",\"title\":\"t\",\"body\":\"b\",\"visibility\":\"PUBLIC\"}"))
			.andExpect(status().isNotFound());
		String saved = createWith(owner, teamService.getId(), "팀 일지", "PRIVATE");
		String id = field(saved, "id"), revision = field(saved, "revision");
		// 관리자는 다른 사람이 쓴 팀 일지도 보고 공개로 바꿀 수 있고 일반 팀원·외부인은 못 본다
		mvc.perform(get(PATH + "/" + id).with(as(admin))).andExpect(status().isOk());
		mvc.perform(get(PATH + "/" + id).with(as(member))).andExpect(status().isNotFound());
		mvc.perform(get(PATH + "/" + id).with(as(other))).andExpect(status().isNotFound());
		mvc.perform(put(PATH + "/" + id).with(as(member)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(update(revision, teamService.getId(), "일반 팀원 시도"))).andExpect(status().isNotFound());
		mvc.perform(put(PATH + "/" + id).with(as(admin)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(java.util.Map.of("revision", revision, "serviceId", teamService.getId(), "title", "관리자 수정",
				"body", "내용", "visibility", "PUBLIC")))).andExpect(status().isOk());
		String list = "/api/services/" + teamService.getId() + "/reflections";
		mvc.perform(get(list).with(as(admin))).andExpect(jsonPath("$.data.canWrite").value(true)).andExpect(jsonPath("$.data.total").value(1));
		mvc.perform(get(list).with(as(member))).andExpect(jsonPath("$.data.canWrite").value(false));
	}

	@Test void 비속어가_들어간_일지는_등록을_거절하고_이유를_알려_준다() throws Exception {
		String word = com.webter.global.validation.ProfanityFilterAccess.firstWord(profanity);
		mvc.perform(post(PATH).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(java.util.Map.of("serviceId", service.getId(), "title", "정상 제목", "visibility", "PRIVATE", "body", "앞 " + word + " 뒤"))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(com.webter.global.validation.Clean.MESSAGE))
			.andExpect(jsonPath("$.data.body").value(com.webter.global.validation.Clean.MESSAGE));
	}

}
