package com.webter.domain.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.webter.domain.analytics.service.AnalyticsMetricsService.Coverage;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Detail;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Figure;
import com.webter.domain.analytics.service.AnalyticsMetricsService.GroupRow;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Impressions;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Metrics;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Official;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Rate;
import com.webter.domain.analytics.service.AnalyticsMetricsService.ReactionCount;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Reactions;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Sources;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Visitors;
import com.webter.domain.analytics.service.CreatorDashboardService.Dashboard;
import com.webter.domain.analytics.service.CreatorDashboardService.Delta;
import com.webter.domain.analytics.service.CreatorDashboardService.Period;
import com.webter.domain.analytics.service.CreatorDashboardService.Snapshot;
import com.webter.domain.analytics.service.CreatorDashboardService.VersionCompare;
import com.webter.domain.analytics.service.CreatorDashboardService.Window;
import com.webter.domain.analytics.service.InsightEngine.CampaignInput;
import com.webter.domain.analytics.service.InsightEngine.Insight;
import com.webter.domain.analytics.service.InsightEngine.Insights;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// 규칙 기반 인사이트: 표본·변화율 임계값의 경계, 관측 사실과 개선 제안의 분리, 원인 단정 금지, 표본 부족 시 제공 제한.
class InsightEngineTests {

	static final LocalDate D = LocalDate.of(2026, 11, 1);

	/** 분석에 필요한 값만 채우는 시험용 스냅샷 */
	static class S {

		long views;

		long launches;

		long saves;

		long impNum = 0;

		long impDen = 0;

		long viaNum = 0;

		long viaDen = 0;

		Long visitors = 100L;

		Long returning = 50L;

		long card = 0;

		long via = 0;

		long other = 0;

		long ai = 0;

		long general = 0;

		String status = "READY";

		Snapshot build() {
			boolean nc = status.equals("NOT_COLLECTED");
			Coverage cov = new Coverage(status, 10, nc ? 0 : 10, 0, nc ? 10 : 0);
			Figure none = fig(0);
			Map<String, Figure> paths = new LinkedHashMap<>();
			paths.put("CARD_DIRECT", fig(card));
			paths.put("VIA_DETAIL", fig(via));
			paths.put("OTHER", fig(other));
			paths.put("UNKNOWN", fig(0));
			Figure total = visitors == null ? new Figure("UNAVAILABLE", null, "RAW_EXPIRED_NOT_FIXED_PERIOD") : fig(visitors);
			Detail detail = new Detail(total, "EXACT", none, none, none, paths, rate(0, 0), r(viaNum, viaDen), rate(0, 0));
			Metrics m = new Metrics(D, D.plusDays(9), List.of(1L), cov, new Official(views, launches), detail);
			ReactionCount zero = new ReactionCount(0, 0);
			Reactions rx = new Reactions(zero, zero, new ReactionCount(saves, 0), zero);
			Impressions imp = new Impressions(fig(impDen), r(impNum, impDen));
			Figure unavailable = new Figure("UNAVAILABLE", null, "RAW_EXPIRED");
			Visitors v = new Visitors(visitors == null ? unavailable : fig(visitors), visitors == null ? unavailable : fig(visitors - returning),
					visitors == null ? unavailable : fig(returning));
			Sources src = nc ? new Sources(status, List.of(), List.of())
					: new Sources(status, List.of(),
							List.of(new GroupRow(SourceCatalog.AI_SEARCH, ai, ai), new GroupRow(SourceCatalog.GENERAL_SEARCH, general, general)));
			return new Snapshot(m, rx, imp, v, src);
		}

		Figure fig(long v) {
			return status.equals("NOT_COLLECTED") ? new Figure(status, null, "NOT_COLLECTED") : Figure.of(status, v);
		}

		Rate r(long n, long d) {
			return status.equals("NOT_COLLECTED") ? new Rate(status, null, null, null) : rate(n, d);
		}

	}

	static Rate rate(long n, long d) {
		return new Rate("READY", n, d, d == 0 ? null : (double) n / d);
	}

