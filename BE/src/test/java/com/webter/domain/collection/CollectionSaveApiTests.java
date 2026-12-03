package com.webter.domain.collection;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.util.List;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// P1-5 컬렉션 저장: 공개 대상만, 자기 자산 제한, 일반 팀원 예외(공식 0), 비공개 유지·복원, 5점 인기 반영. 각 테스트는 롤백된다.
class CollectionSaveApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	RequestPostProcessor as(User user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()),
				null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	long publicCollection(User owner, Long team, String title) {
		flushAndClear();
		long svc = createService(owner, "https://example.com/cs-" + title).getId();
		flushAndClear();
		Number id = jdbc.queryForObject("""
				insert into collections (owner_user_id, owner_team_id, title, summary, visibility, first_published_at)
				values (?, ?, ?, 's', 'PUBLIC', now()) returning collection_id""", Number.class, team == null ? owner.getId() : null, team,
				title);
		jdbc.update("insert into collection_items (collection_id, service_id, position) values (?, ?, 0)", id.longValue(), svc);
		return id.longValue();
	}

	String save(long col) {
		return "/api/collections/" + col + "/save";
	}

	@Test
	void savingNeedsLoginAndOnlyPublicCollectionsAndCountsOfficialSavesOnce() throws Exception {
		User owner = createUser("cs_owner");
		User fan = createUser("cs_fan");
		User fan2 = createUser("cs_fan2");
		long col = publicCollection(owner, null, "공개");

		mvc.perform(put(save(col)).with(csrf())).andExpect(status().isUnauthorized());
		mvc.perform(put(save(col)).with(as(fan))).andExpect(status().isForbidden());
		mvc.perform(get("/api/collections/" + col)).andExpect(jsonPath("$.data.saved").value(false))
			.andExpect(jsonPath("$.data.canSave").value(false)).andExpect(jsonPath("$.data.saveCount").value(0));
		mvc.perform(get("/api/collections/" + col).with(as(fan))).andExpect(jsonPath("$.data.canSave").value(true));

		// 멱등: 두 번 저장해도 공식 저장 수는 1
		mvc.perform(put(save(col)).with(as(fan)).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.data.saveCount").value(1));
		mvc.perform(put(save(col)).with(as(fan)).with(csrf())).andExpect(jsonPath("$.data.saveCount").value(1));
		mvc.perform(put(save(col)).with(as(fan2)).with(csrf())).andExpect(jsonPath("$.data.saveCount").value(2));
		mvc.perform(get("/api/collections/" + col).with(as(fan))).andExpect(jsonPath("$.data.saved").value(true))
			.andExpect(jsonPath("$.data.saveCount").value(2));
		// 저장은 좋아요와 별개이고 서비스 저장 목록에 들어가지 않는다
		mvc.perform(get("/api/collections/" + col).with(as(fan))).andExpect(jsonPath("$.data.liked").value(false))
			.andExpect(jsonPath("$.data.likeCount").value(0));
		Assertions.assertThat(jdbc.queryForObject("select count(*) from service_reactions", Long.class)).isZero();
		mvc.perform(get("/api/users/me/saved-collections").with(as(fan))).andExpect(jsonPath("$.data", hasSize(1)))
			.andExpect(jsonPath("$.data[0].accessible").value(true)).andExpect(jsonPath("$.data[0].summary.title").value("공개"));
		mvc.perform(get("/api/users/me/saved-collections")).andExpect(status().isUnauthorized());

		mvc.perform(delete(save(col)).with(as(fan)).with(csrf())).andExpect(jsonPath("$.data.saveCount").value(1));
		mvc.perform(delete(save(col)).with(as(fan)).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.data.saveCount").value(1));
	}

	@Test
	void ownersAreRefusedAndPrivateCollectionsAreHiddenFromNewSaves() throws Exception {
		User owner = createUser("cs_own2");
		User stranger = createUser("cs_str2");
		long col = publicCollection(owner, null, "소유");
		mvc.perform(put(save(col)).with(as(owner)).with(csrf())).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("COLLECTION_403_04"));
		jdbc.update("update collections set visibility = 'PRIVATE' where collection_id = ?", col);
		flushAndClear();
		mvc.perform(put(save(col)).with(as(stranger)).with(csrf())).andExpect(status().isNotFound());
		mvc.perform(put("/api/collections/999999/save").with(as(stranger)).with(csrf())).andExpect(status().isNotFound());
	}

	@Test
	void privateKeepsRelationLimitsAccessAndRestoresOnRepublishAndDeleteRemoves() throws Exception {
		User owner = createUser("cs_own3");
		User fan = createUser("cs_fan3");
		long col = publicCollection(owner, null, "전환");
		mvc.perform(put(save(col)).with(as(fan)).with(csrf())).andExpect(status().isOk());

		mvc.perform(put("/api/collections/" + col + "/visibility").with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"visibility\":\"PRIVATE\"}")).andExpect(status().isOk());
		flushAndClear();
		// 관계는 유지, 접근은 제한(summary 없음), 상세는 404, 해제는 가능
		Assertions.assertThat(jdbc.queryForObject("select count(*) from collection_saves", Long.class)).isEqualTo(1);
		mvc.perform(get("/api/users/me/saved-collections").with(as(fan))).andExpect(jsonPath("$.data", hasSize(1)))
			.andExpect(jsonPath("$.data[0].accessible").value(false)).andExpect(jsonPath("$.data[0].summary").doesNotExist());
		mvc.perform(get("/api/collections/" + col).with(as(fan))).andExpect(status().isNotFound());
		// 비공개 컬렉션은 신규 저장 불가(404)이지만 해제는 가능하다
		mvc.perform(put(save(col)).with(as(fan)).with(csrf())).andExpect(status().isNotFound());
		mvc.perform(delete(save(col)).with(as(fan)).with(csrf())).andExpect(status().isOk());
	}

	@Test
	void republishRestoresAndDeleteCleansRelations() throws Exception {
		User owner = createUser("cs_own4");
		User fan = createUser("cs_fan4");
		long col = publicCollection(owner, null, "복원");
		mvc.perform(put(save(col)).with(as(fan)).with(csrf())).andExpect(status().isOk());
		jdbc.update("update collections set visibility = 'PRIVATE' where collection_id = ?", col);
		flushAndClear();
		mvc.perform(delete(save(col)).with(as(fan)).with(csrf())).andExpect(status().isOk());
		mvc.perform(put(save(col)).with(as(fan)).with(csrf())).andExpect(status().isNotFound());
		jdbc.update("update collections set visibility = 'PUBLIC' where collection_id = ?", col);
		flushAndClear();
		mvc.perform(put(save(col)).with(as(fan)).with(csrf())).andExpect(status().isOk());
		jdbc.update("update collections set visibility = 'PRIVATE' where collection_id = ?", col);
		flushAndClear();
		jdbc.update("update collections set visibility = 'PUBLIC' where collection_id = ?", col);
		flushAndClear();
		mvc.perform(get("/api/users/me/saved-collections").with(as(fan))).andExpect(jsonPath("$.data[0].accessible").value(true));
		mvc.perform(get("/api/collections/" + col).with(as(fan))).andExpect(jsonPath("$.data.saved").value(true));

		mvc.perform(delete("/api/collections/" + col).with(as(owner)).with(csrf())).andExpect(status().isOk());
		flushAndClear();
		Assertions.assertThat(jdbc.queryForObject("select count(*) from collection_saves", Long.class)).isZero();
		mvc.perform(get("/api/users/me/saved-collections").with(as(fan))).andExpect(jsonPath("$.data", hasSize(0)));
	}

	@Test
	void teamRulesMemberAllowedWithZeroOfficialAdminOwnerRefusedAndPromotionRemovesSave() throws Exception {
		User owner = createUser("cs_t_owner");
		User admin = createUser("cs_t_admin");
		User member = createUser("cs_t_member");
		User outsider = createUser("cs_t_out");
		long team = createTeam(owner, "cs-team");
		addTeamMember(team, admin, "ADMIN");
		addTeamMember(team, member, "MEMBER");
		long col = publicCollection(owner, team, "팀 모음");

		mvc.perform(put(save(col)).with(as(owner)).with(csrf())).andExpect(status().isForbidden());
		mvc.perform(put(save(col)).with(as(admin)).with(csrf())).andExpect(status().isForbidden());
		// 일반 팀원: 저장 가능, 공식 저장 수와 인기 점수는 0
		mvc.perform(put(save(col)).with(as(member)).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.data.saved").value(true))
			.andExpect(jsonPath("$.data.saveCount").value(0));
		mvc.perform(get("/api/collections/" + col).with(as(member))).andExpect(jsonPath("$.data.saved").value(true))
			.andExpect(jsonPath("$.data.saveCount").value(0));
		// 외부 회원은 공식 +1
		mvc.perform(put(save(col)).with(as(outsider)).with(csrf())).andExpect(jsonPath("$.data.saveCount").value(1));

		// 승격하면 일반 팀원 저장이 제거되고 이후 자동 복원되지 않는다
		mvc.perform(put("/api/teams/" + team + "/members/" + member.getId() + "/role").with(as(owner)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}")).andExpect(status().isOk());
		flushAndClear();
		Assertions.assertThat(jdbc.queryForObject("select count(*) from collection_saves where user_id = ?", Long.class, member.getId()))
			.isZero();
		mvc.perform(put("/api/teams/" + team + "/members/" + member.getId() + "/role").with(as(owner)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"MEMBER\"}")).andExpect(status().isOk());
		flushAndClear();
		mvc.perform(get("/api/collections/" + col).with(as(member))).andExpect(jsonPath("$.data.saved").value(false))
			.andExpect(jsonPath("$.data.saveCount").value(1));
	}

	@Test
	void savesAddFivePointsToPopularOrderOnlyForOfficialSaves() throws Exception {
		User owner = createUser("cs_pop_owner");
		User member = createUser("cs_pop_member");
		User f1 = createUser("cs_pop_f1");
		long team = createTeam(owner, "cs-pop-team");
		addTeamMember(team, member, "MEMBER");
		long personal = publicCollection(owner, null, "개인A");
		long teamCol = publicCollection(owner, team, "팀B");
		jdbc.update("update collections set created_at = now() - interval '1 day' where collection_id = ?", personal);
		flushAndClear();
		// 팀 일반 팀원 저장은 0점이라 순서를 바꾸지 못한다(동점이면 최신순: 팀B)
		mvc.perform(put(save(teamCol)).with(as(member)).with(csrf())).andExpect(status().isOk());
		mvc.perform(get("/api/collections").param("sort", "POPULAR")).andExpect(jsonPath("$.data.items[0].title").value("팀B"));
		// 외부 회원 저장 1건 = 5점. 좋아요 1건(3점)보다 크다
		mvc.perform(put(save(personal)).with(as(f1)).with(csrf())).andExpect(status().isOk());
		mvc.perform(put("/api/collections/" + teamCol + "/like").with(as(f1)).with(csrf())).andExpect(status().isOk());
		mvc.perform(get("/api/collections").param("sort", "POPULAR")).andExpect(jsonPath("$.data.items[0].title").value("개인A"))
			.andExpect(jsonPath("$.data.items[0].saveCount").value(1));
		// 저장 해제하면 점수가 빠진다
		mvc.perform(delete(save(personal)).with(as(f1)).with(csrf())).andExpect(status().isOk());
		mvc.perform(get("/api/collections").param("sort", "POPULAR")).andExpect(jsonPath("$.data.items[0].title").value("팀B"));
	}

}
