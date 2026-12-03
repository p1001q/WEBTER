package com.webter.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** 이용 제한(SUSPENDED) 계정도 본인 알림은 읽음 처리할 수 있고, 다른 회원 알림이나 그 밖의 알림 쓰기는 막힌다. */
class SuspendedNotificationReadTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	RequestPostProcessor as(User user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()), null,
				List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	long notice(User recipient) {
		em.flush();
		return jdbc.queryForObject("""
				insert into notifications (recipient_id, notification_type, title) values (?, 'OPERATION_NOTICE', '운영 안내')
				returning notification_id""", Long.class, recipient.getId());
	}

	long unread(User user) {
		em.flush();
		return jdbc.queryForObject("select count(*) from notifications where recipient_id = ? and read_at is null", Long.class,
				user.getId());
	}

	@Test
	void suspendedAccountCanMarkOwnNotificationsReadButNotOthers() throws Exception {
		User suspended = createUser("sn_suspended");
		User other = createUser("sn_other");
		long mine1 = notice(suspended);
		long mine2 = notice(suspended);
		long theirs = notice(other);
		jdbc.update("update users set account_status = 'SUSPENDED' where user_id = ?", suspended.getId());

		mvc.perform(put("/api/notifications/" + mine1 + "/read").with(csrf()).with(as(suspended))).andExpect(status().isOk());
		assertThat(unread(suspended)).isEqualTo(1);
		// 다른 회원의 알림은 존재 여부를 드러내지 않고 거절한다
		mvc.perform(put("/api/notifications/" + theirs + "/read").with(csrf()).with(as(suspended))).andExpect(status().isNotFound());
		assertThat(unread(other)).isEqualTo(1);
		mvc.perform(put("/api/notifications/read-all").with(csrf()).with(as(suspended))).andExpect(status().isOk());
		assertThat(unread(suspended)).isZero();
		assertThat(unread(other)).isEqualTo(1);
		// 삭제·수신 설정도 본인만 보는 동작이라 허용된다
		mvc.perform(delete("/api/notifications/" + mine2).with(csrf()).with(as(suspended))).andExpect(status().is2xxSuccessful());
		mvc.perform(delete("/api/notifications").with(csrf()).with(as(suspended))).andExpect(status().is2xxSuccessful());
		mvc.perform(put("/api/notifications/settings/FOLLOWED_MAKER_SERVICE").with(csrf()).with(as(suspended)).contentType("application/json")
			.content("{\"enabled\":false}")).andExpect(status().is2xxSuccessful());
	}

}