	static Dashboard dash(S cur, S prev, int curDays, int prevDays) {
		var p = new Period(D, D.plusDays(curDays - 1L), curDays);
		var q = new Period(D.minusDays(prevDays), D.minusDays(1), prevDays);
		return new Dashboard("SERVICES", p, q, List.of(), cur.build(), prev.build(), null, List.of(), List.of(), null, Instant.now(), null,
				null);
	}

	static Insights run(S cur, S prev) {
		return InsightEngine.evaluate(dash(cur, prev, 10, 10), List.of(), List.of());
	}

	static Insight item(Insights i, String rule) {
		return i.items().stream().filter(x -> x.rule().equals(rule)).findFirst().orElse(null);
	}

	static InsightEngine.Limited limited(Insights i, String rule) {
		return i.limited().stream().filter(x -> x.rule().equals(rule)).findFirst().orElse(null);
	}

	@Test
	void rateRulesRequireMinimumSampleAtTheDenominatorBoundary() {
		S cur = new S();
		S prev = new S();
		cur.impNum = 2;
		cur.impDen = InsightEngine.MIN_SAMPLE - 1;
		cur.viaNum = 1;
		cur.viaDen = InsightEngine.MIN_SAMPLE - 1;
		Insights below = run(cur, prev);
		assertThat(item(below, "CARD_TO_DETAIL")).isNull();
		assertThat(limited(below, "CARD_TO_DETAIL").reason()).isEqualTo("INSUFFICIENT_SAMPLE");
		assertThat(limited(below, "CARD_TO_DETAIL").have()).isEqualTo(29);
		assertThat(limited(below, "CARD_TO_DETAIL").need()).isEqualTo(30);
		assertThat(limited(below, "DETAIL_TO_LAUNCH")).isNotNull();

		cur.impDen = InsightEngine.MIN_SAMPLE;
		cur.viaDen = InsightEngine.MIN_SAMPLE;
		Insights at = run(cur, prev);
		assertThat(limited(at, "CARD_TO_DETAIL")).isNull();
		Insight card = item(at, "CARD_TO_DETAIL");
		assertThat(card.observation()).contains("30개").contains("2개").contains("6.7%");
		// 10% 미만이면 점검 제안을 붙이고, 정확히 10%면 붙이지 않는다
		assertThat(card.suggestion()).isNotNull();
		cur.impNum = 3;
		assertThat(item(run(cur, prev), "CARD_TO_DETAIL").suggestion()).isNull();
	}

	@Test
	void periodChangeUsesTwentyPercentBoundaryAndRequiresBaselineSample() {
		S prev = new S();
		prev.views = 100;
		S cur = new S();
		cur.views = 120;
		assertThat(item(run(cur, prev), "VIEWS_CHANGE").observation()).contains("+20.0%");
		cur.views = 119;
		assertThat(item(run(cur, prev), "VIEWS_CHANGE")).isNull();
		cur.views = 80;
		assertThat(item(run(cur, prev), "VIEWS_CHANGE").observation()).contains("-20.0%");
		cur.views = 81;
		assertThat(item(run(cur, prev), "VIEWS_CHANGE")).isNull();
		// 기준 기간 건수가 최소 표본(30) 미만이면 변화율을 말하지 않는다
		prev.views = 29;
		cur.views = 1000;
		Insights low = run(cur, prev);
		assertThat(item(low, "VIEWS_CHANGE")).isNull();
		assertThat(limited(low, "VIEWS_CHANGE").have()).isEqualTo(29);
		// 기준값 0은 변화율을 계산하지 않는다
		prev.views = 0;
		assertThat(item(run(cur, prev), "VIEWS_CHANGE")).isNull();
		prev.views = 30;
		cur.views = 36;
		assertThat(item(run(cur, prev), "VIEWS_CHANGE")).isNotNull();
	}

	@Test
	void differentLengthPeriodsAreComparedByDailyAverage() {
		S prev = new S();
		prev.views = 100;
		S cur = new S();
		cur.views = 100;
		Insights i = InsightEngine.evaluate(dash(cur, prev, 10, 5), List.of(), List.of());
		Insight v = item(i, "VIEWS_CHANGE");
		assertThat(v.observation()).contains("-50.0%").contains("일평균");
		// 같은 길이면 총량으로 비교
		assertThat(item(InsightEngine.evaluate(dash(cur, prev, 10, 10), List.of(), List.of()), "VIEWS_CHANGE")).isNull();
	}

