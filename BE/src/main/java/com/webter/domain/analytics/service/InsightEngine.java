package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsMetricsService.Figure;
import com.webter.domain.analytics.service.AnalyticsMetricsService.GroupRow;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Rate;
import com.webter.domain.analytics.service.CreatorDashboardService.Dashboard;
import com.webter.domain.analytics.service.CreatorDashboardService.VersionCompare;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 규칙 기반 성과 인사이트(Q362~364). 외부 LLM·별도 AI 서버를 쓰지 않고 이미 계산된 지표만 규칙으로 문장화한다.
 * 관측 사실(observation)과 개선 제안(suggestion)을 분리하며, 원인·인과를 단정하지 않는다. 표본이 부족하면 문장을 만들지 않고 제한 사유(limited)만 낸다.
 *
 * <p>
 * 임계값(개발자 재량, 근거):
 * <ul>
 * <li>{@value #MIN_SAMPLE}: 비율·변화율의 분모(또는 기준 기간 건수) 최소 표본. 30 미만에서는 건수 하나가 비율을 3%p 이상 흔들어 해석이 불안정하다.</li>
 * <li>{@value #MIN_VIEWS_FOR_SAVE}: 조회 대비 저장 비율의 최소 조회 수. 저장은 조회보다 드문 행동이라 더 큰 표본을 요구한다.</li>
 * <li>{@value #MIN_SEARCH_VISITS}·{@value #SEARCH_CHANGE_THRESHOLD}: 검색 유입은 전체 방문의 일부라 표본을 낮추고 변동이 큰 만큼 변화율 기준을 높였다.</li>
 * <li>변화율 {@value #CHANGE_THRESHOLD}(±20%): 기간 길이가 같아도 일상적인 변동(요일·시기)이 이 안쪽에서 흔하므로 그 이상일 때만 알린다. 경계값은 포함한다.</li>
 * <li>제안 조건: 카드→상세 {@value #LOW_TRANSITION}, 상세→이용 {@value #LOW_CONVERSION}, 조회 대비 저장 {@value #LOW_SAVE} 미만일 때만 점검 제안을 붙인다. 이는 판정이 아니라 점검 시작점이다.</li>
 * </ul>
 */
public final class InsightEngine {

	public static final int MIN_SAMPLE = 30;
	public static final int MIN_VIEWS_FOR_SAVE = 50;
	public static final int MIN_SEARCH_VISITS = 20;
	public static final double CHANGE_THRESHOLD = 0.20;
	public static final double SEARCH_CHANGE_THRESHOLD = 0.30;
	static final double LOW_TRANSITION = 0.10;
	static final double LOW_CONVERSION = 0.10;
	static final double LOW_SAVE = 0.02;
	static final double CAMPAIGN_GAP = 0.05;
	private static final double EPS = 1e-9;

	/** 관측 사실과 개선 제안을 분리한다. suggestion이 null이면 제안이 없다. basis는 계산에 쓴 분자·분모·기간이다. */
	public record Insight(String rule, String title, String observation, String suggestion, String basis) {
	}

	/** 표본 부족·미수집 등으로 인사이트를 만들지 않은 규칙. have·need는 표본 건수(있을 때). */
	public record Limited(String rule, String title, String reason, Long have, Long need) {
	}

	public record Thresholds(int minSample, double changeThreshold, int minViewsForSave, int minSearchVisits,
			double searchChangeThreshold) {
	}

	public record Insights(List<Insight> items, List<Limited> limited, Thresholds thresholds) {
	}

	/** 캠페인 전환(이용하기 클릭 ÷ 유입 세션). */
	public record CampaignInput(long id, String name, Rate conversion) {
	}

	private final List<Insight> items = new ArrayList<>();
	private final List<Limited> limited = new ArrayList<>();

	private InsightEngine() {
	}

	public static Insights evaluate(Dashboard d, List<CampaignInput> campaigns, List<VersionCompare> versions) {
		InsightEngine e = new InsightEngine();
		if (d.current() != null && d.previous() != null) {
			e.services(d, campaigns, versions);
		}
		else if (d.collection() != null) {
			e.collection(d);
		}
		return new Insights(List.copyOf(e.items), List.copyOf(e.limited),
				new Thresholds(MIN_SAMPLE, CHANGE_THRESHOLD, MIN_VIEWS_FOR_SAVE, MIN_SEARCH_VISITS, SEARCH_CHANGE_THRESHOLD));
	}

	// ---------------------------------------------------------------------------------------------------------------

	private void services(Dashboard d, List<CampaignInput> campaigns, List<VersionCompare> versions) {
		var cur = d.current();
		var prev = d.previous();
		var detail = cur.metrics().detail();
		int curDays = d.period().days();
		int prevDays = d.previousPeriod().days();

		rateRule("CARD_TO_DETAIL", "카드 노출 대비 상세 이동", cur.impressions().detailTransition(), LOW_TRANSITION,
				"카드가 노출된 %d개 (세션, 서비스) 중 %d개(%s)에서 같은 세션에 상세 방문이 있었어요.",
				"카드의 대표 이미지·한 줄 소개·태그가 서비스 내용을 충분히 전달하는지 점검해 볼 수 있어요.");
		rateRule("DETAIL_TO_LAUNCH", "상세 조회 대비 이용하기 클릭", detail.viaDetailConversion(), LOW_CONVERSION,
				"상세를 방문한 %d개 (세션, 서비스) 중 %d개(%s)에서 상세 방문 뒤 이용하기 클릭이 있었어요.",
				"상세 화면의 소개·스크린샷·이용하기 버튼 위치를 점검해 볼 수 있어요.");
		pathShare(detail.firstValidLaunchPairsByPath());
		returning(cur.visitors());
		savePerView(cur.metrics().official().views(), cur.reactions().save().added());
		campaigns(campaigns);
		versions(versions);

		changeRule("VIEWS_CHANGE", "상세 조회(공식) 변화", longFigure(cur.metrics().official().views()),
				longFigure(prev.metrics().official().views()), curDays, prevDays, "상세 조회");
		changeRule("LAUNCH_CHANGE", "이용하기 클릭 수(공식) 변화", longFigure(cur.metrics().official().launches()),
				longFigure(prev.metrics().official().launches()), curDays, prevDays, "이용하기 클릭");
		changeRule("SAVE_CHANGE", "신규 저장 변화", longFigure(cur.reactions().save().added()),
				longFigure(prev.reactions().save().added()), curDays, prevDays, "신규 저장");
		changeRule("VISITOR_CHANGE", "순방문자 변화", detail.detailVisitors(), prev.metrics().detail().detailVisitors(),
				curDays, prevDays, "순방문자");
		searchChange(cur.sources().groups(), prev.sources().groups(), cur.sources().status(), prev.sources().status(), curDays, prevDays);
	}

	private void collection(Dashboard d) {
		var c = d.collection();
		int curDays = d.period().days();
		int prevDays = d.previousPeriod().days();
		changeRule("LIKES_CHANGE", "컬렉션 신규 좋아요 변화", longFigure(c.newLikes()), longFigure(c.previousNewLikes()), curDays,
				prevDays, "신규 좋아요");
		if ("READY".equals(c.clickStatus())) {
			changeRule("CLICKS_CHANGE", "포함 서비스 상세 이동 변화", longFigure(c.serviceClicks()), longFigure(c.previousServiceClicks()),
					curDays, prevDays, "포함 서비스 상세 이동");
		}
		else {
			limited.add(new Limited("CLICKS_CHANGE", "포함 서비스 상세 이동 변화", "RETENTION_PARTIAL", null, null));
		}
	}

	// ---------------------------------------------------------------------------------------------------------------

	private void rateRule(String rule, String title, Rate r, double low, String observationFormat, String suggestion) {
		if (r == null || r.numerator() == null || r.denominator() == null) {
			limited.add(new Limited(rule, title, r == null ? "NOT_COLLECTED" : reason(r.status()), null, null));
			return;
		}
		if (r.denominator() < MIN_SAMPLE) {
			limited.add(new Limited(rule, title, "INSUFFICIENT_SAMPLE", r.denominator(), (long) MIN_SAMPLE));
			return;
		}
		double rate = (double) r.numerator() / r.denominator();
		items.add(new Insight(rule, title, String.format(Locale.ROOT, observationFormat, r.denominator(), r.numerator(), pct(rate)),
				rate < low ? suggestion : null, r.numerator() + " / " + r.denominator() + " (현재 기간, 최소 표본 " + MIN_SAMPLE + ")"));
	}

	private void pathShare(java.util.Map<String, Figure> paths) {
		String rule = "USAGE_PATH_SHARE";
		String title = "카드 직접 이용과 상세 경유 이용 비중";
		long card = 0;
		long via = 0;
		long other = 0;
		for (String k : List.of("CARD_DIRECT", "VIA_DETAIL", "OTHER", "UNKNOWN")) {
			Figure f = paths == null ? null : paths.get(k);
			if (f == null || f.value() == null) {
				limited.add(new Limited(rule, title, f == null ? "NOT_COLLECTED" : reason(f.status()), null, null));
				return;
			}
			switch (k) {
				case "CARD_DIRECT" -> card = f.value();
				case "VIA_DETAIL" -> via = f.value();
				default -> other += f.value();
			}
		}
		long total = card + via + other;
		if (total < MIN_SAMPLE) {
			limited.add(new Limited(rule, title, "INSUFFICIENT_SAMPLE", total, (long) MIN_SAMPLE));
			return;
		}
		items.add(new Insight(rule, title,
				String.format(Locale.ROOT, "최초 유효 이용 %d건 중 카드에서 바로 이용 %s, 상세 확인 후 이용 %s, 기타·미확인 %s예요.", total,
						pct((double) card / total), pct((double) via / total), pct((double) other / total)),
				null, "카드 " + card + " · 상세 경유 " + via + " · 기타·미확인 " + other + " (분모: 네 경로 합 " + total + ")"));
	}

	private void returning(AnalyticsMetricsService.Visitors v) {
		String rule = "RETURNING_SHARE";
		String title = "재방문 비중";
		if (v == null || v.total() == null || v.total().value() == null || v.returningVisitors() == null
				|| v.returningVisitors().value() == null) {
			Figure f = v == null ? null : v.total();
			limited.add(new Limited(rule, title, f == null ? "NOT_COLLECTED" : figReason(f), null, null));
			return;
		}
		long total = v.total().value();
		if (total < MIN_SAMPLE) {
			limited.add(new Limited(rule, title, "INSUFFICIENT_SAMPLE", total, (long) MIN_SAMPLE));
			return;
		}
		long again = v.returningVisitors().value();
		items.add(new Insight(rule, title, String.format(Locale.ROOT,
				"순방문자 %d명 중 기간 시작 전에도 이 서비스 상세를 방문한 재방문자는 %d명(%s)이에요.", total, again, pct((double) again / total)),
				null, again + " / " + total + " (중복 제거 순방문자)"));
	}

	private void savePerView(long views, long saves) {
		String rule = "SAVE_PER_VIEW";
		String title = "조회 대비 저장 비율";
		if (views < MIN_VIEWS_FOR_SAVE) {
			limited.add(new Limited(rule, title, "INSUFFICIENT_SAMPLE", views, (long) MIN_VIEWS_FOR_SAVE));
			return;
		}
		double rate = (double) saves / views;
		items.add(new Insight(rule, title,
				String.format(Locale.ROOT, "상세 조회(공식) %d건 대비 신규 저장은 %d건(%s)이에요.", views, saves, pct(rate)),
				rate < LOW_SAVE ? "저장하고 싶은 이유(활용 사례·업데이트 소식 등)가 상세 화면에서 잘 보이는지 점검해 볼 수 있어요." : null,
				saves + " / " + views + " (최소 조회 " + MIN_VIEWS_FOR_SAVE + ")"));
	}

	private void campaigns(List<CampaignInput> campaigns) {
		List<CampaignInput> ok = new ArrayList<>();
		for (CampaignInput c : campaigns) {
			String title = "캠페인 '" + c.name() + "' 전환";
			Rate r = c.conversion();
			if (r == null || r.numerator() == null || r.denominator() == null) {
				limited.add(new Limited("CAMPAIGN_CONVERSION", title, r == null ? "NOT_COLLECTED" : reason(r.status()), null, null));
			}
			else if (r.denominator() < MIN_SAMPLE) {
				limited.add(new Limited("CAMPAIGN_CONVERSION", title, "INSUFFICIENT_SAMPLE", r.denominator(), (long) MIN_SAMPLE));
			}
			else {
				ok.add(c);
				items.add(new Insight("CAMPAIGN_CONVERSION", title, String.format(Locale.ROOT,
						"유입 세션 %d개 중 %d개(%s)에서 이용하기 클릭이 있었어요.", r.denominator(), r.numerator(),
						pct((double) r.numerator() / r.denominator())), null,
						r.numerator() + " / " + r.denominator() + " (캠페인 유입 세션 기준)"));
			}
		}
		if (ok.size() >= 2) {
			CampaignInput hi = ok.get(0);
			CampaignInput lo = ok.get(0);
			for (CampaignInput c : ok) {
				if (rate(c) > rate(hi)) {
					hi = c;
				}
				if (rate(c) < rate(lo)) {
					lo = c;
				}
			}
			if (rate(hi) - rate(lo) + EPS >= CAMPAIGN_GAP) {
				items.add(new Insight("CAMPAIGN_COMPARE", "캠페인 간 전환 차이", String.format(Locale.ROOT,
						"표본 기준을 넘은 캠페인 중 '%s'는 %s, '%s'는 %s로 차이가 있어요.", hi.name(), pct(rate(hi)), lo.name(), pct(rate(lo))),
						"전환율이 높은 캠페인의 홍보 문구·게시 위치를 참고해 볼 수 있어요. 캠페인마다 유입 대상이 달라 차이의 원인은 알 수 없어요.",
						"최소 표본 " + MIN_SAMPLE + "개 유입 세션, 차이 기준 " + pct(CAMPAIGN_GAP) + "p"));
			}
		}
	}

	private static double rate(CampaignInput c) {
		return (double) c.conversion().numerator() / c.conversion().denominator();
	}

	private void versions(List<VersionCompare> versions) {
		for (VersionCompare v : versions) {
			String title = "버전 " + v.version() + " 기록 전후 변화";
			if (!v.comparable()) {
				limited.add(new Limited("VERSION_CHANGE", title, v.reason() == null ? "NOT_COMPARABLE" : v.reason(), null, null));
				continue;
			}
			List<String> parts = new ArrayList<>();
			long maxBase = 0;
			for (var en : v.changes().entrySet()) {
				var delta = en.getValue();
				String label = switch (en.getKey()) {
					case "views" -> "상세 조회";
					case "launches" -> "이용하기 클릭";
					case "save" -> "신규 저장";
					default -> null;
				};
				if (label == null || delta.before() < MIN_SAMPLE || delta.pct() == null || Math.abs(delta.pct()) + EPS < CHANGE_THRESHOLD) {
					continue;
				}
				maxBase = Math.max(maxBase, delta.before());
				parts.add(label + " " + signed(delta.pct()) + "(" + delta.before() + " → " + delta.after() + ")");
			}
			if (v.changes().get("views") != null && v.changes().get("views").before() < MIN_SAMPLE) {
				limited.add(new Limited("VERSION_CHANGE", title, "INSUFFICIENT_SAMPLE", v.changes().get("views").before(), (long) MIN_SAMPLE));
				continue;
			}
			if (parts.isEmpty()) {
				continue;
			}
			String note = v.otherVersionsInWindows() > 0 ? " 같은 기간에 다른 버전 기록이 " + v.otherVersionsInWindows() + "건 더 있어 구분할 수 없어요." : "";
			items.add(new Insight("VERSION_CHANGE", title,
					"WEBTER에 버전이 기록된 날(" + v.changeDate() + ") 전 " + v.windowDays() + "일과 후 " + v.windowDays() + "일을 비교하면 "
							+ String.join(", ", parts) + " 변화가 관찰됐어요. 이 변화가 버전 변경 때문이라고 단정할 수는 없어요." + note,
					"같은 시기의 홍보·노출 위치·계절 요인도 함께 확인해 볼 수 있어요.",
					"기록 시각은 외부 서비스의 실제 배포 시각이 아니에요. 변경 당일은 제외, 표본 기준 " + MIN_SAMPLE + "건, 변화 기준 ±"
							+ pct(CHANGE_THRESHOLD)));
		}
	}

	/** 두 기간 비교. 길이가 다르면 일평균으로 비교하며, 기준 기간 건수가 최소 표본 미만이면 제한한다. */
	private void changeRule(String rule, String title, Figure cur, Figure prev, int curDays, int prevDays, String label) {
		if (cur == null || prev == null || cur.value() == null || prev.value() == null) {
			Figure missing = cur == null || cur.value() == null ? cur : prev;
			limited.add(new Limited(rule, title, missing == null ? "NOT_COLLECTED" : figReason(missing), null, null));
			return;
		}
		long c = cur.value();
		long p = prev.value();
		if (p < MIN_SAMPLE) {
			limited.add(new Limited(rule, title, "INSUFFICIENT_SAMPLE", p, (long) MIN_SAMPLE));
			return;
		}
		boolean avg = curDays != prevDays;
		double a = avg ? (double) c / curDays : c;
		double b = avg ? (double) p / prevDays : p;
		double change = (a - b) / b;
		if (Math.abs(change) + EPS < CHANGE_THRESHOLD) {
			return;
		}
		String how = avg ? "기간 길이가 달라 일평균으로 비교했어요(" + round1(b) + " → " + round1(a) + "). " : "";
		items.add(new Insight(rule, title,
				String.format(Locale.ROOT, "현재 기간의 %s은(는) 기준 기간(%d건) 대비 %s 변화했어요(%d건). %s", label, p, signed(change), c, how).trim(),
				null, "기준 기간 " + p + "건(최소 표본 " + MIN_SAMPLE + "), 변화 기준 ±" + pct(CHANGE_THRESHOLD) + ". 관찰된 차이이며 원인은 알 수 없어요."));
	}

	private void searchChange(List<GroupRow> cur, List<GroupRow> prev, String curStatus, String prevStatus, int curDays, int prevDays) {
		String rule = "SEARCH_INFLOW_CHANGE";
		String title = "검색 유입 변화";
		if ("NOT_COLLECTED".equals(curStatus) || "NOT_COLLECTED".equals(prevStatus)) {
			limited.add(new Limited(rule, title, "NOT_COLLECTED", null, null));
			return;
		}
		for (String cat : List.of(SourceCatalog.AI_SEARCH, SourceCatalog.GENERAL_SEARCH)) {
			String name = SourceCatalog.AI_SEARCH.equals(cat) ? "AI 검색" : "일반 검색";
			String t = name + " 유입 변화";
			long c = events(cur, cat);
			long p = events(prev, cat);
			String basis = "상세 방문 기준(동의 기반), 최소 " + MIN_SEARCH_VISITS + "건, 변화 기준 ±" + pct(SEARCH_CHANGE_THRESHOLD)
					+ ". Referrer·허용 파라미터로 확인된 출처만 분류하며 확인할 수 없는 유입은 포함하지 않아요."
					+ (SourceCatalog.GENERAL_SEARCH.equals(cat) ? " Google 검색 결과의 AI 요약 유입은 일반 검색과 구분되지 않아 일반 검색에 포함돼요." : "");
			if (p == 0) {
				if (c >= MIN_SEARCH_VISITS) {
					items.add(new Insight(rule, t, "기준 기간에는 " + name + " 유입이 없었고 현재 기간에 " + c + "건이 있었어요(변화율은 계산하지 않아요).", null, basis));
				}
				else if (c > 0) {
					limited.add(new Limited(rule, t, "INSUFFICIENT_SAMPLE", c, (long) MIN_SEARCH_VISITS));
				}
				continue;
			}
			if (p < MIN_SEARCH_VISITS) {
				limited.add(new Limited(rule, t, "INSUFFICIENT_SAMPLE", p, (long) MIN_SEARCH_VISITS));
				continue;
			}
			boolean avg = curDays != prevDays;
			double a = avg ? (double) c / curDays : c;
			double b = avg ? (double) p / prevDays : p;
			double change = (a - b) / b;
			if (Math.abs(change) + EPS >= SEARCH_CHANGE_THRESHOLD) {
				items.add(new Insight(rule, t, String.format(Locale.ROOT, "%s을(를) 통한 상세 방문이 기준 기간(%d건) 대비 %s 변화했어요(%d건).%s", name, p,
						signed(change), c, avg ? " 기간 길이가 달라 일평균으로 비교했어요." : ""), null, basis));
			}
		}
	}

	private static long events(List<GroupRow> rows, String category) {
		return rows == null ? 0 : rows.stream().filter(r -> r.category().equals(category)).mapToLong(GroupRow::events).sum();
	}

	// ---------------------------------------------------------------------------------------------------------------

	private static Figure longFigure(long v) {
		return Figure.of("READY", v);
	}

	private static String reason(String status) {
		return "NOT_COLLECTED".equals(status) ? "NOT_COLLECTED" : "UNAVAILABLE";
	}

	private static String figReason(Figure f) {
		if (f.reason() != null && f.reason().startsWith("RAW_EXPIRED")) {
			return "OUT_OF_RETENTION";
		}
		return reason(f.status());
	}

	static String pct(double v) {
		return String.format(Locale.ROOT, "%.1f%%", v * 100);
	}

	static String signed(double v) {
		return String.format(Locale.ROOT, "%+.1f%%", v * 100);
	}

	private static String round1(double v) {
		return String.format(Locale.ROOT, "%.1f", v);
	}

}
