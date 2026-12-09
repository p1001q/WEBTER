package com.webter.domain.collection;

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
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 컬렉션: 한도·공개 규칙·팀 권한·숨김 서비스·분류 계층·좋아요·운영진 제재. 각 테스트는 롤백된다.
class CollectionApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	RequestPostProcessor as(User user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()),
				null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	ResultActions json(MockHttpServletRequestBuilder b, User user, String body) throws Exception {
		return mvc.perform(b.with(as(user)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	static String body(String title, String ownership) {
		return "{\"title\":\"" + title + "\",\"summary\":\"요약\",\"description\":\"## 설명\",\"visibility\":\"PRIVATE\",\"ownership\":"
				+ ownership + "}";
	}

	long create(User user, String title) throws Exception {
		return created(json(post("/api/collections"), user, body(title, "{\"type\":\"PERSONAL\"}")));
	}

	long createForTeam(User user, long team, String title) throws Exception {
		return created(json(post("/api/collections"), user, body(title, "{\"type\":\"TEAM\",\"teamId\":" + team + "}")));
	}

	long created(ResultActions a) throws Exception {
		String res = a.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		flushAndClear();
		return Long.parseLong(JsonPath.read(res, "$.data.id"));
	}

	long addItem(User user, long collection, long service, Long node) throws Exception {
		String res = json(post("/api/collections/" + collection + "/items"), user,
				"{\"serviceId\":" + service + (node == null ? "" : ",\"nodeId\":" + node) + "}")
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		flushAndClear();
		return Long.parseLong(JsonPath.read(res, "$.data.itemId"));
	}

	long node(User user, long collection, Long parent, String name) throws Exception {
		String res = json(post("/api/collections/" + collection + "/nodes"), user,
				"{" + (parent == null ? "" : "\"parentId\":" + parent + ",") + "\"name\":\"" + name + "\"}")
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		flushAndClear();
		return Long.parseLong(JsonPath.read(res, "$.data.id"));
	}

	void publish(User user, long collection) throws Exception {
		json(put("/api/collections/" + collection + "/visibility"), user, "{\"visibility\":\"PUBLIC\"}").andExpect(status().isOk());
		flushAndClear();
	}

	@Test
	void privateByDefaultNeedsAServiceToPublishAndThenAppearsInExplore() throws Exception {
		User owner = createUser("col_owner");
		User reader = createUser("col_reader");
		long svc = createService(owner, "https://example.com/col-1").getId();
		flushAndClear();
		long col = create(owner, "여름 모음");

		// 공개 설정으로 처음부터 만들 수 없고, 서비스가 없으면 공개로 바꿀 수 없다
		json(post("/api/collections"), owner, body("바로 공개", "{\"type\":\"PERSONAL\"}").replace("PRIVATE", "PUBLIC"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COLLECTION_400_02"));
		json(put("/api/collections/" + col + "/visibility"), owner, "{\"visibility\":\"PUBLIC\"}")
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COLLECTION_400_02"));
		// 비공개 컬렉션은 소유자만 보고 나머지는 없는 것으로 본다
		mvc.perform(get("/api/collections/" + col)).andExpect(status().isNotFound());
		mvc.perform(get("/api/collections/" + col).with(as(reader))).andExpect(status().isNotFound());
		mvc.perform(get("/api/collections/" + col).with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.manage.itemLimit").value(200)).andExpect(jsonPath("$.data.canLike").value(false));
		mvc.perform(get("/api/collections")).andExpect(jsonPath("$.data.total").value(0));

		addItem(owner, col, svc, null);
		publish(owner, col);
		mvc.perform(get("/api/collections/" + col)).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.serviceCount").value(1)).andExpect(jsonPath("$.data.manage").doesNotExist())
			.andExpect(jsonPath("$.data.tree.items[0].service.name").value("테스트 서비스"))
			.andExpect(jsonPath("$.data.tree.items[0].service.createdAt").isNotEmpty())
			.andExpect(jsonPath("$.data.tree.items[0].service.likes").value(0))
			.andExpect(jsonPath("$.data.tree.items[0].service.categories").isArray())
			.andExpect(jsonPath("$.data.owner.username").value("col_owner"));
		mvc.perform(get("/api/collections")).andExpect(jsonPath("$.data.total").value(1));
		mvc.perform(get("/api/collections").param("q", "COL_OWNER")).andExpect(jsonPath("$.data.total").value(1));
		mvc.perform(get("/api/collections").param("q", "여름")).andExpect(jsonPath("$.data.total").value(1));
		mvc.perform(get("/api/collections").param("q", "없는말")).andExpect(jsonPath("$.data.total").value(0));
		mvc.perform(get("/api/services/" + svc + "/collections")).andExpect(jsonPath("$.data.total").value(1));
		mvc.perform(get("/api/users/" + owner.getId() + "/collections")).andExpect(jsonPath("$.data.total").value(1));
		// 비공개로 되돌리면 탐색에서 사라진다. 한 번 공개한 뒤에는 서비스가 없어도 다시 공개할 수 있다
		json(put("/api/collections/" + col + "/visibility"), owner, "{\"visibility\":\"PRIVATE\"}").andExpect(status().isOk());
		mvc.perform(get("/api/collections")).andExpect(jsonPath("$.data.total").value(0));
	}

	@Test
	void includedRelationListsOthersPublicCollectionsPersonalAndTeamButNeverTheMembersOwn() throws Exception {
		User maker = createUser("col_inc_maker");
		User other = createUser("col_inc_other");
		User teamOwner = createUser("col_inc_town");
		flushAndClear();
		long svc = createService(maker, "https://example.com/col-inc").getId();
		long foreignTeam = createTeam(teamOwner, "col_inc_ft");
		long managedTeam = createTeam(teamOwner, "col_inc_mt");
		addTeamMember(managedTeam, maker, "ADMIN");
		flushAndClear();

		long personal = create(other, "타인 개인");
		long foreign = createForTeam(teamOwner, foreignTeam, "남의 팀");
		long managed = createForTeam(teamOwner, managedTeam, "내가 관리하는 팀");
		long own = create(maker, "내 컬렉션");
		long hidden = create(other, "비공개");
		for (long c : new long[] { personal, foreign, managed, own, hidden }) {
			addItem(c == personal || c == hidden ? other : c == own ? maker : teamOwner, c, svc, null);
		}
		for (long c : new long[] { personal, foreign, managed })
			publish(c == personal ? other : teamOwner, c);
		publish(maker, own);

		// 개인 소유(팀 컬럼 NULL)·팀 소유(개인 컬럼 NULL) 모두 담긴 목록에 나오고, 본인·관리 팀·비공개는 빠진다
		mvc.perform(get("/api/users/" + maker.getId() + "/collections").param("relation", "included"))
			.andExpect(jsonPath("$.data.total").value(2))
			.andExpect(jsonPath("$.data.items[*].id").value(org.hamcrest.Matchers.containsInAnyOrder(
					String.valueOf(personal), String.valueOf(foreign))));
		mvc.perform(get("/api/users/" + maker.getId() + "/collections").param("relation", "made"))
			.andExpect(jsonPath("$.data.total").value(2));
	}

	@Test
	void collectionsHaveNoHoldingLimitOnlyADailyCreationCap() throws Exception {
		User owner = createUser("col_limit");
		flushAndClear();
		// 보유 개수 제한은 없다(예전 한도였던 개인 5개를 넘겨도 만들 수 있다)
		for (int i = 0; i < 7; i++) {
			create(owner, "개인 " + i);
		}
		long team = createTeam(owner, "col_team_limit");
		flushAndClear();
		for (int i = 0; i < 12; i++) {
			createForTeam(owner, team, "팀 " + i);
		}
		mvc.perform(get("/api/users/me/collections").with(as(owner))).andExpect(jsonPath("$.data.items", hasSize(19)))
			.andExpect(jsonPath("$.data.personalCount").value(19)).andExpect(jsonPath("$.data.personalLimit").value(50));
		// 하루에 만들 수 있는 수(50개)를 넘으면 막는다
		jdbc.update("update collections set created_by = ?, created_at = now() where created_by is null or true", owner.getId());
		for (int i = 0; i < 31; i++) {
			jdbc.update("insert into collections (owner_user_id, title, summary, visibility, created_by) values (?, ?, '요약', 'PRIVATE', ?)",
					owner.getId(), "채움 " + i, owner.getId());
		}
		json(post("/api/collections"), owner, body("오십한째", "{\"type\":\"PERSONAL\"}")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COLLECTION_409_01"));
	}

	@Test
	void teamCollectionsAreManagedByOwnerAndAdminOnlyAndPrivateOnesStayHiddenFromMembers() throws Exception {
		User owner = createUser("col_t_owner");
		User admin = createUser("col_t_admin");
		User member = createUser("col_t_member");
		flushAndClear();
		long team = createTeam(owner, "col_t_team");
		addTeamMember(team, admin, "ADMIN");
		addTeamMember(team, member, "MEMBER");
		flushAndClear();

		json(post("/api/collections"), member, body("팀원 작성", "{\"type\":\"TEAM\",\"teamId\":" + team + "}"))
			.andExpect(status().isForbidden());
		long col = createForTeam(admin, team, "관리자 작성");
		mvc.perform(get("/api/collections/" + col).with(as(member))).andExpect(status().isNotFound());
		mvc.perform(get("/api/collections/" + col).with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.team.publicId").value("col_t_team"));
		json(put("/api/collections/" + col), member, "{\"title\":\"변경\",\"summary\":\"요약\"}").andExpect(status().isNotFound());
		long svc = createService(member, "https://example.com/col-team").getId();
		flushAndClear();
		addItem(admin, col, svc, null);
		publish(owner, col);
		// 공개 뒤에는 일반 팀원도 볼 수 있지만 관리는 할 수 없다
		mvc.perform(get("/api/collections/" + col).with(as(member))).andExpect(status().isOk());
		json(put("/api/collections/" + col), member, "{\"title\":\"변경\",\"summary\":\"요약\"}").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("COLLECTION_403_01"));
		mvc.perform(delete("/api/collections/" + col).with(as(member)).with(csrf())).andExpect(status().isForbidden());
		mvc.perform(get("/api/teams/" + team + "/collections")).andExpect(jsonPath("$.data.total").value(1));
		// 팀 컬렉션이 생기면 빈 팀 정리 대상에서 빠진다
		assertThat(jdbc.queryForObject("SELECT empty_since FROM teams WHERE team_id = ?", Object.class, team)).isNull();
		mvc.perform(delete("/api/collections/" + col).with(as(owner)).with(csrf())).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("SELECT empty_since IS NOT NULL FROM teams WHERE team_id = ?", Boolean.class, team)).isTrue();
	}

	@Test
	void hiddenServicesKeepTheirPlaceButNeverLeakAndLimitsCountThem() throws Exception {
		User owner = createUser("col_h_owner");
		User maker = createUser("col_h_maker");
		long a = createService(maker, "https://example.com/col-h-a").getId();
		long b = createService(maker, "https://example.com/col-h-b").getId();
		long c = createService(maker, "https://example.com/col-h-c").getId();
		flushAndClear();
		long col = create(owner, "숨김 확인");
		addItem(owner, col, a, null);
		long hiddenItem = addItem(owner, col, b, null);
		addItem(owner, col, c, null);
		publish(owner, col);
		jdbc.update("UPDATE services SET visibility_status = 'TEMP_HIDDEN' WHERE service_id = ?", b);
		flushAndClear();

		// 공개 응답에서는 숨김 서비스가 없고 개수에도 들지 않는다
		mvc.perform(get("/api/collections/" + col)).andExpect(jsonPath("$.data.serviceCount").value(2))
			.andExpect(jsonPath("$.data.tree.items", hasSize(2)));
		// 관리 응답은 자리표시자로만 보여 주고 서비스 정보는 주지 않는다
		String manage = mvc.perform(get("/api/collections/" + col).with(as(owner))).andReturn().getResponse().getContentAsString();
		assertThat((Object) JsonPath.read(manage, "$.data.tree.items[1].hidden")).isEqualTo(true);
		assertThat((Object) JsonPath.read(manage, "$.data.tree.items[1].service")).isNull();
		assertThat(manage).doesNotContain("테스트 서비스2").doesNotContain("https://example.com/col-h-b");
		assertThat((Number) JsonPath.read(manage, "$.data.manage.totalItemCount")).isEqualTo(3);
		// 숨김 서비스는 새로 담을 수 없고, 다시 공개되면 같은 자리로 돌아온다
		json(post("/api/collections/" + col + "/items"), owner, "{\"serviceId\":" + b + "}").andExpect(status().isNotFound());
		jdbc.update("UPDATE services SET visibility_status = 'PUBLIC' WHERE service_id = ?", b);
		flushAndClear();
		mvc.perform(get("/api/collections/" + col)).andExpect(jsonPath("$.data.serviceCount").value(3))
			.andExpect(jsonPath("$.data.tree.items[1].itemId").value(String.valueOf(hiddenItem)));
		// 원 서비스를 지우면 연결도 사라진다
		jdbc.update("DELETE FROM services WHERE service_id = ?", c);
		flushAndClear();
		mvc.perform(get("/api/collections/" + col)).andExpect(jsonPath("$.data.serviceCount").value(2));
	}

	@Test
	void duplicatesAndTwoHundredItemLimitIncludeHiddenServices() throws Exception {
		User owner = createUser("col_i_owner");
		flushAndClear();
		long col = create(owner, "많이 담기");
		long first = createService(owner, "https://example.com/col-i-0").getId();
		addItem(owner, col, first, null);
		json(post("/api/collections/" + col + "/items"), owner, "{\"serviceId\":" + first + "}")
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COLLECTION_409_03"));
		em.flush();
		jdbc.update("""
				INSERT INTO collection_items (collection_id, service_id, position)
				SELECT ?, s.service_id, row_number() OVER () FROM (
				  SELECT service_id FROM services ORDER BY service_id LIMIT 1) s
				ON CONFLICT DO NOTHING""", col);
		for (int i = 1; i < 199; i++) {
			long sid = createService(owner, "https://example.com/col-i-" + i).getId();
			jdbc.update("INSERT INTO collection_items (collection_id, service_id, position) VALUES (?, ?, ?)", col, sid, i);
		}
		jdbc.update("UPDATE services SET visibility_status = 'HIDDEN' WHERE service_id = (SELECT max(service_id) FROM services)");
		flushAndClear();
		long two = createService(owner, "https://example.com/col-i-x").getId();
		flushAndClear();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM collection_items WHERE collection_id = ?", Integer.class, col)).isEqualTo(199);
		addItem(owner, col, two, null);
		long three = createService(owner, "https://example.com/col-i-y").getId();
		flushAndClear();
		json(post("/api/collections/" + col + "/items"), owner, "{\"serviceId\":" + three + "}")
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COLLECTION_409_02"));
	}

	@Test
	void nodesAreLimitedToThreeLevelsCannotMoveIntoThemselvesAndDeleteShowsImpact() throws Exception {
		User owner = createUser("col_n_owner");
		long s1 = createService(owner, "https://example.com/col-n-1").getId();
		long s2 = createService(owner, "https://example.com/col-n-2").getId();
		long s3 = createService(owner, "https://example.com/col-n-3").getId();
		flushAndClear();
		long col = create(owner, "계층");
		long level2 = node(owner, col, null, "서울");
		long level3 = node(owner, col, level2, "강남");
		json(post("/api/collections/" + col + "/nodes"), owner, "{\"parentId\":" + level3 + ",\"name\":\"4단계\"}")
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COLLECTION_400_03"));
		addItem(owner, col, s1, null);
		addItem(owner, col, s2, level2);
		long item3 = addItem(owner, col, s3, level3);

		// 자기 자신·자기 하위로 이동 불가, 깊이 3 초과 이동 불가
		json(post("/api/collections/" + col + "/nodes/" + level2 + "/move"), owner, "{\"parentId\":" + level3 + ",\"index\":0}")
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COLLECTION_400_03"));
		json(post("/api/collections/" + col + "/nodes/" + level2 + "/move"), owner, "{\"parentId\":" + level2 + ",\"index\":0}")
			.andExpect(status().isBadRequest());
		long other = node(owner, col, null, "부산");
		json(post("/api/collections/" + col + "/nodes/" + level2 + "/move"), owner, "{\"parentId\":" + other + ",\"index\":0}")
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COLLECTION_400_03"));
		// 하위가 없는 분류는 옮길 수 있다
		json(post("/api/collections/" + col + "/nodes/" + level3 + "/move"), owner, "{\"parentId\":" + other + ",\"index\":0}")
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.tree.children[1].children[0].name").value("강남"));
		// 항목 이동과 순서
		json(post("/api/collections/" + col + "/items/" + item3 + "/move"), owner, "{\"nodeId\":null,\"index\":0}")
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.tree.items[0].itemId").value(String.valueOf(item3)))
			.andExpect(jsonPath("$.data.tree.items", hasSize(2)));

		mvc.perform(get("/api/collections/" + col + "/nodes/" + level2 + "/impact").with(as(owner)))
			.andExpect(jsonPath("$.data.serviceCount").value(1)).andExpect(jsonPath("$.data.descendantNodeCount").value(0));
		mvc.perform(get("/api/collections/" + col + "/nodes/" + other + "/impact").with(as(owner)))
			.andExpect(jsonPath("$.data.descendantNodeCount").value(1));
		mvc.perform(delete("/api/collections/" + col + "/nodes/" + level2).with(as(owner)).with(csrf())).andExpect(status().isOk());
		// 분류를 지우면 담긴 연결만 사라지고 원 서비스는 남는다
		assertThat(jdbc.queryForObject("SELECT count(*) FROM collection_items WHERE collection_id = ?", Integer.class, col)).isEqualTo(2);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM services WHERE service_id = ?", Integer.class, s2)).isEqualTo(1);
		json(post("/api/collections/" + col + "/nodes"), owner, "{\"name\":\"\"}").andExpect(status().isBadRequest());
		assertThat(s1 + s2 + s3).isPositive();
	}

	@Test
	void nodeLimitIsFiftyPerCollection() throws Exception {
		User owner = createUser("col_nl_owner");
		flushAndClear();
		long col = create(owner, "분류 한도");
		em.flush();
		for (int i = 0; i < 50; i++) {
			jdbc.update("INSERT INTO collection_nodes (collection_id, name, position) VALUES (?, ?, ?)", col, "n" + i, i);
		}
		flushAndClear();
		json(post("/api/collections/" + col + "/nodes"), owner, "{\"name\":\"오십일\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COLLECTION_409_04"));
	}

	@Test
	void likesFollowTheOwnerRulesAndPopularOrderBreaksTiesByNewest() throws Exception {
		User owner = createUser("col_l_owner");
		User fan = createUser("col_l_fan");
		User fan2 = createUser("col_l_fan2");
		User member = createUser("col_l_member");
		long svc = createService(owner, "https://example.com/col-l").getId();
		flushAndClear();
		long team = createTeam(owner, "col_l_team");
		addTeamMember(team, member, "MEMBER");
		flushAndClear();
		long older = create(owner, "먼저");
		long newer = create(owner, "나중");
		long teamCol = createForTeam(owner, team, "팀 모음");
		for (long id : new long[] { older, newer, teamCol }) {
			addItem(owner, id, svc, null);
			publish(owner, id);
		}
		jdbc.update("UPDATE collections SET created_at = now() - interval '1 day' WHERE collection_id = ?", older);
		flushAndClear();

		mvc.perform(put("/api/collections/" + older + "/like").with(csrf())).andExpect(status().isUnauthorized());
		json(put("/api/collections/" + older + "/like"), owner, "{}").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("COLLECTION_403_03"));
		json(put("/api/collections/" + teamCol + "/like"), member, "{}").andExpect(status().isForbidden());
		json(put("/api/collections/" + teamCol + "/like"), owner, "{}").andExpect(status().isForbidden());
		json(put("/api/collections/" + older + "/like"), fan, "{}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.likeCount").value(1));
		json(put("/api/collections/" + older + "/like"), fan, "{}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.likeCount").value(1));
		json(put("/api/collections/" + newer + "/like"), fan, "{}").andExpect(status().isOk());
		mvc.perform(get("/api/collections/" + older).with(as(fan))).andExpect(jsonPath("$.data.liked").value(true))
			.andExpect(jsonPath("$.data.canLike").value(true));
		// 좋아요 수가 같으면 최신 등록순
		mvc.perform(get("/api/collections").param("sort", "POPULAR"))
			.andExpect(jsonPath("$.data.items[*].title", contains("나중", "먼저", "팀 모음")));
		json(put("/api/collections/" + older + "/like"), fan2, "{}").andExpect(status().isOk());
		mvc.perform(get("/api/collections").param("sort", "POPULAR"))
			.andExpect(jsonPath("$.data.items[*].title", contains("먼저", "나중", "팀 모음")));
		mvc.perform(get("/api/collections").param("sort", "LATEST"))
			.andExpect(jsonPath("$.data.items[*].title", contains("팀 모음", "나중", "먼저")));
		mvc.perform(delete("/api/collections/" + older + "/like").with(as(fan2)).with(csrf()))
			.andExpect(jsonPath("$.data.likeCount").value(1));
		mvc.perform(get("/api/collections").param("sort", "BOGUS")).andExpect(status().isBadRequest());
	}

	@Test
	void operatorHiddenCollectionCannotBeRepublishedByTheAuthorAndIsHiddenFromEveryoneElse() throws Exception {
		User owner = createUser("col_m_owner");
		User reader = createUser("col_m_reader");
		long svc = createService(owner, "https://example.com/col-m").getId();
		flushAndClear();
		long col = create(owner, "제재 확인");
		addItem(owner, col, svc, null);
		publish(owner, col);
		jdbc.update("UPDATE collections SET moderation_status = 'TEMP_HIDDEN' WHERE collection_id = ?", col);
		flushAndClear();

		mvc.perform(get("/api/collections")).andExpect(jsonPath("$.data.total").value(0));
		mvc.perform(get("/api/collections/" + col)).andExpect(status().isNotFound());
		mvc.perform(get("/api/collections/" + col).with(as(reader))).andExpect(status().isNotFound());
		mvc.perform(get("/api/collections/" + col).with(as(owner))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.moderation").value("TEMP_HIDDEN")).andExpect(jsonPath("$.data.manage.canEditVisibility").value(false));
		mvc.perform(get("/api/services/" + svc + "/collections")).andExpect(jsonPath("$.data.total").value(0));
		json(put("/api/collections/" + col + "/visibility"), owner, "{\"visibility\":\"PRIVATE\"}").andExpect(status().isOk());
		json(put("/api/collections/" + col + "/visibility"), owner, "{\"visibility\":\"PUBLIC\"}").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("COLLECTION_403_02"));
		// 운영진이 복구하면 정상으로 돌아간다(원 서비스에는 영향이 없다)
		jdbc.update("UPDATE collections SET moderation_status = 'NORMAL' WHERE collection_id = ?", col);
		flushAndClear();
		publish(owner, col);
		mvc.perform(get("/api/collections/" + col)).andExpect(status().isOk());
	}

	@Test
	void fourDistinctReportsHideACollectionAndNotifyItsOwner() throws Exception {
		User owner = createUser("col_r_owner");
		long svc = createService(owner, "https://example.com/col-r").getId();
		flushAndClear();
		long col = create(owner, "신고 확인");
		addItem(owner, col, svc, null);
		publish(owner, col);
		String body = "{\"targetType\":\"COLLECTION\",\"targetId\":\"" + col + "\",\"reason\":\"SPAM_ADVERTISING\"}";
		for (int i = 0; i < 4; i++) {
			User reporter = createUser("col_r_user_" + i);
			flushAndClear();
			json(post("/api/reports"), reporter, body).andExpect(status().isCreated());
		}
		assertThat(jdbc.queryForObject("SELECT moderation_status FROM collections WHERE collection_id = ?", String.class, col))
			.isEqualTo("TEMP_HIDDEN");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE recipient_id = ?::uuid AND notification_type = 'COLLECTION_HIDDEN'",
				Integer.class, owner.getId().toString())).isEqualTo(1);
		// 컬렉션 제재는 원 서비스에 전파하지 않는다
		assertThat(jdbc.queryForObject("SELECT visibility_status FROM services WHERE service_id = ?", String.class, svc))
			.isEqualTo("PUBLIC");
	}

}
