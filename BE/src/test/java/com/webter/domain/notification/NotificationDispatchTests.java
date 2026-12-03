package com.webter.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.domain.user.entity.AccountStatus;
import com.webter.domain.user.entity.User;
import com.webter.global.exception.BusinessException;
import com.webter.global.security.SessionPrincipal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 공통 알림 구조(AUD-08): 수신 설정, 필수/선택 구분, 멱등, 대량 발송, 클릭 시 접근 검증을 확인한다. 각 테스트는 롤백된다.
class NotificationDispatchTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	NotificationDispatcher dispatcher;

	@Test
	void settingsListTheSevenOptionalTypesDefaultOnAndRejectRequiredOnes() throws Exception {
		User user = createUser("np_user");
		em.flush();
		mvc.perform(get("/api/notifications/settings").with(as(user)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.optional.length()").value(7))
			.andExpect(jsonPath("$.data.optional[?(@.enabled == false)]").isEmpty())
			.andExpect(jsonPath("$.data.required.length()").value(3));
		mvc.perform(put("/api/notifications/settings/COMMUNITY_LAUNCH").with(as(user)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
			.andExpect(status().isOk());
		mvc.perform(get("/api/notifications/settings").with(as(user)))
			.andExpect(jsonPath("$.data.optional[?(@.type == 'COMMUNITY_LAUNCH')].enabled").value(false))
			.andExpect(jsonPath("$.data.optional[?(@.type == 'NOTICE_GENERAL')].enabled").value(true));
		// 필수·기존·모르는 종류는 바꿀 수 없다
		for (String type : List.of("ACCOUNT_SECURITY", "INQUIRY_ANSWER", "OPERATION_NOTICE", "REVIEW_CREATED", "NOPE")) {
			mvc.perform(put("/api/notifications/settings/" + type).with(as(user)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
				.andExpect(status().isBadRequest());
		}
		// 다른 회원의 설정은 영향을 받지 않는다
		User other = createUser("np_other");
		em.flush();
		mvc.perform(get("/api/notifications/settings").with(as(other)))
			.andExpect(jsonPath("$.data.optional[?(@.enabled == false)]").isEmpty());
	}

	@Test
	void dispatchChecksTheLatestSettingEachTimeAndNeverBackfills() {
		User off = createUser("np_off");
		User on = createUser("np_on");
		em.flush();
		jdbc.update("insert into notification_preferences (user_id, notification_type, enabled) values (?, 'NOTICE_GENERAL', false)",
				off.getId());

		Event first = Event.of(NotificationType.NOTICE_GENERAL, "notice:1").target("NOTICE", 1L, "공지 제목");
		assertThat(dispatcher.dispatch(first, List.of(off.getId(), on.getId()))).isEqualTo(1);
		assertThat(count(off)).isZero();
		assertThat(count(on)).isEqualTo(1);

		// 다시 켜도 꺼 둔 동안 지나간 이벤트는 소급해서 보내지 않는다
		jdbc.update("update notification_preferences set enabled = true where user_id = ?", off.getId());
		assertThat(count(off)).isZero();
		// 새 이벤트부터 받는다
		dispatcher.dispatch(Event.of(NotificationType.NOTICE_GENERAL, "notice:2").target("NOTICE", 2L, "다음 공지"),
				List.of(off.getId()));
		assertThat(count(off)).isEqualTo(1);
		// 이미 받은 알림은 설정을 꺼도 남는다
		jdbc.update("update notification_preferences set enabled = false where user_id = ?", off.getId());
		assertThat(count(off)).isEqualTo(1);
	}

	@Test
	void sameEventRecipientAndTypeIsStoredOnceEvenWhenRetried() {
		User a = createUser("np_a");
		User b = createUser("np_b");
		em.flush();
		Event event = Event.of(NotificationType.POST_NEW_OPINION, "post:7:opinion:30").target("POST", 7L, "내 글");
		assertThat(dispatcher.dispatch(event, List.of(a.getId(), b.getId(), a.getId()))).isEqualTo(2);
		// 재시도(전부·일부)는 중복을 만들지 않는다
		assertThat(dispatcher.dispatch(event, List.of(a.getId(), b.getId()))).isZero();
		User c = createUser("np_c");
		em.flush();
		assertThat(dispatcher.dispatch(event, List.of(a.getId(), c.getId()))).isEqualTo(1);
		assertThat(count(a)).isEqualTo(1);
		// 다른 이벤트나 다른 종류는 별개다
		assertThat(dispatcher.dispatch(Event.of(NotificationType.POST_NEW_OPINION, "post:7:opinion:31"), a.getId())).isEqualTo(1);
		assertThat(dispatcher.dispatch(Event.of(NotificationType.SUGGESTION_STATUS, "post:7:opinion:30"), a.getId())).isEqualTo(1);
		// 행위자 본인에게는 보내지 않는다
		assertThat(dispatcher.dispatch(Event.of(NotificationType.NOTICE_GENERAL, "n:self").actor(a.getId()), a.getId())).isZero();
		// 잘못된 이벤트 키는 거절한다
		assertThatThrownBy(() -> dispatcher.dispatch(Event.of(NotificationType.NOTICE_GENERAL, " "), a.getId()))
			.isInstanceOf(BusinessException.class);
	}

	@Test
	void requiredNotificationsIgnoreSettingsAndReachSuspendedAccountsWhileOptionalOnesDoNot() {
		User suspended = createUser("np_susp");
		suspended.restrict(AccountStatus.SUSPENDED, "테스트");
		em.flush();
		// 필수 종류는 선택형 설정과 무관하게(설정 행이 있어도 끌 수 없는 종류) 제재 계정에도 간다
		assertThat(dispatcher.dispatch(Event.of(NotificationType.INQUIRY_ANSWER, "inq:1").target("INQUIRY", 1L, "답변"),
				suspended.getId())).isEqualTo(1);
		assertThat(dispatcher.dispatch(Event.of(NotificationType.OPERATION_NOTICE, "op:1"), suspended.getId())).isEqualTo(1);
		assertThat(dispatcher.dispatch(Event.of(NotificationType.ACCOUNT_SECURITY, "sec:1"), suspended.getId())).isEqualTo(1);
		// 선택형은 제재 계정에 보내지 않는다
		assertThat(dispatcher.dispatch(Event.of(NotificationType.NOTICE_GENERAL, "n:1"), suspended.getId())).isZero();
		assertThat(count(suspended)).isEqualTo(3);
	}

	@Test
	void largeRecipientListsAreSavedInChunksAndRetriesStayIdempotent() {
		List<User> users = new ArrayList<>();
		for (int i = 0; i < 1100; i++) {
			users.add(User.builder().username("bulk_" + i).nickname("n" + i).build());
		}
		userRepository.saveAll(users);
		em.flush();
		List<java.util.UUID> ids = users.stream().map(User::getId).toList();
		Event event = Event.of(NotificationType.COMMUNITY_LAUNCH, "launch:1").target("POST", 1L, "출시");
		assertThat(dispatcher.dispatch(event, ids)).isEqualTo(1100);
		assertThat(dispatcher.dispatch(event, ids)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from notifications where notification_type = 'COMMUNITY_LAUNCH'",
				Long.class)).isEqualTo(1100);
	}

	@Test
	void clickAccessIsCheckedAgainstTheLatestState() throws Exception {
		User maker = createUser("np_maker");
		User viewer = createUser("np_viewer");
		long sid = createService(maker, "https://np.example.test").getId();
		em.flush();
		dispatcher.dispatch(Event.of(NotificationType.FOLLOWED_MAKER_SERVICE, "service:" + sid).service(sid), viewer.getId());
		// 아직 구현 기능이 없는 선택형 종류는 접근 불가로 답한다, 필수 알림은 접근 가능이다
		dispatcher.dispatch(Event.of(NotificationType.POST_NEW_OPINION, "p:1").target("POST", 1L, "글"), viewer.getId());
		dispatcher.dispatch(Event.of(NotificationType.OPERATION_NOTICE, "o:1"), viewer.getId());
		em.clear();

		assertThat(accessible(viewer, "FOLLOWED_MAKER_SERVICE")).isTrue();
		assertThat(accessible(viewer, "POST_NEW_OPINION")).isFalse();
		assertThat(accessible(viewer, "OPERATION_NOTICE")).isTrue();
		// 서비스가 비공개로 바뀌면 같은 알림도 접근할 수 없다
		jdbc.update("update services set visibility_status = 'TEMP_HIDDEN' where service_id = ?", sid);
		assertThat(accessible(viewer, "FOLLOWED_MAKER_SERVICE")).isFalse();
		// 남의 알림은 확인할 수 없다
		String id = jdbc.queryForObject("select notification_id from notifications where notification_type = 'OPERATION_NOTICE'",
				String.class);
		mvc.perform(get("/api/notifications/" + id + "/access").with(as(maker))).andExpect(status().isNotFound());
	}

	private boolean accessible(User viewer, String type) throws Exception {
		String id = jdbc.queryForObject("select notification_id from notifications where notification_type = ? and recipient_id = ?",
				String.class, type, viewer.getId());
		String body = mvc.perform(get("/api/notifications/" + id + "/access").with(as(viewer))).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return com.jayway.jsonpath.JsonPath.read(body, "$.data.accessible");
	}

	private long count(User user) {
		return jdbc.queryForObject("select count(*) from notifications where recipient_id = ?", Long.class, user.getId());
	}

	private static RequestPostProcessor as(User user) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList("ROLE_USER")));
	}

}
