package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsMetricsService.Coverage;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Figure;
import com.webter.domain.analytics.service.CreatorDashboardService.Dashboard;
import com.webter.domain.analytics.service.CreatorDashboardService.Period;
import com.webter.domain.analytics.service.CreatorReportService.SumRow;
import com.webter.domain.analytics.service.InsightEngine.CampaignInput;
import com.webter.domain.analytics.service.InsightEngine.Insights;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 기간 비교(Q357~361)·월별 추이·규칙 기반 인사이트. 기존 {@link CreatorDashboardService}의 지표 계산 경로를 두 기간에 각각 적용한다.
 * 순방문자와 전환율은 각 기간의 실제 모집단과 분자·분모로 계산하며 일별 값을 합산·평균하지 않는다. 대상은 개인 소유 서비스·컬렉션뿐이고
 * 한 기간 최대 {@value CreatorDashboardService#MAX_DAYS}일, 서비스 최대 {@value CreatorDashboardService#MAX_SERVICES}개, 월별 추이 최대
 * {@value #MAX_TREND_MONTHS}개월 제한을 유지한다. 진행 중인 기간은 오늘(KST)까지만 집계한다.
 */
@Service
@RequiredArgsConstructor
public class PeriodComparisonService {

	public static final int DEFAULT_TREND_MONTHS = 12;
	public static final int MAX_TREND_MONTHS = 24;
	/** 회원당 분당 비교 조회 한도 */
	static final int PER_MINUTE = 20;
	private static final long WINDOW_MS = 60_000L;
	private static final int CAMPAIGN_LIMIT = 10;

	/**
	 * 한 기간의 요청 범위와 실제 집계 범위. requested가 effective와 다르면 진행 중인 기간(오늘까지만 집계)이거나 동일 일수 비교로 잘린 것이다.
	 */
	public record PeriodInfo(LocalDate requestedFrom, LocalDate requestedTo, LocalDate from, LocalDate to, int days, int requestedDays,
			boolean inProgress, boolean trimmedForEqualDays) {
	}

	/** 월별 한 점. values의 키: 서비스는 views·launches·reactions·save·visitors, 컬렉션은 serviceClicks·newLikes·detailViews. */
	public record MonthPoint(String month, LocalDate from, LocalDate to, int days, boolean inProgress, Coverage coverage,
			Map<String, Figure> values) {
	}

	/** mode: PREVIOUS(직전 동일 길이) 또는 CUSTOM(두 기간 직접 선택). base는 기준(A), current는 현재(B)다. */
	public record Extras(String mode, boolean equalDays, boolean overlapping, PeriodInfo base, PeriodInfo current,
			List<MonthPoint> monthly, Insights insights, AnalyticsEventService.Context event) {

		/** 분석 이벤트 기준 비교일 때 선택한 이벤트와 비교 구간 정보를 붙인다(리포트·화면 공통). */
		public Extras withEvent(AnalyticsEventService.Context ctx) {
			return new Extras(mode, equalDays, overlapping, base, current, monthly, insights, ctx);
		}
	}

	public record Comparison(Dashboard dashboard, Extras compare, List<SumRow> rows) {
	}

	private final CreatorDashboardService dashboards;
	private final AnalyticsMetricsService metrics;
	private final CampaignMetricsService campaignMetrics;
	private final JdbcClient jdbc;

	private final Map<UUID, Deque<Long>> recent = new ConcurrentHashMap<>();

	/** 화면용 비교 조회(요청 반복 한도 적용). */
	@Transactional(readOnly = true)
	public Comparison compare(UUID viewer, String scope, List<Long> serviceIds, Long collectionId, LocalDate from, LocalDate to,
			LocalDate baseFrom, LocalDate baseTo, boolean equalDays, Integer trendMonths) {
		throttle(viewer);
		return build(viewer, scope, serviceIds, collectionId, from, to, baseFrom, baseTo, equalDays, trendMonths);
	}

	/** 한도 없이 계산한다(리포트는 자체 한도를 쓴다). 대상 권한은 대시보드 경로에서 매번 다시 확인한다. */
	@Transactional(readOnly = true)
	public Comparison build(UUID viewer, String scope, List<Long> serviceIds, Long collectionId, LocalDate from, LocalDate to,
			LocalDate baseFrom, LocalDate baseTo, boolean equalDays, Integer trendMonths) {
		if (viewer == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		boolean collection = "collection".equalsIgnoreCase(scope);
		if (!collection && !"services".equalsIgnoreCase(scope)) {
			// 프로필 방문 분석에는 새 비교 기능을 확대하지 않는다
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (collection && collectionId == null) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		int months = trendMonths == null ? DEFAULT_TREND_MONTHS : trendMonths;
		if (months < 1 || months > MAX_TREND_MONTHS) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		LocalDate reqTo = to == null ? today : to;
		LocalDate reqFrom = from == null ? reqTo.minusDays(29) : from;
		validate(reqFrom, reqTo, today);
		boolean custom = baseFrom != null || baseTo != null;
		if (custom && (baseFrom == null || baseTo == null)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		Period cur = effective(reqFrom, reqTo, today);
		Period base;
		LocalDate bReqFrom;
		LocalDate bReqTo;
		if (custom) {
			validate(baseFrom, baseTo, today);
			base = effective(baseFrom, baseTo, today);
			bReqFrom = baseFrom;
			bReqTo = baseTo;
		}
		else {
			base = CreatorDashboardService.previousOf(cur);
			bReqFrom = base.from();
			bReqTo = base.to();
		}
		boolean curTrim = false;
		boolean baseTrim = false;
		if (equalDays && cur.days() != base.days()) {
			int n = Math.min(cur.days(), base.days());
			curTrim = cur.days() > n;
			baseTrim = base.days() > n;
			cur = new Period(cur.from(), cur.from().plusDays(n - 1L), n);
			base = new Period(base.from(), base.from().plusDays(n - 1L), n);
		}
		boolean overlapping = !cur.from().isAfter(base.to()) && !base.from().isAfter(cur.to());
		Dashboard d = collection ? dashboards.collection(viewer, collectionId, cur, base) : dashboards.services(viewer, serviceIds, cur, base);
		boolean hasData = d.current() != null || d.collection() != null;
		List<SumRow> rows = hasData ? CreatorReportService.summary(d) : List.of();
		List<MonthPoint> monthly = List.of();
		Insights insights = InsightEngine.evaluate(d, List.of(), List.of());
		if (hasData) {
			monthly = collection ? collectionTrend(d.collection().collectionId(), months, today)
					: serviceTrend(d.targets().stream().map(CreatorDashboardService.TargetService::id).toList(), months, today);
			if (!collection) {
				List<Long> ids = d.targets().stream().map(CreatorDashboardService.TargetService::id).toList();
				insights = InsightEngine.evaluate(d, campaigns(viewer, ids, cur), versions(viewer, ids, cur));
			}
		}
		var extras = new Extras(custom ? "CUSTOM" : "PREVIOUS", equalDays, overlapping,
				new PeriodInfo(bReqFrom, bReqTo, base.from(), base.to(), base.days(), days(bReqFrom, bReqTo), bReqTo.isAfter(today), baseTrim),
				new PeriodInfo(reqFrom, reqTo, cur.from(), cur.to(), cur.days(), days(reqFrom, reqTo), reqTo.isAfter(today), curTrim),
				monthly, insights, null);
		return new Comparison(d, extras, rows);
	}

	private static int days(LocalDate from, LocalDate to) {
		return (int) (to.toEpochDay() - from.toEpochDay()) + 1;
	}

	/** 시작일이 오늘 이후이거나 종료일이 시작일보다 앞서거나 366일을 넘는 요청 범위는 거절한다. 종료일이 오늘 이후인 것(진행 중인 월 등)은 허용한다. */
	private static void validate(LocalDate from, LocalDate to, LocalDate today) {
		if (to.isBefore(from) || from.isAfter(today) || days(from, to) > CreatorDashboardService.MAX_DAYS) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
	}

	private static Period effective(LocalDate from, LocalDate to, LocalDate today) {
		LocalDate end = to.isAfter(today) ? today : to;
		return new Period(from, end, days(from, end));
	}

	private void throttle(UUID viewer) {
		if (viewer == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		long now = System.currentTimeMillis();
		if (recent.size() > 5_000) {
			recent.entrySet().removeIf(e -> e.getValue().isEmpty() || now - e.getValue().peekLast() > WINDOW_MS);
		}
		boolean[] allowed = { true };
		recent.compute(viewer, (k, q) -> {
			Deque<Long> dq = q == null ? new ArrayDeque<>() : q;
			while (!dq.isEmpty() && now - dq.peekFirst() > WINDOW_MS) {
				dq.pollFirst();
			}
			if (dq.size() >= PER_MINUTE) {
				allowed[0] = false;
			}
			else {
				dq.addLast(now);
			}
			return dq;
		});
		if (!allowed[0]) {
			throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
		}
	}

	// ---------------------------------------------------------------------------------------------------------------
	// 인사이트 입력
	// ---------------------------------------------------------------------------------------------------------------

	private List<CampaignInput> campaigns(UUID viewer, List<Long> serviceIds, Period cur) {
		List<long[]> ids = new ArrayList<>();
		List<String> names = new ArrayList<>();
		jdbc.sql("""
				SELECT campaign_id, name FROM campaigns WHERE owner_user_id = :u AND service_id IN (:ids)
				ORDER BY campaign_id DESC LIMIT :n""")
			.param("u", viewer)
			.param("ids", serviceIds)
			.param("n", CAMPAIGN_LIMIT)
			.query((rs, i) -> {
				ids.add(new long[] { rs.getLong(1) });
				names.add(rs.getString(2));
				return null;
			})
			.list();
		List<CampaignInput> out = new ArrayList<>();
		for (int i = 0; i < ids.size(); i++) {
			try {
				out.add(new CampaignInput(ids.get(i)[0], names.get(i),
						campaignMetrics.read(viewer, ids.get(i)[0], cur.from(), cur.to()).total().conversion()));
			}
			catch (BusinessException e) {
				// 읽을 수 없는 캠페인은 인사이트에서 제외한다
			}
		}
		return out;
	}

	/** 서비스 하나를 분석할 때만 현재 기간 안에 기록된 버전 변경 전후(14일)를 인사이트에 쓴다. */
	private List<CreatorDashboardService.VersionCompare> versions(UUID viewer, List<Long> ids, Period cur) {
		if (ids.size() != 1) {
			return List.of();
		}
		return dashboards.versions(viewer, ids.get(0), 14)
			.stream()
			.filter(v -> !v.changeDate().isBefore(cur.from()) && !v.changeDate().isAfter(cur.to()))
			.toList();
	}

	// ---------------------------------------------------------------------------------------------------------------
	// 월별 추이(최근 N개월, 진행 중인 달은 오늘까지)
	// ---------------------------------------------------------------------------------------------------------------

	List<MonthPoint> serviceTrend(List<Long> ids, int months, LocalDate today) {
		YearMonth first = YearMonth.from(today).minusMonths(months - 1L);
		var official = metrics.officialDaily(ids, first.atDay(1), today);
		var reactions = metrics.reactionDaily(ids, first.atDay(1), today);
		List<MonthPoint> out = new ArrayList<>();
		for (YearMonth ym = first; !ym.isAfter(YearMonth.from(today)); ym = ym.plusMonths(1)) {
			LocalDate from = ym.atDay(1);
			LocalDate to = ym.atEndOfMonth().isAfter(today) ? today : ym.atEndOfMonth();
			long views = 0;
			long launches = 0;
			long all = 0;
			long save = 0;
			for (var byDay : official.values()) {
				for (var en : byDay.entrySet()) {
					if (inRange(en.getKey(), from, to)) {
						views += en.getValue()[0];
						launches += en.getValue()[1];
					}
				}
			}
			for (var byDay : reactions.values()) {
				for (var en : byDay.entrySet()) {
					if (inRange(en.getKey(), from, to)) {
						long[] v = en.getValue();
						all += v[0] + v[1] + v[2] + v[3];
						save += v[2];
					}
				}
			}
			Coverage coverage = metrics.coverage(from, to, today);
			Figure visitors = "NOT_COLLECTED".equals(coverage.status()) ? new Figure("NOT_COLLECTED", null, "NOT_COLLECTED")
					: metrics.uniqueVisitorsFigure(ids, from, to, coverage.status());
			Map<String, Figure> values = new LinkedHashMap<>();
			values.put("views", Figure.of("READY", views));
			values.put("launches", Figure.of("READY", launches));
			values.put("reactions", Figure.of("READY", all));
			values.put("save", Figure.of("READY", save));
			values.put("visitors", visitors);
			out.add(new MonthPoint(ym.toString(), from, to, days(from, to), ym.atEndOfMonth().isAfter(today), coverage, values));
		}
		return out;
	}

	List<MonthPoint> collectionTrend(long collectionId, int months, LocalDate today) {
		YearMonth first = YearMonth.from(today).minusMonths(months - 1L);
		LocalDate floor = today.minusDays(CreatorDashboardService.CLICK_RETENTION_DAYS);
		List<MonthPoint> out = new ArrayList<>();
		for (YearMonth ym = first; !ym.isAfter(YearMonth.from(today)); ym = ym.plusMonths(1)) {
			LocalDate from = ym.atDay(1);
			LocalDate to = ym.atEndOfMonth().isAfter(today) ? today : ym.atEndOfMonth();
			Timestamp s = Timestamp.from(from.atStartOfDay(AnalyticsJobs.KST).toInstant());
			Timestamp e = Timestamp.from(to.plusDays(1).atStartOfDay(AnalyticsJobs.KST).toInstant());
			long likes = jdbc.sql("SELECT count(*) FROM collection_likes WHERE collection_id = :c AND created_at >= :s AND created_at < :e")
				.param("c", collectionId)
				.param("s", s)
				.param("e", e)
				.query(Long.class)
				.single();
			Figure clicks;
			if (to.isBefore(floor)) {
				clicks = new Figure("UNAVAILABLE", null, "RETENTION_EXPIRED");
			}
			else {
				long n = jdbc.sql("""
						SELECT count(*) FROM collection_service_clicks WHERE collection_id = :c AND counted AND created_at >= :s AND created_at < :e""")
					.param("c", collectionId)
					.param("s", s)
					.param("e", e)
					.query(Long.class)
					.single();
				clicks = Figure.of(from.isBefore(floor) ? "PARTIAL" : "READY", n);
			}
			Coverage coverage = metrics.coverage(from, to, today);
			Figure views;
			if ("NOT_COLLECTED".equals(coverage.status())) {
				views = new Figure("NOT_COLLECTED", null, "NOT_COLLECTED");
			}
			else {
				views = Figure.of(coverage.status(), jdbc.sql("""
						SELECT count(*) FROM analytics_facts WHERE metric = 'collection_viewed' AND target_type = 'COLLECTION'
						  AND target_id = :id AND occurred_at >= :s AND occurred_at < :e""")
					.param("id", Long.toString(collectionId))
					.param("s", s)
					.param("e", e)
					.query(Long.class)
					.single());
			}
			Map<String, Figure> values = new LinkedHashMap<>();
			values.put("serviceClicks", clicks);
			values.put("newLikes", Figure.of("READY", likes));
			values.put("detailViews", views);
			out.add(new MonthPoint(ym.toString(), from, to, days(from, to), ym.atEndOfMonth().isAfter(today), coverage, values));
		}
		return out;
	}

	private static boolean inRange(LocalDate d, LocalDate from, LocalDate to) {
		return !d.isBefore(from) && !d.isAfter(to);
	}

}
