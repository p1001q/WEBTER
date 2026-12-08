package com.webter.domain.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.HypeService;
import com.webter.domain.wallet.service.WalletLedger;
import com.webter.domain.wallet.service.WalletLedger.Kind;
import com.webter.domain.wallet.service.WalletSettingsService;
import com.webter.global.exception.BusinessException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

// A-4 하입: 구매 자격·멱등·연장·동시성, 상태 종료와 귀책별 반환, 캐러셀 노출(카테고리·균등 순환·광고 분리).
class WalletHypeTests extends WalletTestBase {

	@Autowired
	HypeService hypes;

	@Autowired
	WalletLedger ledger;

	@Autowired
	WalletSettingsService settings;

	@Autowired
	MockMvc mvc;

	@AfterEach
	void clean() {
		// 시험끼리 캐러셀 전체 목록이 섞이지 않게 이번 시험에서 만든 활성 하입을 종료한다
		jdbc.update("update hypes set status = 'STOPPED', end_reason = 'POLICY', ended_at = now() where status = 'ACTIVE'");
		jdbc.update("update wallet_settings set hype_on_sale = true where settings_id = 1");
	}

	UUID funded(int webjeon) {
		UUID u = newUser();
		ledger.grant(ledger.walletId(u, Kind.OPERATING), "ADMIN_GRANT", webjeon, "fund:" + u, "T", null, null, null);
		return u;
	}

	static void expect(Runnable r, WalletErrorCode code) {
		assertThatThrownBy(r::run).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
	}

	@Test
	void ownerBuysTwentyFourHoursWithOperatingWebjeon() {
		UUID u = funded(100);
		long s = newService(u, null, "PLAY");
		var b = hypes.purchase(u, s, "k1");
		assertThat(b.extended()).isFalse();
		assertThat(Duration.between(Instant.now(), b.endsAt()).toHours()).isBetween(23L, 24L);
		assertThat(balance(u, "OPERATING")).isEqualTo(70);
		assertConsistent(u, "OPERATING");
	}

	@Test
	void onlyManagersOfPublicOperatingServicesMayBuy() {
		UUID owner = funded(100);
		UUID stranger = funded(100);
		long s = newService(owner, null, "PLAY");
		expect(() -> hypes.purchase(stranger, s, "k"), WalletErrorCode.NOT_OWNER);
		expect(() -> hypes.purchase(owner, 999_999_999L, "k"), WalletErrorCode.NOT_FOUND);
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", s);
		expect(() -> hypes.purchase(owner, s, "k"), WalletErrorCode.HYPE_NOT_ELIGIBLE);
		jdbc.update("update services set visibility_status = 'PUBLIC', availability_status = 'UNAVAILABLE', unavailable_reason = '점검' where service_id = ?", s);
		expect(() -> hypes.purchase(owner, s, "k"), WalletErrorCode.HYPE_NOT_ELIGIBLE);
		jdbc.update("update services set availability_status = 'AVAILABLE', unavailable_reason = null where service_id = ?", s);
		jdbc.update("update users set account_status = 'REGISTRATION_RESTRICTED' where user_id = ?", owner);
		expect(() -> hypes.purchase(owner, s, "k"), WalletErrorCode.HYPE_SUSPENDED_OWNER);
		assertThat(balance(owner, "OPERATING")).isEqualTo(100);
		assertThat(balance(stranger, "OPERATING")).isEqualTo(100);
	}

	@Test
	void teamOwnersAndAdminsCanBuyForTeamServicesWithPersonalWebjeonButMembersCannot() {
		UUID owner = funded(100);
		UUID admin = funded(100);
		UUID member = funded(100);
		long team = newTeam(owner);
		jdbc.update("insert into team_members (team_id, user_id, role) values (?, ?, 'ADMIN'), (?, ?, 'MEMBER')", team, admin, team, member);
		long s = newService(owner, team, "PLAY");
		hypes.purchase(admin, s, "a");
		expect(() -> hypes.purchase(member, s, "m"), WalletErrorCode.NOT_OWNER);
		hypes.purchase(owner, s, "o");
		assertThat(balance(admin, "OPERATING")).isEqualTo(70);
		assertThat(balance(owner, "OPERATING")).isEqualTo(70);
		assertThat(jdbc.queryForObject("select count(*) from hypes where service_id = ? and status = 'ACTIVE'", Integer.class, s)).isEqualTo(1);
	}

