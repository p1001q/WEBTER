package com.webter.domain.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.global.security.SessionPrincipal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 운영진 웹전 관리 API와 마이페이지 지갑 API의 권한·사유·조치 이력.
class WalletAdminApiTests extends WalletTestBase {

	@Autowired
	MockMvc mvc;

	ResultActions send(MockHttpServletRequestBuilder b, UUID user, boolean admin, String body) throws Exception {
		b = b.with(csrf()).contentType(MediaType.APPLICATION_JSON);
		if (body != null) {
			b = b.content(body);
		}
		var roles = admin ? List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_ADMIN"))
				: List.of(new SimpleGrantedAuthority("ROLE_USER"));
		return mvc.perform(b.with(authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user), null, roles))));
	}

	String move(UUID target, String wallet, int amount, String reason, String key) {
		return "{\"userId\":\"" + target + "\",\"wallet\":\"" + wallet + "\",\"amount\":" + amount + ",\"reason\":\"" + reason + "\",\"requestKey\":\""
				+ key + "\"}";
	}

	@Test
	void onlyAdminsCanUseAdminWalletApi() throws Exception {
		UUID member = newUser();
		send(get("/api/admin/wallet/settings"), member, false, null).andExpect(status().isForbidden());
		// 세션이 ADMIN이어도 DB 권한이 없으면 막힌다
		send(post("/api/admin/wallet/grant"), member, true, move(member, "OPERATING", 5, "사유", "k1")).andExpect(status().isForbidden());
		assertThat(balance(member, "OPERATING")).isZero();
	}

	@Test
	void grantRequiresReasonAndWritesAuditAndIsIdempotent() throws Exception {
		UUID admin = newAdmin();
		UUID target = newUser();
		send(post("/api/admin/wallet/grant"), admin, true, move(target, "OPERATING", 5, " ", "k1")).andExpect(status().isBadRequest());
		send(post("/api/admin/wallet/grant"), admin, true, move(target, "OPERATING", 5, "시연 지급", "k1")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.operatingBalance").value(5));
		send(post("/api/admin/wallet/grant"), admin, true, move(target, "OPERATING", 5, "시연 지급", "k1")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.operatingBalance").value(5));
		assertThat(balance(target, "OPERATING")).isEqualTo(5);
		assertThat(jdbc.queryForObject("select count(*) from moderation_actions where target_type = 'WALLET' and target_key = ? and action_type = 'WALLET_GRANT'",
				Integer.class, target.toString())).isEqualTo(1);
		assertConsistent(target, "OPERATING");
	}

	@Test
	void revokeRejectsWholeWhenShortAndRecordsWhenDone() throws Exception {
		UUID admin = newAdmin();
		UUID target = newUser();
		send(post("/api/admin/wallet/grant"), admin, true, move(target, "OPERATING", 10, "지급", "g")).andExpect(status().isOk());
		send(post("/api/admin/wallet/revoke"), admin, true, move(target, "OPERATING", 11, "오지급 회수", "r1")).andExpect(status().isConflict());
		assertThat(balance(target, "OPERATING")).isEqualTo(10);
		send(post("/api/admin/wallet/revoke"), admin, true, move(target, "OPERATING", 10, "오지급 회수", "r2")).andExpect(status().isOk());
		assertThat(balance(target, "OPERATING")).isZero();
		assertThat(jdbc.queryForObject("select count(*) from moderation_actions where target_key = ? and action_type = 'WALLET_REVOKE'", Integer.class,
				target.toString())).isEqualTo(1);
		assertConsistent(target, "OPERATING");
	}

	@Test
	void testWalletNeedsApprovedAccount() throws Exception {
		UUID admin = newAdmin();
		UUID target = newUser();
		send(post("/api/admin/wallet/grant"), admin, true, move(target, "TEST", 5, "테스트", "k")).andExpect(status().isForbidden());
		send(put("/api/admin/wallet/test-accounts/" + target), admin, true, "{\"approved\":true,\"reason\":\"테스트 계정 승인\"}").andExpect(status().isOk());
		send(post("/api/admin/wallet/grant"), admin, true, move(target, "TEST", 5, "테스트", "k")).andExpect(status().isOk());
		assertThat(balance(target, "TEST")).isEqualTo(5);
		send(put("/api/admin/wallet/test-accounts/" + target), admin, true, "{\"approved\":false,\"reason\":\"종료\"}").andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select count(*) from moderation_actions where target_key = ? and action_type like 'TEST_ACCOUNT_%'", Integer.class,
				target.toString())).isEqualTo(2);
	}

	@Test
	void settingsAndProductsAreManagedWithReasonAndAudit() throws Exception {
		UUID admin = newAdmin();
		String body = "{\"signupReward\":30,\"firstServiceReward\":30,\"reportTicketPrice\":10,\"dayPassPrice\":30,\"monthPassPrice\":200,\"hypePrice\":30,"
				+ "\"reportTicketOnSale\":true,\"dayPassOnSale\":true,\"monthPassOnSale\":true,\"hypeOnSale\":true,\"reason\":\"%s\"}";
		send(put("/api/admin/wallet/settings"), admin, true, body.formatted("")).andExpect(status().isBadRequest());
		send(put("/api/admin/wallet/settings"), admin, true, body.replace("\"hypePrice\":30", "\"hypePrice\":0").formatted("가격")).andExpect(status().isBadRequest());
		send(put("/api/admin/wallet/settings"), admin, true, body.formatted("변경 없음 확인")).andExpect(status().isOk());
		send(put("/api/admin/wallet/products/1"), admin, true, "{\"amountKrw\":1000,\"webjeon\":100,\"onSale\":true,\"reason\":\"유지\"}").andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select count(*) from moderation_actions where actor_id = ? and action_type in ('WALLET_SETTINGS_UPDATE','WALLET_PRODUCT_UPDATE')",
				Integer.class, admin)).isEqualTo(2);
	}

	@Test
	void memberWalletApiShowsOnlyOwnWalletAndGatesTestFeatures() throws Exception {
		UUID member = newUser();
		send(get("/api/wallet"), member, false, null).andExpect(status().isOk()).andExpect(jsonPath("$.data.wallet.testAccount").value(false))
			.andExpect(jsonPath("$.data.wallet.testBalance").doesNotExist()).andExpect(jsonPath("$.data.chargeEnabled").value(false));
		send(post("/api/wallet/charge-orders"), member, false, "{\"productId\":1}").andExpect(status().isForbidden());
		send(get("/api/wallet/transactions?wallet=TEST"), member, false, null).andExpect(status().isForbidden());
		send(put("/api/wallet/test-mode"), member, false, "{\"enabled\":true}").andExpect(status().isForbidden());
		approveTest(member);
		send(get("/api/wallet"), member, false, null).andExpect(jsonPath("$.data.wallet.testAccount").value(true))
			.andExpect(jsonPath("$.data.chargeEnabled").value(true));
		send(post("/api/wallet/charge-orders"), member, false, "{\"productId\":1}").andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.order.amountKrw").value(1000));
		send(put("/api/wallet/test-mode"), member, false, "{\"enabled\":true}").andExpect(status().isOk()).andExpect(jsonPath("$.data.testMode").value(true));
	}

}
