package com.webter.domain.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.domain.analytics.service.CreatorReportService.Report;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.PassService;
import com.webter.domain.wallet.service.ReportAccess;
import com.webter.domain.wallet.service.WalletLedger;
import com.webter.domain.wallet.service.WalletLedger.Kind;
import com.webter.global.exception.BusinessException;
import com.webter.global.security.SessionPrincipal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

// A-4 분석 이용권: 구매(웹전 차감·멱등·합산 연장), 테스트 모드 권한 제한, 리포트 생성본 24시간 재사용·실패 복원·일일 한도.
class WalletPassTests extends WalletTestBase {

	@Autowired
	PassService passes;

	@Autowired
	ReportAccess access;

	@Autowired
	WalletLedger ledger;

	@Autowired
	MockMvc mvc;

	UUID funded(int webjeon) {
		UUID u = newUser();
		approveTest(u);
		ledger.grant(ledger.walletId(u, Kind.TEST), "ADMIN_GRANT", webjeon, "fund:" + u, "T", null, null, null);
		return u;
	}

	static void expect(Runnable r, WalletErrorCode code) {
		assertThatThrownBy(r::run).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
	}

	static Report report(String format) {
		return new Report(("data-" + format).getBytes(), "report." + format, "text/plain");
	}

	@Test
	void pricesFollowPolicyAndChargeTestWalletOnly() {
		UUID u = funded(300);
		passes.purchase(u, "REPORT", "a");
		passes.purchase(u, "DAY", "b");
		passes.purchase(u, "MONTH", "c");
		assertThat(balance(u, "TEST")).isEqualTo(300 - 10 - 30 - 200);
		assertThat(jdbc.queryForObject("select count(*) from wallets where user_id = ? and kind = 'OPERATING'", Integer.class, u)).isZero();
		var o = passes.overview(u);
		assertThat(o.unusedReportTickets()).isEqualTo(1);
		assertThat(Duration.between(Instant.now(), o.dayEndsAt()).toHours()).isBetween(23L, 24L);
		assertThat(Duration.between(Instant.now(), o.monthEndsAt()).toDays()).isBetween(29L, 30L);
		assertConsistent(u, "TEST");
	}

	@Test
	void onlyApprovedTestAccountsCanBuyAndShortBalanceChangesNothing() {
		expect(() -> passes.purchase(newUser(), "DAY", "x"), WalletErrorCode.TEST_ACCOUNT_REQUIRED);
		UUID u = funded(20);
		expect(() -> passes.purchase(u, "DAY", "x"), WalletErrorCode.INSUFFICIENT);
		assertThat(balance(u, "TEST")).isEqualTo(20);
		assertThat(jdbc.queryForObject("select count(*) from webjeon_purchases where user_id = ?", Integer.class, u)).isZero();
		assertThat(passes.overview(u).dayEndsAt()).isNull();
	}

	@Test
	void sameRequestKeyChargesOnceEvenWhenConcurrent() throws Exception {
		UUID u = funded(100);
		var pool = Executors.newFixedThreadPool(8);
		var start = new CountDownLatch(1);
		var fs = new ArrayList<Future<Boolean>>();
		for (int i = 0; i < 8; i++) {
			fs.add(pool.submit(() -> {
				start.await();
				return passes.purchase(u, "DAY", "same").duplicate();
			}));
		}
		start.countDown();
		int applied = 0;
		for (var f : fs) {
			applied += f.get() ? 0 : 1;
		}
		pool.shutdown();
		assertThat(applied).isEqualTo(1);
		assertThat(balance(u, "TEST")).isEqualTo(70);
		assertConsistent(u, "TEST");
	}

