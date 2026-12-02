package com.webter.domain.user;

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

// 회원 공개 아이디: 소문자 저장·중복, 변경 이력, 14일 안 2회 제한과 남은 횟수 응답. 각 테스트는 롤백된다.
class UsernamePolicyApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbc;

	RequestPostProcessor as(User user) {
		return authentication(AuthApiTests.auth(new SessionPrincipal.Member(user.getId()), "ROLE_USER"));
	}

	ResultActions rename(User user, String username) throws Exception {
		return mockMvc.perform(put("/api/users/me").with(as(user)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(MemberApiTests.profile(username, "닉네임", "\"\"", "[]", "[]")));
	}

	List<String> history(User user) {
		return jdbc.queryForList(
				"SELECT old_username || '>' || new_username FROM username_changes WHERE user_id = ?::uuid ORDER BY change_id",
				String.class, user.getId().toString());
	}

	void backdateHistory(User user, int days) {
		jdbc.update("UPDATE username_changes SET changed_at = changed_at - make_interval(days => ?) WHERE user_id = ?::uuid",
				days, user.getId().toString());
		// 같은 트랜잭션의 영속성 컨텍스트가 이전 시각을 들고 있지 않게 비운다
		flushAndClear();
	}

	@Test
	void usernameIsStoredLowerCasedAndMemberResponseShowsFullAllowance() throws Exception {
		User user = createUser("before_id");
		flushAndClear();

		rename(user, "Mixed.Case_9").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.username").value("mixed.case_9"))
			.andExpect(jsonPath("$.data.usernameChange.remaining").value(1))
			.andExpect(jsonPath("$.data.usernameChange.nextChangeAt").doesNotExist());
		assertThat(jdbc.queryForObject("SELECT username FROM users WHERE user_id = ?::uuid", String.class,
				user.getId().toString())).isEqualTo("mixed.case_9");
		assertThat(history(user)).containsExactly("before_id>mixed.case_9");
	}

	@Test
	void sessionShowsRemainingChangesForAMemberWithoutHistory() throws Exception {
		User user = createUser("fresh_member");
		flushAndClear();

		mockMvc.perform(get("/api/auth/session").with(as(user)))
			.andExpect(jsonPath("$.data.member.usernameChange.remaining").value(2))
			.andExpect(jsonPath("$.data.member.usernameChange.nextChangeAt").doesNotExist());
	}

	@Test
	void duplicateIsDecidedOnLowerCase() throws Exception {
		User taken = createUser("taken_name");
		User user = createUser("someone_else");
		flushAndClear();

		rename(user, "TAKEN_Name").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("USER_409_01"));
		assertThat(history(user)).isEmpty();
		assertThat(taken.getUsername()).isEqualTo("taken_name");
	}

	@Test
	void sameNameOrOnlyCaseChangeIsNotAChange() throws Exception {
		User user = createUser("keep_name");
		flushAndClear();

		rename(user, "keep_name").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.usernameChange.remaining").value(2));
		rename(user, "KEEP_NAME").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.username").value("keep_name"))
			.andExpect(jsonPath("$.data.usernameChange.remaining").value(2));
		assertThat(history(user)).isEmpty();
	}

	@Test
	void thirdChangeInsideFourteenDaysIsRejectedWithNextAvailableTime() throws Exception {
		User user = createUser("limit_one");
		flushAndClear();

		rename(user, "limit_two").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.usernameChange.remaining").value(1));
		backdateHistory(user, 3);
		rename(user, "limit_three").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.usernameChange.remaining").value(0))
			.andExpect(jsonPath("$.data.usernameChange.nextChangeAt").isNotEmpty());
		Instant oldest = jdbc.queryForObject(
				"SELECT min(changed_at) FROM username_changes WHERE user_id = ?::uuid", java.sql.Timestamp.class,
				user.getId().toString()).toInstant();

		var rejected = rename(user, "limit_four").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("USER_400_06"))
			.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		assertThat(rejected).contains("이후에 다시 바꿀 수 있습니다");
		assertThat(jdbc.queryForObject("SELECT username FROM users WHERE user_id = ?::uuid", String.class,
				user.getId().toString())).isEqualTo("limit_three");
		assertThat(history(user)).hasSize(2);

		// nextChangeAt은 가장 오래된 변경 시각 + 14일이다
		mockMvc.perform(get("/api/auth/session").with(as(user)))
			.andExpect(jsonPath("$.data.member.usernameChange.remaining").value(0))
			.andExpect(jsonPath("$.data.member.usernameChange.nextChangeAt").value(
					org.hamcrest.Matchers.startsWith(oldest.plus(14, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
						.toString().substring(0, 16))));
	}

	@Test
	void changeIsAllowedAgainAfterFourteenDays() throws Exception {
		User user = createUser("again_one");
		flushAndClear();

		rename(user, "again_two").andExpect(status().isOk());
		rename(user, "again_three").andExpect(status().isOk());
		rename(user, "again_four").andExpect(status().isBadRequest());
		backdateHistory(user, 15);

		rename(user, "again_four").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.username").value("again_four"))
			.andExpect(jsonPath("$.data.usernameChange.remaining").value(1));
		assertThat(history(user)).containsExactly("again_one>again_two", "again_two>again_three",
				"again_three>again_four");
	}

	@Test
	void onlyTheOldestChangeLeavingTheWindowFreesOneSlot() throws Exception {
		User user = createUser("slot_one");
		flushAndClear();
		rename(user, "slot_two").andExpect(status().isOk());
		rename(user, "slot_three").andExpect(status().isOk());
		jdbc.update("UPDATE username_changes SET changed_at = now() - interval '15 days' WHERE change_id = "
				+ "(SELECT min(change_id) FROM username_changes WHERE user_id = ?::uuid)", user.getId().toString());
		flushAndClear();

		mockMvc.perform(get("/api/auth/session").with(as(user)))
			.andExpect(jsonPath("$.data.member.usernameChange.remaining").value(1));
	}

	@Test
	void invalidFormatsAreRejectedBeforeAnyChange() throws Exception {
		User user = createUser("format_ok");
		flushAndClear();

		for (String bad : List.of("ab", ".starts", "ends.", "dou..ble", "has space", "a-b", "___", "한글한글", "a".repeat(31))) {
			rename(user, bad).andExpect(status().isBadRequest());
		}
		assertThat(history(user)).isEmpty();
	}

	@Test
	void databaseRejectsUpperCaseUsernames() {
		User user = createUser("db_lower");
		flushAndClear();
		org.assertj.core.api.Assertions
			.assertThatThrownBy(() -> jdbc.update("UPDATE users SET username = 'DB_Upper' WHERE user_id = ?::uuid",
					user.getId().toString()))
			.isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
	}

}