	@Test
	void saveRatioNeedsMinimumViewsAndSuggestsOnlyBelowTwoPercent() {
		S prev = new S();
		S cur = new S();
		cur.views = InsightEngine.MIN_VIEWS_FOR_SAVE - 1;
		assertThat(limited(run(cur, prev), "SAVE_PER_VIEW").have()).isEqualTo(49);
		cur.views = 50;
		cur.saves = 0;
		Insight zero = item(run(cur, prev), "SAVE_PER_VIEW");
		assertThat(zero.observation()).contains("0건(0.0%)");
		assertThat(zero.suggestion()).isNotNull();
		cur.saves = 1;
		assertThat(item(run(cur, prev), "SAVE_PER_VIEW").suggestion()).isNull();
	}

	@Test
	void searchInflowChangeHasLowerSampleAndHigherThresholdAndNeverGuessesFromZero() {
		S prev = new S();
		S cur = new S();
		prev.ai = 19;
		cur.ai = 100;
		Insights low = run(cur, prev);
		assertThat(low.items().stream().filter(x -> x.rule().equals("SEARCH_INFLOW_CHANGE") && x.title().startsWith("AI"))).isEmpty();
		assertThat(low.limited().stream().anyMatch(x -> x.rule().equals("SEARCH_INFLOW_CHANGE") && x.title().startsWith("AI")
				&& "INSUFFICIENT_SAMPLE".equals(x.reason()) && x.have() == 19)).isTrue();
		prev.ai = 20;
		cur.ai = 26;
		assertThat(searchItem(run(cur, prev), "AI 검색")).isNotNull();
		cur.ai = 25;
		assertThat(searchItem(run(cur, prev), "AI 검색")).isNull();
		// 기준 0이면 변화율 없이 사실만, 표본 미만이면 말하지 않는다
		prev.ai = 0;
		cur.ai = 20;
		Insight fresh = searchItem(run(cur, prev), "AI 검색");
		assertThat(fresh.observation()).contains("없었고").doesNotContain("%");
		cur.ai = 19;
		assertThat(searchItem(run(cur, prev), "AI 검색")).isNull();
		// Google AI Overview를 구분할 근거가 없다는 점을 일반 검색 근거에 밝힌다
		prev.general = 40;
		cur.general = 80;
		assertThat(searchItem(run(cur, prev), "일반 검색").basis()).contains("AI 요약").contains("일반 검색에 포함");
	}

	static Insight searchItem(Insights i, String name) {
		return i.items().stream().filter(x -> x.rule().equals("SEARCH_INFLOW_CHANGE") && x.title().startsWith(name)).findFirst().orElse(null);
	}

	@Test
	void campaignComparisonNeedsSampleAndFivePointGap() {
		S s = new S();
		Dashboard d = dash(s, s, 10, 10);
		var small = new CampaignInput(1, "작은표본", rate(10, 29));
		var a = new CampaignInput(2, "A", rate(20, 100));
		var b = new CampaignInput(3, "B", rate(15, 100));
		Insights i = InsightEngine.evaluate(d, List.of(small, a, b), List.of());
		assertThat(i.limited().stream().anyMatch(x -> x.rule().equals("CAMPAIGN_CONVERSION") && x.title().contains("작은표본")
				&& "INSUFFICIENT_SAMPLE".equals(x.reason()))).isTrue();
		assertThat(i.items().stream().filter(x -> x.rule().equals("CAMPAIGN_CONVERSION"))).hasSize(2);
		Insight cmp = item(i, "CAMPAIGN_COMPARE");
		assertThat(cmp).isNotNull();
		assertThat(cmp.suggestion()).contains("원인");
		// 차이가 5%p 미만이면 비교 문장을 만들지 않는다
		var c = new CampaignInput(4, "C", rate(16, 100));
		assertThat(item(InsightEngine.evaluate(d, List.of(a, c), List.of()), "CAMPAIGN_COMPARE")).isNull();
	}

