package com.webter.domain.savedfolder;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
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

// P1-5 개인 저장 폴더·폴더→모음터 복사. 각 테스트는 롤백된다.
class SavedFolderApiTests extends DomainFixtureTest {

	static final String F = "/api/users/me/folders";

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

	long folder(User user, Long parent, String name) throws Exception {
		flushAndClear();
		String res = json(post(F), user, "{" + (parent == null ? "" : "\"parentId\":" + parent + ",") + "\"name\":\"" + name + "\"}")
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		flushAndClear();
		return Long.parseLong(JsonPath.read(res, "$.data.id"));
	}

	void save(User user, long service) throws Exception {
		mvc.perform(put("/api/services/" + service + "/reactions/SAVE").with(as(user)).with(csrf())).andExpect(status().isOk());
		flushAndClear();
	}

	void unsave(User user, long service) throws Exception {
		mvc.perform(delete("/api/services/" + service + "/reactions/SAVE").with(as(user)).with(csrf())).andExpect(status().isOk());
		flushAndClear();
	}

	void link(User user, long folder, long service) throws Exception {
		json(post(F + "/" + folder + "/items"), user, "{\"serviceId\":" + service + "}").andExpect(status().isCreated());
		flushAndClear();
	}

	long service(User maker, String n) {
		long id = createService(maker, "https://example.com/pf-" + n).getId();
		flushAndClear();
		return id;
	}

