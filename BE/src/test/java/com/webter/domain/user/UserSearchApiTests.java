package com.webter.domain.user;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

class UserSearchApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void setUp() {
		member("qa_search", "바다", "작은 도구를 만들어요");
		member("qa_search_more", "바다", "");
		member("a_qa_search", "다른 이름", "");
	}

	void member(String username, String nickname, String bio) {
		userRepository.save(User.builder().username(username).nickname(nickname).bio(bio)
			.email("private@example.test").build());
		em.flush();
	}

	@Test
	void guestsCanSearchUsernameWithOrWithoutAtAndIgnoreCase() throws Exception {
		for (String q : new String[]{"qa_search", "@qa_search", "  @QA_SEARCH  "}) {
			mockMvc.perform(get("/api/users/search").param("q", q))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[*].username", contains("qa_search", "qa_search_more", "a_qa_search")))
				.andExpect(jsonPath("$.data.total").value(3))
				.andExpect(jsonPath("$.data.items[0].bio").value("작은 도구를 만들어요"))
				.andExpect(jsonPath("$.data.items[0].email").doesNotExist())
				.andExpect(jsonPath("$.data.items[0].role").doesNotExist());
		}
		mockMvc.perform(get("/api/users/me/saved")).andExpect(status().isUnauthorized());
	}

	@Test
	void nicknameSearchFindsMultipleMembersAndPartialMatches() throws Exception {
		mockMvc.perform(get("/api/users/search").param("q", "바다"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[*].username", contains("qa_search", "qa_search_more")));
		mockMvc.perform(get("/api/users/search").param("q", "른 이"))
			.andExpect(jsonPath("$.data.items[*].username", contains("a_qa_search")));
	}

	@Test
	void exactNicknamePrecedesPrefixUsernameAndPaginationIsStable() throws Exception {
		member("z_sea", "qa_search", "");
		mockMvc.perform(get("/api/users/search").param("q", "qa_search").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[*].username", contains("qa_search", "z_sea")))
			.andExpect(jsonPath("$.data.total").value(4));
		mockMvc.perform(get("/api/users/search").param("q", "qa_search").param("size", "2").param("page", "1"))
			.andExpect(jsonPath("$.data.items[*].username", contains("qa_search_more", "a_qa_search")))
			.andExpect(jsonPath("$.data.page").value(1));
		mockMvc.perform(get("/api/users/search").param("q", "qa_search").param("page", "10"))
			.andExpect(jsonPath("$.data.items", empty()));
	}

	@Test
	void hiddenSuspendedAndWithdrawnMembersAreNotDiscovered() throws Exception {
		jdbc.update("UPDATE users SET visibility_status = 'TEMP_HIDDEN' WHERE username = 'qa_search_more'");
		jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE username = 'a_qa_search'");
		member("qa_search_gone", "바다", "");
		jdbc.update("DELETE FROM users WHERE username = 'qa_search_gone'");
		em.clear();
		mockMvc.perform(get("/api/users/search").param("q", "qa_search"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[*].username", contains("qa_search")))
			.andExpect(jsonPath("$.data.total").value(1));
		mockMvc.perform(get("/api/users/search").param("q", "바다"))
			.andExpect(jsonPath("$.data.items", hasSize(1)));
	}

	@Test
	void sqlWildcardsAreTreatedAsLiteralText() throws Exception {
		member("qaxsearch", "별도 이름", "");
		mockMvc.perform(get("/api/users/search").param("q", "qa_search"))
			.andExpect(jsonPath("$.data.total").value(3));
		mockMvc.perform(get("/api/users/search").param("q", "%"))
			.andExpect(jsonPath("$.data.items", empty()));
		mockMvc.perform(get("/api/users/search").param("q", "' OR 1=1 --"))
			.andExpect(jsonPath("$.data.items", empty()));
	}

	@Test
	void blankSearchDoesNotListEveryoneAndInvalidPaginationIsRejected() throws Exception {
		for (String q : new String[]{"", " ", "@", " @ "}) {
			mockMvc.perform(get("/api/users/search").param("q", q))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items", empty()))
				.andExpect(jsonPath("$.data.total").value(0));
		}
		mockMvc.perform(get("/api/users/search").param("q", "x".repeat(101)))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/users/search").param("page", "-1")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/users/search").param("size", "0")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/users/search").param("size", "101")).andExpect(status().isBadRequest());
	}

	String owner(String q) throws Exception {
		return mockMvc.perform(get("/api/users/search/service-owner").param("q", q)).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
	}

	@Test
	void serviceOwnerPicksExactIdThenUniqueNicknameThenBestPartialRatio() throws Exception {
		// 아이디 완전 일치는 같은 닉네임 회원이 있어도 항상 먼저다(닉네임 중복으로 숨기지 않는다)
		member("z_sea", "qa_search", "");
		mockMvc.perform(get("/api/users/search/service-owner").param("q", "qa_search"))
			.andExpect(jsonPath("$.data.user.username").value("qa_search"));
		mockMvc.perform(get("/api/users/search/service-owner").param("q", "@QA_SEARCH_MORE"))
			.andExpect(jsonPath("$.data.user.username").value("qa_search_more"));
		// 닉네임 완전 일치: 한 명이면 그 회원, 여럿이면 임의로 고르지 않는다
		member("unique_nick", "유일한닉", "");
		mockMvc.perform(get("/api/users/search/service-owner").param("q", "유일한닉"))
			.andExpect(jsonPath("$.data.user.username").value("unique_nick"));
		mockMvc.perform(get("/api/users/search/service-owner").param("q", "바다"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.user").doesNotExist());
		// 부분 일치: 비율이 가장 높은 한 명. 최고 비율이 같으면 고르지 않는다
		member("tomato_pie", "토마토파이", "");
		member("tomato_pie_long_name", "긴이름", "");
		mockMvc.perform(get("/api/users/search/service-owner").param("q", "tomato"))
			.andExpect(jsonPath("$.data.user.username").value("tomato_pie"));
		member("sunny_a", "맑음a", "");
		member("sunny_b", "맑음b", "");
		mockMvc.perform(get("/api/users/search/service-owner").param("q", "맑"))
			.andExpect(jsonPath("$.data.user").doesNotExist());
		// 일치 회원이 없거나 검색어가 비면 없음
		mockMvc.perform(get("/api/users/search/service-owner").param("q", "없는회원이름"))
			.andExpect(jsonPath("$.data.user").doesNotExist());
		mockMvc.perform(get("/api/users/search/service-owner").param("q", "  "))
			.andExpect(jsonPath("$.data.user").doesNotExist());
	}
}