	@Test
	void repurchaseWhileActiveExtendsFromExistingEndAndConcurrentPurchasesSum() throws Exception {
		UUID u = funded(300);
		passes.purchase(u, "DAY", "k1");
		Instant first = passes.overview(u).dayEndsAt();
		passes.purchase(u, "DAY", "k2");
		assertThat(Duration.between(first, passes.overview(u).dayEndsAt()).toHours()).isEqualTo(24);
		var pool = Executors.newFixedThreadPool(4);
		var start = new CountDownLatch(1);
		Instant before = passes.overview(u).dayEndsAt();
		var fs = new ArrayList<Future<?>>();
		for (int i = 0; i < 4; i++) {
			int n = i;
			fs.add(pool.submit(() -> {
				start.await();
				return passes.purchase(u, "DAY", "c" + n);
			}));
		}
		start.countDown();
		for (var f : fs) {
			f.get();
		}
		pool.shutdown();
		assertThat(Duration.between(before, passes.overview(u).dayEndsAt()).toHours()).isEqualTo(96);
		assertThat(balance(u, "TEST")).isEqualTo(300 - 30 * 6);
		assertConsistent(u, "TEST");
	}

	@Test
	void expiredPassCanBeRepurchasedFromNow() {
		UUID u = funded(100);
		passes.purchase(u, "DAY", "k1");
		jdbc.update("update analysis_passes set ends_at = now() - interval '1 hour' where user_id = ?", u);
		assertThat(passes.overview(u).dayEndsAt()).isNull();
		passes.purchase(u, "DAY", "k2");
		assertThat(Duration.between(Instant.now(), passes.overview(u).dayEndsAt()).toHours()).isBetween(23L, 24L);
	}

	@Test
	void notTestModeKeepsAnalysisAndReportsFree() {
		UUID u = newUser();
		approveTest(u); // 승인만으로는 제한하지 않는다(테스트 모드를 켜지 않음)
		access.requireAnalysis(u);
		AtomicInteger builds = new AtomicInteger();
		for (int i = 0; i < 12; i++) {
			access.report(u, "k", "pdf", f -> {
				builds.incrementAndGet();
				return report(f);
			});
		}
		assertThat(builds.get()).isEqualTo(12);
		assertThat(jdbc.queryForObject("select count(*) from report_generations where user_id = ?", Integer.class, u)).isZero();
		UUID plain = newUser();
		access.requireAnalysis(plain);
	}

	@Test
	void testModeRequiresPassForAnalysisAndReport() {
		UUID u = funded(100);
		jdbc.update("update wallet_test_accounts set test_mode = true where user_id = ?", u);
		expect(() -> access.requireAnalysis(u), WalletErrorCode.PASS_REQUIRED);
		expect(() -> access.report(u, "k", "pdf", AccessHelper::report), WalletErrorCode.PASS_REQUIRED);
		passes.purchase(u, "DAY", "p");
		access.requireAnalysis(u);
		assertThat(access.report(u, "k", "pdf", AccessHelper::report).bytes()).isEqualTo("data-pdf".getBytes());
	}

	// 정적 메서드 참조용
	static final class AccessHelper {
		static Report report(String f) {
			return WalletPassTests.report(f);
		}
	}

	@Test
	void reportTicketCoversOneGenerationAndRedownloadIsFreeFor24Hours() {
		UUID u = funded(100);
		jdbc.update("update wallet_test_accounts set test_mode = true where user_id = ?", u);
		passes.purchase(u, "REPORT", "t1");
		AtomicInteger builds = new AtomicInteger();
		var pdf = access.report(u, "scopeA", "pdf", f -> {
			builds.incrementAndGet();
			return report(f);
		});
		var csv = access.report(u, "scopeA", "csv", f -> {
			builds.incrementAndGet();
			return report(f);
		});
		var pdfAgain = access.report(u, "scopeA", "pdf", f -> {
			builds.incrementAndGet();
			return report(f);
		});
		assertThat(pdf.filename()).isEqualTo("report.pdf");
		assertThat(csv.filename()).isEqualTo("report.csv");
		assertThat(pdfAgain.bytes()).isEqualTo(pdf.bytes());
		assertThat(builds.get()).as("형식마다 한 번만 집계, 재다운로드는 재집계 없음").isEqualTo(2);
		assertThat(passes.overview(u).unusedReportTickets()).isZero();
		assertThat(balance(u, "TEST")).isEqualTo(90);
		// 다른 대상·기간은 새 1회권이 필요하다
		expect(() -> access.report(u, "scopeB", "pdf", AccessHelper::report), WalletErrorCode.PASS_REQUIRED);
		// 24시간이 지난 생성본은 다시 만들어야 한다
		jdbc.update("update report_generations set expires_at = now() - interval '1 minute' where user_id = ?", u);
		expect(() -> access.report(u, "scopeA", "pdf", AccessHelper::report), WalletErrorCode.PASS_REQUIRED);
	}