	@Test
	void requiresLogin() throws Exception {
		mvc.perform(get(F)).andExpect(status().isUnauthorized());
		mvc.perform(post(F).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"a\"}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void folderRulesNameDepthDuplicateCycleAndOwnership() throws Exception {
		User me = createUser("pf_me");
		User other = createUser("pf_other");
		flushAndClear();
		long a = folder(me, null, "개발 도구");
		long b = folder(me, a, "에디터");
		long c = folder(me, b, "확장");

		// 4단계 불가, 이름 30자 초과·공백·같은 상위 중복 불가(대소문자 무시), 다른 상위의 같은 이름은 가능
		json(post(F), me, "{\"parentId\":" + c + ",\"name\":\"넷째\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("FOLDER_400_02"));
		json(post(F), me, "{\"name\":\"" + "가".repeat(31) + "\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("FOLDER_400_01"));
		json(post(F), me, "{\"name\":\"   \"}").andExpect(status().isBadRequest());
		json(post(F), me, "{\"name\":\"" + "가".repeat(30) + "\"}").andExpect(status().isCreated());
		json(post(F), me, "{\"name\":\"개발 도구\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FOLDER_409_02"));
		folder(me, a, "기타");
		folder(me, b, "기타");
		json(post(F), me, "{\"parentId\":" + a + ",\"name\":\"기타\"}").andExpect(status().isConflict());

		// 이름 변경 중복, 자기·하위로 이동(순환), 깊이 초과 이동
		json(put(F + "/" + b), me, "{\"name\":\"기타\"}").andExpect(status().isConflict());
		json(post(F + "/" + a + "/move"), me, "{\"parentId\":" + a + ",\"index\":0}").andExpect(status().isBadRequest());
		json(post(F + "/" + a + "/move"), me, "{\"parentId\":" + c + ",\"index\":0}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("FOLDER_400_02"));
		long top = folder(me, null, "최상위 둘");
		// a(3단계 높이)를 top 아래로 옮기면 4단계가 되어 거부
		json(post(F + "/" + a + "/move"), me, "{\"parentId\":" + top + ",\"index\":0}").andExpect(status().isBadRequest());
		// c를 최상위로 올리면 깊이가 갱신된다
		json(post(F + "/" + c + "/move"), me, "{\"index\":0}").andExpect(status().isOk());
		flushAndClear();
		json(post(F), me, "{\"parentId\":" + c + ",\"name\":\"아래\"}").andExpect(status().isCreated());

		// 남의 폴더는 없는 것으로 본다
		json(put(F + "/" + a), other, "{\"name\":\"탈취\"}").andExpect(status().isNotFound());
		json(post(F), other, "{\"parentId\":" + a + ",\"name\":\"끼어들기\"}").andExpect(status().isNotFound());
		mvc.perform(delete(F + "/" + a).with(as(other)).with(csrf())).andExpect(status().isNotFound());
		mvc.perform(get(F).with(as(other))).andExpect(status().isOk()).andExpect(jsonPath("$.data.folderCount").value(0));
	}

	@Test
	void reorderSiblingsAndSystemListsAllAndUnclassified() throws Exception {
		User me = createUser("pf_order");
		User maker = createUser("pf_order_maker");
		long s1 = service(maker, "o1");
		long s2 = service(maker, "o2");
		long s3 = service(maker, "o3");
		save(me, s1);
		save(me, s2);
		save(me, s3);
		long a = folder(me, null, "A");
		long b = folder(me, null, "B");
		json(post(F + "/" + b + "/move"), me, "{\"index\":0}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.folders[0].name").value("B")).andExpect(jsonPath("$.data.folders[1].name").value("A"));

		link(me, a, s1);
		link(me, a, s2);
		mvc.perform(get(F).with(as(me))).andExpect(jsonPath("$.data.totalSaved").value(3))
			.andExpect(jsonPath("$.data.unclassified").value(1)).andExpect(jsonPath("$.data.folderLimit").value(100));
		mvc.perform(get(F + "/items").param("scope", "UNCLASSIFIED").with(as(me))).andExpect(jsonPath("$.data", hasSize(1)))
			.andExpect(jsonPath("$.data[0].serviceId").value(String.valueOf(s3)));
		mvc.perform(get(F + "/items").param("scope", "ALL").param("sort", "OLDEST").with(as(me))).andExpect(jsonPath("$.data", hasSize(3)))
			.andExpect(jsonPath("$.data[0].serviceId").value(String.valueOf(s1)));
		mvc.perform(get(F + "/items").param("scope", "ALL").param("sort", "LATEST").with(as(me)))
			.andExpect(jsonPath("$.data[0].serviceId").value(String.valueOf(s3)));
		// 폴더 안 직접 순서 변경
		json(post(F + "/" + a + "/items/" + s2 + "/move"), me, "{\"index\":0}").andExpect(status().isOk());
		mvc.perform(get(F + "/items").param("scope", "FOLDER").param("folderId", String.valueOf(a)).with(as(me)))
			.andExpect(jsonPath("$.data[*].serviceId", contains(String.valueOf(s2), String.valueOf(s1))));
		mvc.perform(get(F + "/items").param("scope", "BAD").with(as(me))).andExpect(status().isBadRequest());
	}

	@Test
	void sameServiceInManyFoldersOnceInOneUnsaveClearsAllAndFolderDeleteKeepsSave() throws Exception {
		User me = createUser("pf_multi");
		User maker = createUser("pf_multi_maker");
		long svc = service(maker, "m1");
		long a = folder(me, null, "A");
		long b = folder(me, null, "B");
		long child = folder(me, a, "A-1");

		// 저장하지 않은 서비스는 담을 수 없다
		json(post(F + "/" + a + "/items"), me, "{\"serviceId\":" + svc + "}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("FOLDER_409_04"));
		save(me, svc);
		link(me, a, svc);
		link(me, b, svc);
		link(me, child, svc);
		json(post(F + "/" + a + "/items"), me, "{\"serviceId\":" + svc + "}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("FOLDER_409_03"));
		// 저장 관계는 한 행이라 폴더 수와 무관하다
		org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
				"select count(*) from service_reactions where user_id = ? and reaction_type = 'SAVE'", Long.class, me.getId())).isEqualTo(1);
		mvc.perform(get(F + "/items").with(as(me))).andExpect(jsonPath("$.data", hasSize(1)))
			.andExpect(jsonPath("$.data[0].folderIds", containsInAnyOrder(String.valueOf(a), String.valueOf(b), String.valueOf(child))));

		// 폴더 삭제: 하위와 연결은 지워지고 원본 저장은 남는다
		mvc.perform(get(F + "/" + a + "/impact").with(as(me))).andExpect(jsonPath("$.data.descendantFolderCount").value(1))
			.andExpect(jsonPath("$.data.serviceLinkCount").value(2));
		mvc.perform(delete(F + "/" + a).with(as(me)).with(csrf())).andExpect(status().isOk());
		flushAndClear();
		mvc.perform(get(F).with(as(me))).andExpect(jsonPath("$.data.folderCount").value(1))
			.andExpect(jsonPath("$.data.totalSaved").value(1));
		mvc.perform(get(F + "/items").with(as(me))).andExpect(jsonPath("$.data[0].folderIds", contains(String.valueOf(b))));

		// assign로 폴더 지정을 한 번에 바꾼다(빈 목록이면 미분류)
		json(put(F + "/services/" + svc), me, "{\"folderIds\":[]}").andExpect(status().isOk());
		mvc.perform(get(F).with(as(me))).andExpect(jsonPath("$.data.unclassified").value(1));
		json(put(F + "/services/" + svc), me, "{\"folderIds\":[" + b + "," + b + "]}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data", hasSize(1)));

		// 저장 해제하면 모든 폴더 연결이 사라진다
		unsave(me, svc);
		org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("select count(*) from saved_folder_items", Long.class)).isZero();
		mvc.perform(get(F).with(as(me))).andExpect(jsonPath("$.data.totalSaved").value(0))
			.andExpect(jsonPath("$.data.folders[0].serviceCount").value(0));
	}

