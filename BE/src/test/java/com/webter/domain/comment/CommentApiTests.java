package com.webter.domain.comment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class CommentApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void rootWithRepliesLeavesOnlyTombstoneAndLastReplyRemovesIt() throws Exception {
		var owner = createUser("cm_owner");
		var member = createUser("cm_writer");
		long sid = createService(owner, "https://example.com/cm-thread").getId();
		String url = "/api/services/" + sid + "/comments";
		String root = write(url, member, "{\"text\":\"원댓글\"}");
		String first = write(url, owner, "{\"text\":\"첫 답글\",\"parentId\":\"" + root + "\"}");
		String second = write(url, member, "{\"text\":\"둘째 답글\",\"parentId\":\"" + root + "\"}");
		mvc.perform(post(url).with(as(member)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"text\":\"대댓글\",\"parentId\":\"" + first + "\"}")).andExpect(status().isConflict());
		mvc.perform(delete(url + "/" + root).with(as(owner)).with(csrf())).andExpect(status().isForbidden());
		mvc.perform(delete(url + "/" + root).with(as(member)).with(csrf())).andExpect(status().isOk());
		mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].deleted").value(true))
			.andExpect(jsonPath("$.data.items[0].text").value("")).andExpect(jsonPath("$.data.items[0].a").doesNotExist())
			.andExpect(jsonPath("$.data.items[0].replyCount").value(2));
		mvc.perform(post(url).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"text\":\"삭제 댓글에 답글\",\"parentId\":\"" + root + "\"}")).andExpect(status().isConflict());

		String page = mvc.perform(get(url).param("parentId", root).param("limit", "1")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[0].id").value(first)).andReturn().getResponse().getContentAsString();
		String cursor = JsonPath.read(page, "$.data.nextCursor");
		mvc.perform(get(url).param("parentId", root).param("cursor", cursor)).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[0].id").value(second));
		mvc.perform(get(url).param("cursor", cursor)).andExpect(status().isBadRequest());
		mvc.perform(delete(url + "/" + first).with(as(owner)).with(csrf())).andExpect(status().isOk());
		mvc.perform(delete(url + "/" + second).with(as(member)).with(csrf())).andExpect(status().isOk());
		em.flush();
		assertThat(jdbc.queryForObject("select count(*) from service_comments where service_id = ?", Long.class, sid)).isZero();
		mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());
	}

	@Test
	void commentValidationCountsUnicodeAndDoesNotExposeAnonymousMember() throws Exception {
		var owner = createUser("cm_owner");
		var member = createUser("cm_writer");
		long sid = createService(owner, "https://example.com/cm-validation").getId();
		String url = "/api/services/" + sid + "/comments";
		String other = "/api/services/" + createService(owner, "https://example.com/cm-other").getId() + "/comments";
		mvc.perform(post(url).with(as(member)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"text\":\"익명\",\"anon\":true}")).andExpect(status().isForbidden());
		jdbc.update("update services set allow_anonymous_comments = true where service_id = ?", sid);
		em.clear();
		mvc.perform(post(url).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"text\":\"익명\",\"anon\":true}")).andExpect(status().isForbidden());
		for (String bad : new String[] {"   ", "www.example.com", "[링크](/target)", "😀".repeat(501)}) {
			mvc.perform(post(url).with(as(member)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"" + bad + "\"}")).andExpect(status().isBadRequest());
		}
		String root = write(url, member, "{\"text\":\"" + "😀".repeat(500) + "\",\"anon\":true}");
		mvc.perform(post(other).with(as(member)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"text\":\"다른 서비스\",\"parentId\":\"" + root + "\"}")).andExpect(status().isNotFound());
		mvc.perform(patch(url + "/" + root).with(as(member)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"text\":\"수정\",\"anon\":false}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.edited").value(true))
			.andExpect(jsonPath("$.data.a.anonymous").value(true))
			.andExpect(jsonPath("$.data.mine").value(true))
			.andExpect(jsonPath("$.data.a.uid").doesNotExist());
		mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].a.uid").doesNotExist())
			.andExpect(jsonPath("$.data.items[0].mine").value(false));
		mvc.perform(delete(url + "/" + root).with(as(member)).with(csrf())).andExpect(status().isOk());
		mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());
	}

	@Test
	void reactionsCountPerMemberAndRecommendedSortRanksTheWholeServiceNotJustTheFirstPage() throws Exception {
		var owner = createUser("cm_r_owner");
		var writer = createUser("cm_r_writer");
		var fans = new User[] { createUser("cm_r_fan1"), createUser("cm_r_fan2"), createUser("cm_r_fan3") };
		long sid = createService(owner, "https://example.com/cm-react").getId();
		String url = "/api/services/" + sid + "/comments";
		String[] c = new String[5];
		for (int i = 0; i < c.length; i++) {
			c[i] = write(url, writer, "{\"text\":\"댓글 " + i + "\"}");
		}
		// c2에 3명, c1·c0에 1명씩. 같은 수면 최신 작성순
		for (User fan : fans) {
			react(url, c[2], fan).andExpect(status().isOk());
		}
		react(url, c[1], fans[0]).andExpect(status().isOk());
		react(url, c[0], fans[0]).andExpect(status().isOk());
		// 같은 회원이 다시 눌러도 한 번만 센다
		react(url, c[2], fans[0]).andExpect(status().isOk()).andExpect(jsonPath("$.data.reactionCount").value(3))
			.andExpect(jsonPath("$.data.reacted").value(true));

		java.util.List<String> order = new java.util.ArrayList<>();
		String cursor = null;
		do {
			var req = get(url).param("sort", "RECOMMENDED").param("limit", "2");
			if (cursor != null) {
				req.param("cursor", cursor);
			}
			String body = mvc.perform(req).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
			order.addAll(JsonPath.read(body, "$.data.items[*].id"));
			cursor = JsonPath.read(body, "$.data.nextCursor");
		}
		while (cursor != null);
		assertThat(order).containsExactly(c[2], c[1], c[0], c[4], c[3]);
		// 정렬이 다른 커서는 쓸 수 없다
		String first = mvc.perform(get(url).param("sort", "RECOMMENDED").param("limit", "1")).andReturn().getResponse()
			.getContentAsString();
		mvc.perform(get(url).param("sort", "LATEST").param("cursor", (String) JsonPath.read(first, "$.data.nextCursor")))
			.andExpect(status().isBadRequest());
		mvc.perform(get(url).param("sort", "LATEST")).andExpect(jsonPath("$.data.items[0].id").value(c[4]));

		// 조회자별 상태: 추천한 회원은 reacted, 작성자는 본인 댓글에 canReact=false
		mvc.perform(get(url).param("sort", "RECOMMENDED").with(as(fans[1]))).andExpect(jsonPath("$.data.items[0].reacted").value(true))
			.andExpect(jsonPath("$.data.items[0].canReact").value(true)).andExpect(jsonPath("$.data.items[1].reacted").value(false));
		mvc.perform(get(url).with(as(writer))).andExpect(jsonPath("$.data.items[0].canReact").value(false));
		mvc.perform(get(url)).andExpect(jsonPath("$.data.items[0].canReact").value(false));

		// 취소는 여러 번 해도 같고, 본인 댓글과 비회원은 누를 수 없다
		unreact(url, c[2], fans[0]).andExpect(status().isOk()).andExpect(jsonPath("$.data.reactionCount").value(2))
			.andExpect(jsonPath("$.data.reacted").value(false));
		unreact(url, c[2], fans[0]).andExpect(status().isOk()).andExpect(jsonPath("$.data.reactionCount").value(2));
		react(url, c[2], writer).andExpect(status().isForbidden());
		mvc.perform(put(url + "/" + c[2] + "/reaction").with(csrf())).andExpect(status().isUnauthorized());
	}

	@Test
	void repliesCannotBeReactedToAndTombstonesCannotAndDeletedCommentsLoseTheirCount() throws Exception {
		var owner = createUser("cm_t_owner");
		var writer = createUser("cm_t_writer");
		var fan = createUser("cm_t_fan");
		long sid = createService(owner, "https://example.com/cm-react2").getId();
		String url = "/api/services/" + sid + "/comments";
		String root = write(url, writer, "{\"text\":\"원댓글\"}");
		String reply = write(url, owner, "{\"text\":\"답글\",\"parentId\":\"" + root + "\"}");
		// 추천은 댓글에만 있다. 답글에는 누를 수 없고 답글 목록의 canReact도 false다
		react(url, reply, fan).andExpect(status().isForbidden());
		mvc.perform(get(url).param("parentId", root).with(as(fan))).andExpect(jsonPath("$.data.items[0].reacted").value(false))
			.andExpect(jsonPath("$.data.items[0].canReact").value(false))
			.andExpect(jsonPath("$.data.items[0].reactionCount").value(0));
		react(url, root, fan).andExpect(status().isOk());
		// 답글이 있어 삭제 표시만 남은 댓글은 추천을 열지 않고 추천 수도 보이지 않는다
		mvc.perform(delete(url + "/" + root).with(as(writer)).with(csrf())).andExpect(status().isOk());
		react(url, root, fan).andExpect(status().isNotFound());
		mvc.perform(get(url).with(as(fan))).andExpect(jsonPath("$.data.items[0].deleted").value(true))
			.andExpect(jsonPath("$.data.items[0].reactionCount").value(0)).andExpect(jsonPath("$.data.items[0].canReact").value(false));
	}

	@Test
	void singleCommentOrReplyIsReadableOutsideThePageAndTellsItsParent() throws Exception {
		var owner = createUser("cm_one_owner");
		var writer = createUser("cm_one_writer");
		long sid = createService(owner, "https://example.com/cm-one").getId();
		String url = "/api/services/" + sid + "/comments";
		String root = write(url, writer, "{\"text\":\"원댓글\"}");
		String reply = write(url, owner, "{\"text\":\"답글\",\"parentId\":\"" + root + "\"}");
		mvc.perform(get(url + "/" + reply)).andExpect(status().isOk()).andExpect(jsonPath("$.data.parent").value(root))
			.andExpect(jsonPath("$.data.text").value("답글"));
		mvc.perform(get(url + "/" + root).with(as(writer))).andExpect(jsonPath("$.data.mine").value(true))
			.andExpect(jsonPath("$.data.replyCount").value(1));
		// 답글이 있어 자리만 남은 댓글은 보이고, 답글이 모두 사라지면 보이지 않는다
		mvc.perform(delete(url + "/" + root).with(as(writer)).with(csrf())).andExpect(status().isOk());
		mvc.perform(get(url + "/" + root)).andExpect(status().isOk()).andExpect(jsonPath("$.data.deleted").value(true));
		mvc.perform(delete(url + "/" + reply).with(as(owner)).with(csrf())).andExpect(status().isOk());
		em.flush();
		mvc.perform(get(url + "/" + root)).andExpect(status().isNotFound());
		mvc.perform(get(url + "/" + reply)).andExpect(status().isNotFound());
	}

	private org.springframework.test.web.servlet.ResultActions react(String url, String id, User who) throws Exception {
		return mvc.perform(put(url + "/" + id + "/reaction").with(as(who)).with(csrf()));
	}

	private org.springframework.test.web.servlet.ResultActions unreact(String url, String id, User who) throws Exception {
		return mvc.perform(delete(url + "/" + id + "/reaction").with(as(who)).with(csrf()));
	}

	private String write(String url, User member, String body) throws Exception {
		String response = mvc.perform(post(url).with(as(member)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return JsonPath.read(response, "$.data.id");
	}

	private static RequestPostProcessor as(User user) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()),
			null, AuthorityUtils.createAuthorityList("ROLE_USER")));
	}

}