	@Test
	void failedGenerationRestoresTicketAndDoesNotCountAgainstLimit() {
		UUID u = funded(100);
		jdbc.update("update wallet_test_accounts set test_mode = true where user_id = ?", u);
		passes.purchase(u, "REPORT", "t1");
		assertThatThrownBy(() -> access.report(u, "k", "pdf", f -> {
			throw new IllegalStateException("boom");
		})).isInstanceOf(IllegalStateException.class);
		assertThat(passes.overview(u).unusedReportTickets()).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from report_generations where user_id = ?", Integer.class, u)).isZero();
		assertThat(access.report(u, "k", "pdf", AccessHelper::report).bytes()).isNotEmpty();
		assertThat(passes.overview(u).unusedReportTickets()).isZero();
	}

	@Test
	void periodPassAllowsTenNewReportsPerDay() {
		UUID u = funded(100);
		jdbc.update("update wallet_test_accounts set test_mode = true where user_id = ?", u);
		passes.purchase(u, "DAY", "p");
		for (int i = 0; i < 10; i++) {
			access.report(u, "k" + i, "pdf", AccessHelper::report);
		}
		// 같은 생성본 재다운로드는 한도에 들지 않는다
		access.report(u, "k0", "csv", AccessHelper::report);
		expect(() -> access.report(u, "k10", "pdf", AccessHelper::report), WalletErrorCode.REPORT_LIMIT);
		// 1회권이 있으면 한도 뒤에도 1회권으로 만들 수 있다
		passes.purchase(u, "REPORT", "t");
		access.report(u, "k10", "pdf", AccessHelper::report);
		assertThat(passes.overview(u).unusedReportTickets()).isZero();
	}

	@Test
	void concurrentSameReportUsesOneTicket() throws Exception {
		UUID u = funded(100);
		jdbc.update("update wallet_test_accounts set test_mode = true where user_id = ?", u);
		passes.purchase(u, "REPORT", "t1");
		passes.purchase(u, "REPORT", "t2");
		var pool = Executors.newFixedThreadPool(6);
		var start = new CountDownLatch(1);
		List<Future<Boolean>> fs = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			fs.add(pool.submit(() -> {
				start.await();
				try {
					access.report(u, "same", "pdf", f -> {
						try {
							Thread.sleep(150);
						}
						catch (InterruptedException e) {
							throw new IllegalStateException(e);
						}
						return report(f);
					});
					return true;
				}
				catch (BusinessException e) {
					return e.getErrorCode() == WalletErrorCode.REPORT_IN_PROGRESS;
				}
			}));
		}
		start.countDown();
		for (var f : fs) {
			assertThat(f.get()).isTrue();
		}
		pool.shutdown();
		assertThat(passes.overview(u).unusedReportTickets()).as("같은 생성본에 1회권은 하나만 쓴다").isEqualTo(1);
	}

	@Test
	void adminRestoreReturnsWebjeonOnceAndShortensPass() {
		UUID admin = newAdmin();
		UUID u = funded(100);
		passes.purchase(u, "DAY", "k");
		long purchase = jdbc.queryForObject("select purchase_id from webjeon_purchases where user_id = ?", Long.class, u);
		passes.adminRestore(admin, purchase, "시스템 오류 확인");
		passes.adminRestore(admin, purchase, "시스템 오류 확인");
		assertThat(balance(u, "TEST")).isEqualTo(100);
		assertThat(passes.overview(u).dayEndsAt()).isNull();
		assertConsistent(u, "TEST");
		// 사용한 1회권은 복원 불가
		passes.purchase(u, "REPORT", "r");
		jdbc.update("update wallet_test_accounts set test_mode = true where user_id = ?", u);
		access.report(u, "k", "pdf", AccessHelper::report);
		long rp = jdbc.queryForObject("select purchase_id from webjeon_purchases where user_id = ? and product_code = 'REPORT'", Long.class, u);
		assertThatThrownBy(() -> passes.adminRestore(admin, rp, "오류")).isInstanceOf(BusinessException.class);
		assertThat(balance(u, "TEST")).isEqualTo(90);
	}

}