	@Test
	void hundredFolderLimitIsEnforced() throws Exception {
		User me = createUser("pf_limit");
		flushAndClear();
		for (int i = 0; i < 99; i++) {
			jdbc.update("insert into saved_folders (user_id, name, position) values (?, ?, ?)", me.getId(), "f" + i, i);
		}
		folder(me, null, "백번째");
		json(post(F), me, "{\"name\":\"백한번째\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FOLDER_409_01"));
		// 하위 폴더도 합산, 삭제하면 다시 만들 수 있다
		long first = jdbc.queryForObject("select min(folder_id) from saved_folders where user_id = ?", Long.class, me.getId());
		json(post(F), me, "{\"parentId\":" + first + ",\"name\":\"하위\"}").andExpect(status().isConflict());
		mvc.perform(delete(F + "/" + first).with(as(me)).with(csrf())).andExpect(status().isOk());
		json(post(F), me, "{\"name\":\"다시\"}").andExpect(status().isCreated());
	}

	@Test
	void databaseConstraintsBackTheRules() {
		User me = createUser("pf_db");
		flushAndClear();
		jdbc.update("insert into saved_folders (user_id, name) values (?, 'x')", me.getId());
		org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DuplicateKeyException.class,
				() -> jdbc.update("insert into saved_folders (user_id, name) values (?, 'X')", me.getId()));
	}

	@Test
	void copyKeepsStructureOrderFirstPositionAndExcludesPrivateButKeepsPausedPublic() throws Exception {
		User me = createUser("pf_copy");
		User maker = createUser("pf_copy_maker");
		long s1 = service(maker, "c1");
		long s2 = service(maker, "c2");
		long s3 = service(maker, "c3");
		long paused = service(maker, "c4");
		long hidden = service(maker, "c5");
		for (long s : new long[] { s1, s2, s3, paused, hidden }) {
			save(me, s);
		}
		long root = folder(me, null, "루트");
		long sub1 = folder(me, root, "하위1");
		long sub2 = folder(me, root, "하위2");
		long deep = folder(me, sub1, "깊은");
		link(me, root, s1);
		link(me, sub1, s2);
		link(me, sub1, s1); // 루트에 이미 있어 처음 위치(루트)에만 남는다
		link(me, sub1, hidden);
		link(me, sub2, paused);
		link(me, deep, s3);
		link(me, deep, s2); // 하위1에 이미 있다
		jdbc.update("update services set availability_status = 'UNAVAILABLE', unavailable_reason = '점검' where service_id = ?", paused);
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", hidden);
		flushAndClear();

		mvc.perform(get(F + "/" + root + "/copy-preview").with(as(me))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.includedServiceCount").value(4)).andExpect(jsonPath("$.data.excludedPrivateCount").value(1))
			.andExpect(jsonPath("$.data.duplicateCount").value(2)).andExpect(jsonPath("$.data.nodeCount").value(3))
			.andExpect(jsonPath("$.data.depth").value(3)).andExpect(jsonPath("$.data.canCopy").value(true));

		String res = json(post(F + "/" + root + "/copy-to-collection"), me,
				"{\"title\":\"복사본\",\"summary\":\"요약\",\"visibility\":\"PUBLIC\"}")
			.andExpect(status().isCreated()).andExpect(jsonPath("$.data.collection.visibility").value("PUBLIC"))
			.andExpect(jsonPath("$.data.collection.owner.username").value("pf_copy"))
			.andExpect(jsonPath("$.data.collection.tree.items[0].service.name").value("테스트 서비스"))
			.andExpect(jsonPath("$.data.collection.tree.items", hasSize(1)))
			.andExpect(jsonPath("$.data.collection.tree.children[0].name").value("하위1"))
			.andExpect(jsonPath("$.data.collection.tree.children[0].items", hasSize(1)))
			.andExpect(jsonPath("$.data.collection.tree.children[0].children[0].name").value("깊은"))
			.andExpect(jsonPath("$.data.collection.tree.children[0].children[0].depth").value(3))
			.andExpect(jsonPath("$.data.collection.tree.children[0].children[0].items", hasSize(1)))
			.andExpect(jsonPath("$.data.collection.tree.children[1].name").value("하위2"))
			.andExpect(jsonPath("$.data.collection.tree.children[1].items[0].service.availability").value("UNAVAILABLE"))
			.andReturn().getResponse().getContentAsString();
		long collection = Long.parseLong(JsonPath.read(res, "$.data.collection.id"));
		flushAndClear();

		// 복사 후 원본 독립: 폴더·저장·연결은 그대로, 폴더를 바꿔도 모음터는 그대로
		mvc.perform(get(F).with(as(me))).andExpect(jsonPath("$.data.totalSaved").value(5)).andExpect(jsonPath("$.data.folderCount").value(4));
		mvc.perform(get(F + "/items").param("scope", "FOLDER").param("folderId", String.valueOf(sub1)).with(as(me)))
			.andExpect(jsonPath("$.data", hasSize(3)));
		mvc.perform(delete(F + "/" + root).with(as(me)).with(csrf())).andExpect(status().isOk());
		flushAndClear();
		mvc.perform(get("/api/collections/" + collection)).andExpect(status().isOk()).andExpect(jsonPath("$.data.serviceCount").value(4));
		mvc.perform(get("/api/users/me/collections").with(as(me))).andExpect(jsonPath("$.data.personalCount").value(1));
	}

	@Test
	void copyAllowsPrivateWithNoServicesButPublicNeedsOneAndOtherUsersCannotCopy() throws Exception {
		User me = createUser("pf_copy2");
		User other = createUser("pf_copy2_other");
		long empty = folder(me, null, "빈 폴더");
		json(post(F + "/" + empty + "/copy-to-collection"), me, "{\"title\":\"공개\",\"summary\":\"s\",\"visibility\":\"PUBLIC\"}")
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COLLECTION_400_02"));
		flushAndClear();
		mvc.perform(get("/api/users/me/collections").with(as(me))).andExpect(jsonPath("$.data.personalCount").value(0));
		json(post(F + "/" + empty + "/copy-to-collection"), me, "{\"title\":\"비공개\",\"summary\":\"s\",\"visibility\":\"PRIVATE\"}")
			.andExpect(status().isCreated()).andExpect(jsonPath("$.data.collection.visibility").value("PRIVATE"));
		json(post(F + "/" + empty + "/copy-to-collection"), other, "{\"title\":\"탈취\",\"summary\":\"s\",\"visibility\":\"PRIVATE\"}")
			.andExpect(status().isNotFound());
		mvc.perform(get(F + "/" + empty + "/copy-preview").with(as(other))).andExpect(status().isNotFound());
	}

	@Test
	void copyChecksCollectionLimitsBeforeCreatingAnything() throws Exception {
		User me = createUser("pf_copy3");
		long root = folder(me, null, "큰 폴더");
		// 하위 51개 = 분류 한도(50) 초과
		for (int i = 0; i < 51; i++) {
			jdbc.update("insert into saved_folders (user_id, parent_id, name, position, depth) values (?, ?, ?, ?, 2)", me.getId(), root,
					"n" + i, i);
		}
		flushAndClear();
		mvc.perform(get(F + "/" + root + "/copy-preview").with(as(me))).andExpect(jsonPath("$.data.canCopy").value(false))
			.andExpect(jsonPath("$.data.violations", hasItem("NODE_LIMIT")));
		json(post(F + "/" + root + "/copy-to-collection"), me, "{\"title\":\"t\",\"summary\":\"s\",\"visibility\":\"PRIVATE\"}")
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FOLDER_409_05"))
			.andExpect(jsonPath("$.data.violations", hasItem("NODE_LIMIT")));
		org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("select count(*) from collections", Long.class)).isZero();

		// 개인 모음터 5개를 채우면 한도 위반
		jdbc.update("delete from saved_folders where parent_id = ?", root);
		for (int i = 0; i < 5; i++) {
			jdbc.update("insert into collections (owner_user_id, title, summary) values (?, ?, 's')", me.getId(), "c" + i);
		}
		flushAndClear();
		mvc.perform(get(F + "/" + root + "/copy-preview").with(as(me))).andExpect(jsonPath("$.data.violations", contains("COLLECTION_LIMIT")));
		json(post(F + "/" + root + "/copy-to-collection"), me, "{\"title\":\"t\",\"summary\":\"s\",\"visibility\":\"PRIVATE\"}")
			.andExpect(status().isConflict());
		mvc.perform(get(F + "/" + root + "/copy-preview").with(as(me))).andExpect(jsonPath("$.data.violations", hasSize(1)));
		mvc.perform(get(F).with(as(me))).andExpect(jsonPath("$.data.folders", org.hamcrest.Matchers.not(empty())));
	}

}