	@Test
	void repurchaseExtendsSameHypeFromItsEndAndKeepsFirstOrder() {
		UUID u = funded(200);
		long s = newService(u, null, "PLAY");
		var first = hypes.purchase(u, s, "k1");
		var second = hypes.purchase(u, s, "k2");
		assertThat(second.extended()).isTrue();
		assertThat(second.hypeId()).isEqualTo(first.hypeId());
		assertThat(second.firstStartedAt()).isEqualTo(first.firstStartedAt());
		assertThat(Duration.between(first.endsAt(), second.endsAt()).toHours()).isEqualTo(24);
		assertThat(jdbc.queryForObject("select count(*) from hypes where service_id = ?", Integer.class, s)).isEqualTo(1);
		assertThat(balance(u, "OPERATING")).isEqualTo(140);
	}

	@Test
	void sameRequestIsChargedAndExtendedOnceEvenConcurrently() throws Exception {
		UUID u = funded(200);
		long s = newService(u, null, "PLAY");
		var pool = Executors.newFixedThreadPool(8);
		var start = new CountDownLatch(1);
		List<Future<Boolean>> fs = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			fs.add(pool.submit(() -> {
				start.await();
				return hypes.purchase(u, s, "same").duplicate();
			}));
		}
		start.countDown();
		int applied = 0;
		for (var f : fs) {
			applied += f.get() ? 0 : 1;
		}
		pool.shutdown();
		assertThat(applied).isEqualTo(1);
		assertThat(balance(u, "OPERATING")).isEqualTo(170);
		assertThat(Duration.between(Instant.now(), jdbc.queryForObject("select ends_at from hypes where service_id = ?", java.sql.Timestamp.class, s).toInstant()).toHours())
			.isBetween(23L, 24L);
		assertConsistent(u, "OPERATING");
	}

	@Test
	void differentConcurrentPurchasesAllExtendAndSum() throws Exception {
		UUID a = funded(150);
		long s = newService(a, null, "PLAY");
		// 같은 서비스에 두 권한자가 동시에 구매해도 활성 하입은 1개이고 기간은 합산된다(개인 서비스는 소유자만, 여기서는 소유자 한 명이 5건)
		var pool = Executors.newFixedThreadPool(5);
		var start = new CountDownLatch(1);
		List<Future<?>> fs = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			int n = i;
			fs.add(pool.submit(() -> {
				start.await();
				return hypes.purchase(a, s, "p" + n);
			}));
		}
		start.countDown();
		for (var f : fs) {
			f.get();
		}
		pool.shutdown();
		Instant end = jdbc.queryForObject("select ends_at from hypes where service_id = ?", java.sql.Timestamp.class, s).toInstant();
		Instant first = jdbc.queryForObject("select first_started_at from hypes where service_id = ?", java.sql.Timestamp.class, s).toInstant();
		assertThat(Duration.between(first, end).toHours()).isEqualTo(24 * 5);
		assertThat(jdbc.queryForObject("select count(*) from hypes where service_id = ? and status = 'ACTIVE'", Integer.class, s)).isEqualTo(1);
		assertThat(balance(a, "OPERATING")).isZero();
		assertConsistent(a, "OPERATING");
	}

	@Test
	void teamAuthoritiesBuyingTogetherShareOneActiveHype() throws Exception {
		UUID owner = funded(100);
		UUID admin = funded(100);
		long team = newTeam(owner);
		jdbc.update("insert into team_members (team_id, user_id, role) values (?, ?, 'ADMIN')", team, admin);
		long s = newService(owner, team, "PLAY");
		var pool = Executors.newFixedThreadPool(2);
		var start = new CountDownLatch(1);
		var f1 = pool.submit(() -> {
			start.await();
			return hypes.purchase(owner, s, "x");
		});
		var f2 = pool.submit(() -> {
			start.await();
			return hypes.purchase(admin, s, "y");
		});
		start.countDown();
		f1.get();
		f2.get();
		pool.shutdown();
		Instant end = jdbc.queryForObject("select ends_at from hypes where service_id = ?", java.sql.Timestamp.class, s).toInstant();
		Instant first = jdbc.queryForObject("select first_started_at from hypes where service_id = ?", java.sql.Timestamp.class, s).toInstant();
		assertThat(Duration.between(first, end).toHours()).isEqualTo(48);
		assertThat(jdbc.queryForObject("select count(*) from hypes where service_id = ?", Integer.class, s)).isEqualTo(1);
	}

	@Test
	void afterExpiryNewPurchaseStartsFromNowAsNewHype() {
		UUID u = funded(100);
		long s = newService(u, null, "PLAY");
		var first = hypes.purchase(u, s, "k1");
		jdbc.update("update hypes set ends_at = now() - interval '1 minute' where hype_id = ?", first.hypeId());
		var again = hypes.purchase(u, s, "k2");
		assertThat(again.hypeId()).isNotEqualTo(first.hypeId());
		assertThat(again.extended()).isFalse();
		assertThat(Duration.between(Instant.now(), again.endsAt()).toHours()).isBetween(23L, 24L);
		assertThat(jdbc.queryForObject("select end_reason from hypes where hype_id = ?", String.class, first.hypeId())).isEqualTo("EXPIRED");
	}

	@Test
	void insufficientBalanceChangesNothing() {
		UUID u = funded(29);
		long s = newService(u, null, "PLAY");
		expect(() -> hypes.purchase(u, s, "k"), WalletErrorCode.INSUFFICIENT);
		assertThat(balance(u, "OPERATING")).isEqualTo(29);
		assertThat(jdbc.queryForObject("select count(*) from hypes where service_id = ?", Integer.class, s)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from webjeon_purchases where user_id = ?", Integer.class, u)).isZero();
	}

	@Test
	void testChargedWebjeonCannotBuyRealExposure() {
		UUID u = newUser();
		approveTest(u);
		ledger.grant(ledger.walletId(u, Kind.TEST), "ADMIN_GRANT", 500, "t:" + u, "T", null, null, null);
		long s = newService(u, null, "PLAY");
		expect(() -> hypes.purchase(u, s, "k"), WalletErrorCode.INSUFFICIENT);
		assertThat(balance(u, "TEST")).isEqualTo(500);
	}

	@Test
	void saleStopBlocksNewAndExtendButExistingKeepsShowingUntilExpiry() {
		UUID u = funded(100);
		long s = newService(u, null, "PLAY");
		hypes.purchase(u, s, "k1");
		jdbc.update("update wallet_settings set hype_on_sale = false where settings_id = 1");
		expect(() -> hypes.purchase(u, s, "k2"), WalletErrorCode.NOT_ON_SALE);
		assertThat(hypes.carousel(List.of("PLAY"), Instant.now()).hypeIds()).containsKey(s);
		// 같은 요청의 재시도는 판매 중지 뒤에도 처음 결과를 돌려준다
		assertThat(hypes.purchase(u, s, "k1").duplicate()).isTrue();
	}

	@Test
	void carouselFiltersByCategoryAndShowsOnlyEligibleSponsoredServices() {
		UUID u = funded(500);
		long play = newService(u, null, "PLAY");
		long life = newService(u, null, "LIFE");
		long unbought = newService(u, null, "PLAY");
		hypes.purchase(u, play, "a");
		hypes.purchase(u, life, "b");
		var onlyPlay = hypes.carousel(List.of("PLAY"), Instant.now());
		assertThat(onlyPlay.hypeIds().keySet()).containsExactly(play);
		assertThat(onlyPlay.hypeIds()).doesNotContainKey(unbought);
		assertThat(hypes.carousel(List.of("DESIGN"), Instant.now()).items()).isEmpty();
		assertThat(hypes.carousel(null, Instant.now()).hypeIds().keySet()).contains(play, life);
	}

	@Test
	void ineligibleServicesDisappearImmediatelyAndHypeEndsWithoutRefund() {
		UUID u = funded(200);
		long s = newService(u, null, "PLAY");
		var b = hypes.purchase(u, s, "k");
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", s);
		assertThat(hypes.carousel(List.of("PLAY"), Instant.now()).hypeIds()).doesNotContainKey(s);
		assertThat(jdbc.queryForObject("select status || ':' || end_reason from hypes where hype_id = ?", String.class, b.hypeId())).isEqualTo("ENDED:VISIBILITY");
		assertThat(balance(u, "OPERATING")).isEqualTo(170);
		// 서비스 삭제도 즉시 노출이 멈춘다
		long d = newService(u, null, "PLAY");
		hypes.purchase(u, d, "d");
		jdbc.update("delete from services where service_id = ?", d);
		assertThat(hypes.carousel(List.of("PLAY"), Instant.now()).hypeIds()).doesNotContainKey(d);
		// 운영 중지·제재
		long t = newService(u, null, "PLAY");
		hypes.purchase(u, t, "t");
		jdbc.update("update services set availability_status = 'UNAVAILABLE', unavailable_reason = '중지' where service_id = ?", t);
		assertThat(hypes.carousel(List.of("PLAY"), Instant.now()).hypeIds()).doesNotContainKey(t);
		long x = newService(u, null, "PLAY");
		hypes.purchase(u, x, "x");
		jdbc.update("update users set account_status = 'SUSPENDED' where user_id = ?", u);
		assertThat(hypes.carousel(List.of("PLAY"), Instant.now()).hypeIds()).doesNotContainKey(x);
	}

	@Test
	void adminStopDoesNotRefundAndWebterFaultRestoreRefundsOnce() {
		UUID admin = newAdmin();
		UUID u = funded(100);
		long s = newService(u, null, "PLAY");
		var b = hypes.purchase(u, s, "k1");
		hypes.purchase(u, s, "k2");
		hypes.adminStop(admin, b.hypeId(), "악성 홍보");
		assertThat(balance(u, "OPERATING")).isEqualTo(40);
		assertThat(hypes.carousel(List.of("PLAY"), Instant.now()).hypeIds()).doesNotContainKey(s);
		assertThat(hypes.adminRestore(admin, b.hypeId(), "WEBTER 오류 확인")).isEqualTo(60);
		assertThat(hypes.adminRestore(admin, b.hypeId(), "WEBTER 오류 확인")).isZero();
		assertThat(balance(u, "OPERATING")).isEqualTo(100);
		assertConsistent(u, "OPERATING");
		assertThat(jdbc.queryForObject("select count(*) from moderation_actions where target_type = 'HYPE' and target_key = ?", Integer.class, String.valueOf(b.hypeId())))
			.isEqualTo(2);
	}

	@Test
	void rotationShowsAtMostTenDistinctServicesAndCoversEveryoneEvenly() {
		List<Integer> all = new ArrayList<>();
		for (int i = 0; i < 25; i++) {
			all.add(i);
		}
		Set<Integer> seen = new HashSet<>();
		int[] counts = new int[25];
		for (long window = 0; window < 5; window++) {
			var bundle = HypeServiceAccess.pick(all, window);
			assertThat(bundle).hasSize(10).doesNotHaveDuplicates();
			bundle.forEach(i -> counts[i]++);
			seen.addAll(bundle);
		}
		assertThat(seen).hasSize(25);
		// 최신 10개(15~24)가 매 창을 독점하지 않고 창마다 묶음이 달라진다
		Set<List<Integer>> bundles = new HashSet<>();
		for (long window = 0; window < 5; window++) {
			bundles.add(HypeServiceAccess.pick(all, window));
		}
		assertThat(bundles).hasSize(5);
		for (int c : counts) {
			assertThat(c).isBetween(1, 2);
		}
		assertThat(HypeServiceAccess.pick(all.subList(0, 7), 3)).containsExactlyElementsOf(all.subList(0, 7));
		assertThat(HypeServiceAccess.pick(all.subList(0, 10), 9)).hasSize(10);
	}

	@Test
	void carouselIsCappedAtTenAndRotatesWhenMoreHypesExist() {
		UUID u = funded(30 * 12);
		for (int i = 0; i < 12; i++) {
			hypes.purchase(u, newService(u, null, "UTILITY"), "k" + i);
		}
		Instant now = Instant.now();
		var a = hypes.carousel(List.of("UTILITY"), now);
		var b = hypes.carousel(List.of("UTILITY"), now.plusSeconds(HypeService.ROTATION_SECONDS));
		assertThat(a.hypeIds()).hasSize(10);
		assertThat(a.active()).isEqualTo(12);
		assertThat(b.hypeIds()).hasSize(10);
		assertThat(a.hypeIds().keySet()).isNotEqualTo(b.hypeIds().keySet());
		assertThat(a.items()).hasSize(10);
		Set<Long> union = new HashSet<>(a.hypeIds().keySet());
		union.addAll(b.hypeIds().keySet());
		assertThat(union).hasSize(12);
	}

	@Test
	void eventsCountOnlyActiveHypesAndPurchaseDoesNotTouchPopularitySignals() {
		UUID u = funded(100);
		long s = newService(u, null, "PLAY");
		int reactionsBefore = jdbc.queryForObject("select count(*) from service_reactions where service_id = ?", Integer.class, s);
		int eventsBefore = jdbc.queryForObject("select count(*) from service_events where service_id = ?", Integer.class, s);
		var b = hypes.purchase(u, s, "k");
		hypes.record("IMPRESSION", List.of(b.hypeId()));
		hypes.record("IMPRESSION", List.of(b.hypeId()));
		hypes.record("DETAIL", List.of(b.hypeId()));
		hypes.record("LAUNCH", List.of(b.hypeId()));
		var mine = hypes.mine(u).get(0);
		assertThat(mine.impressions()).isEqualTo(2);
		assertThat(mine.detailMoves()).isEqualTo(1);
		assertThat(mine.launches()).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from service_reactions where service_id = ?", Integer.class, s)).isEqualTo(reactionsBefore);
		assertThat(jdbc.queryForObject("select count(*) from service_events where service_id = ?", Integer.class, s)).isEqualTo(eventsBefore);
		jdbc.update("update hypes set status = 'STOPPED', end_reason = 'POLICY', ended_at = now() where hype_id = ?", b.hypeId());
		hypes.record("IMPRESSION", List.of(b.hypeId()));
		assertThat(hypes.mine(u).get(0).impressions()).isEqualTo(2);
		assertThatThrownBy(() -> hypes.record("BOGUS", List.of(b.hypeId()))).isInstanceOf(BusinessException.class);
	}

	@Test
	void carouselEndpointIsPublic() throws Exception {
		UUID u = funded(100);
		long s = newService(u, null, "PLAY");
		hypes.purchase(u, s, "k");
		mvc.perform(get("/api/hype/carousel?category=PLAY")).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].id").exists())
			.andExpect(jsonPath("$.data.active").isNumber());
	}

	/** pick은 패키지 전용이라 같은 패키지 이름으로 접근한다. */
	static final class HypeServiceAccess {
		static <T> List<T> pick(List<T> all, long window) {
			try {
				var m = HypeService.class.getDeclaredMethod("pick", List.class, long.class);
				m.setAccessible(true);
				@SuppressWarnings("unchecked")
				List<T> r = (List<T>) m.invoke(null, all, window);
				return r;
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}
	}

}