	@Test
	void versionChangeStatesObservationWithoutClaimingCausation() {
		S s = new S();
		Dashboard d = dash(s, s, 10, 10);
		VersionCompare ok = version("1.1", 30, 36, true, null, 0);
		VersionCompare thin = version("1.2", 29, 100, true, null, 0);
		VersionCompare notYet = version("1.3", 0, 0, false, "AFTER_PERIOD_NOT_COMPLETE", 0);
		VersionCompare noisy = version("1.4", 30, 36, true, null, 1);
		Insights i = InsightEngine.evaluate(d, List.of(), List.of(ok, thin, notYet, noisy));
		var versions = i.items().stream().filter(x -> x.rule().equals("VERSION_CHANGE")).toList();
		assertThat(versions).hasSize(2);
		assertThat(versions.get(0).observation()).contains("단정할 수는 없어요").contains("+20.0%");
		assertThat(versions.get(0).basis()).contains("외부 서비스의 실제 배포 시각이 아니에요");
		assertThat(versions.get(1).observation()).contains("다른 버전 기록이 1건");
		assertThat(i.limited().stream().filter(x -> x.rule().equals("VERSION_CHANGE")).map(x -> x.reason()))
			.containsExactlyInAnyOrder("INSUFFICIENT_SAMPLE", "AFTER_PERIOD_NOT_COMPLETE");
	}

	static VersionCompare version(String name, long before, long after, boolean comparable, String reason, int others) {
		Map<String, Delta> changes = new LinkedHashMap<>();
		changes.put("views", Delta.of(before, after));
		var w = new Window(D, D, null);
		return new VersionCompare(1, name, "제목", Instant.now(), D.plusDays(3), 14, comparable, reason, comparable ? w : null,
				comparable ? w : null, comparable ? changes : Map.of(), others);
	}

	@Test
	void observationsAndSuggestionsAreSeparatedAndNeverAssertCause() {
		S prev = new S();
		prev.views = 100;
		prev.ai = 40;
		S cur = new S();
		cur.views = 200;
		cur.ai = 90;
		cur.impNum = 1;
		cur.impDen = 100;
		cur.viaNum = 1;
		cur.viaDen = 100;
		cur.card = 20;
		cur.via = 10;
		cur.other = 5;
		Insights i = run(cur, prev);
		assertThat(i.items()).isNotEmpty();
		for (Insight x : i.items()) {
			// 제안은 관측 문장과 별도 필드이고, 관측 문장은 제안 어투를 쓰지 않는다
			assertThat(x.observation()).doesNotContain("해 볼 수 있어요").doesNotContain("개선하세요");
			if (x.suggestion() != null) {
				assertThat(x.suggestion()).doesNotContain("때문");
			}
			assertThat(x.observation().replace("때문이라고 단정할 수는 없어요", "")).doesNotContain("때문").doesNotContain("덕분");
		}
		assertThat(item(i, "CARD_TO_DETAIL").suggestion()).isNotNull();
		assertThat(item(i, "USAGE_PATH_SHARE").suggestion()).isNull();
		assertThat(i.thresholds().minSample()).isEqualTo(InsightEngine.MIN_SAMPLE);
	}

	@Test
	void unavailableOrUncollectedMetricsAreReportedAsLimitedNotAsZero() {
		S cur = new S();
		cur.status = "NOT_COLLECTED";
		S prev = new S();
		Insights i = run(cur, prev);
		// 미수집 값으로 비율·비중 인사이트를 만들지 않는다
		assertThat(i.items().stream().map(Insight::rule)).doesNotContain("CARD_TO_DETAIL", "DETAIL_TO_LAUNCH", "USAGE_PATH_SHARE",
				"RETURNING_SHARE", "SEARCH_INFLOW_CHANGE");
		assertThat(limited(i, "SEARCH_INFLOW_CHANGE").reason()).isEqualTo("NOT_COLLECTED");
		S old = new S();
		old.visitors = null;
		old.views = 100;
		assertThat(limited(run(old, prev), "RETURNING_SHARE").reason()).isEqualTo("OUT_OF_RETENTION");
	}

}
