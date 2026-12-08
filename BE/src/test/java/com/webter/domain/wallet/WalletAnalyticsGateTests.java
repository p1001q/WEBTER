package com.webter.domain.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.domain.analytics.service.AnalyticsEventService;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.PassService;
import com.webter.domain.wallet.service.WalletLedger;
import com.webter.domain.wallet.service.WalletLedger.Kind;
import com.webter.global.exception.BusinessException;
import com.webter.global.security.SessionPrincipal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 분석 이용권 검사 연결: 일반 회원·테스트 모드가 아닌 계정은 기존처럼 무료, 테스트 모드 계정만 이용권을 요구한다.
class WalletAnalyticsGateTests extends WalletTestBase {

	@Autowired
	MockMvc mvc;

	@Autowired
	PassService passes;

	@Autowired
	WalletLedger ledger;

	@Autowired
	AnalyticsEventService events;

	static RequestPostProcessor as(UUID u) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(u), null,
				List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	UUID owner() {
		UUID u = newUser();
		newService(u, null, "PLAY");
		return u;
	}

	UUID testModeUser(int webjeon) {
		UUID u = owner();
		approveTest(u);
		ledger.grant(ledger.walletId(u, Kind.TEST), "ADMIN_GRANT", webjeon, "fund:" + u, "T", null, null, null);
		jdbc.update("update wallet_test_accounts set test_mode = true where user_id = ?", u);
		return u;
	}

	static final String[] VIEWS = {"/api/creator-analytics/dashboard", "/api/creator-analytics/compare",
			"/api/creator-analytics/launch-performance"};

	@Test
	void generalMembersAndNonTestModeAccountsKeepFreeAnalysisAndReports() throws Exception {
		UUID plain = owner();
		UUID approvedButNormalMode = owner();
		approveTest(approvedButNormalMode);
		for (UUID u : List.of(plain, approvedButNormalMode)) {
			for (String v : VIEWS) {
				mvc.perform(get(v).with(as(u))).andExpect(status().isOk());
			}
			mvc.perform(get("/api/creator-analytics/report?format=csv").with(as(u))).andExpect(status().isOk());
			mvc.perform(get("/api/creator-analytics/report?format=pdf").with(as(u))).andExpect(status().isOk());
		}
		assertThat(jdbc.queryForObject("select count(*) from report_generations where user_id in (?, ?)", Integer.class, plain, approvedButNormalMode)).isZero();
		// 이벤트 기준 비교도 일반 회원은 이용권 검사를 거치지 않는다(서비스 권한 오류는 별개)
		assertThatThrownBy(() -> events.compare(plain, 999_999L, "c-1", null)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isNotEqualTo(WalletErrorCode.PASS_REQUIRED));
	}

	@Test
	void testModeWithoutPassIsBlockedEverywhere() throws Exception {
		UUID u = testModeUser(100);
		for (String v : VIEWS) {
			mvc.perform(get(v).with(as(u))).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("WALLET_403_03"));
		}
		mvc.perform(get("/api/creator-analytics/report?format=pdf").with(as(u))).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("WALLET_403_03"));
		assertThatThrownBy(() -> events.compare(u, 999_999L, "c-1", null)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(WalletErrorCode.PASS_REQUIRED));
	}

	@Test
	void periodPassOpensAnalysisAndSameReportIsReusedFor24Hours() throws Exception {
		UUID u = testModeUser(100);
		passes.purchase(u, "DAY", "p");
		for (String v : VIEWS) {
			mvc.perform(get(v).with(as(u))).andExpect(status().isOk());
		}
		mvc.perform(get("/api/creator-analytics/report?format=pdf").with(as(u))).andExpect(status().isOk());
		mvc.perform(get("/api/creator-analytics/report?format=csv").with(as(u))).andExpect(status().isOk());
		mvc.perform(get("/api/creator-analytics/report?format=pdf").with(as(u))).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select count(*) from report_generations where user_id = ?", Integer.class, u)).isEqualTo(1);
		assertThat(balance(u, "TEST")).isEqualTo(70);
	}

	@Test
	void reportTicketCoversOneReportButNotTheAnalysisViews() throws Exception {
		UUID u = testModeUser(100);
		passes.purchase(u, "REPORT", "t");
		mvc.perform(get(VIEWS[0]).with(as(u))).andExpect(status().isForbidden());
		mvc.perform(get("/api/creator-analytics/report?format=pdf").with(as(u))).andExpect(status().isOk());
		mvc.perform(get("/api/creator-analytics/report?format=csv").with(as(u))).andExpect(status().isOk());
		assertThat(passes.overview(u).unusedReportTickets()).isZero();
		mvc.perform(get("/api/creator-analytics/report?format=csv&from=2020-01-01&to=2020-01-31").with(as(u))).andExpect(status().isForbidden());
	}

	@Test
	void turningTestModeOffRestoresFreeAnalysis() throws Exception {
		UUID u = testModeUser(10);
		mvc.perform(get(VIEWS[0]).with(as(u))).andExpect(status().isForbidden());
		jdbc.update("update wallet_test_accounts set test_mode = false where user_id = ?", u);
		mvc.perform(get(VIEWS[0]).with(as(u))).andExpect(status().isOk());
	}

}
