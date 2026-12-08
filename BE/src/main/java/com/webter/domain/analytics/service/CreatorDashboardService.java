package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsMetricsService.Distribution;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Impressions;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Metrics;
import com.webter.domain.analytics.service.AnalyticsMetricsService.ProfileDay;
import com.webter.domain.analytics.service.AnalyticsMetricsService.ProfileSnapshot;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Reactions;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Sources;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Totals;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Visitors;
import com.webter.domain.analytics.service.AnalyticsTargets.Type;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 개인 성과 분석 대시보드(P1-4). 개인 소유(팀 소유 아님) 서비스와 컬렉션만 대상이며, 팀 소유 자산의 상세 분석은 제공하지 않는다(Q202 보류).
 * 모든 지표는 {@link AnalyticsMetricsService}의 계산 경로를 쓰고, PDF·CSV도 이 서비스의 결과를 그대로 쓴다.
 * 서비스 범위의 컬렉션 유입은 유입 경로 항목으로만 보여 주고 합계에 다시 더하지 않는다. 컬렉션 범위는 해당 컬렉션을 경유한 성과만 보여 주며
 * 포함된 서비스(타인 서비스 포함)의 전체 성과는 열람하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class CreatorDashboardService {

	public static final int MAX_DAYS = 366;
	public static final int MAX_SERVICES = 100;
	/** 컬렉션 서비스 이동 원본(collection_service_clicks)의 보관 일수. 이보다 오래된 기간은 일부만 남는다. */
	static final int CLICK_RETENTION_DAYS = 90;
	public static final List<Integer> VERSION_WINDOWS = List.of(7, 14, 30);

	/** registeredDate는 서비스 등록일(KST)이다. 그 이전 날짜에는 실제 성과 데이터가 없어 0건이 아니라 "집계 없음"이다. */
	public record TargetService(long id, String name, String visibility, LocalDate registeredDate) {
	}

	public record TargetCollection(long id, String title, String visibility, int serviceCount, int othersServiceCount) {
	}

	public record Targets(List<TargetService> services, List<TargetCollection> collections, boolean hasTeamAssets) {
	}

	public record Period(LocalDate from, LocalDate to, int days) {
	}

	public record Snapshot(Metrics metrics, Reactions reactions, Impressions impressions, Visitors visitors, Sources sources) {
	}

	public record DayRow(LocalDate day, String detailStatus, long views, long launches, long recommend, long notRecommend,
			long save, long review, Long detailVisits, Long detailVisitors) {
	}

	public record Series(List<DayRow> daily, Distribution distribution) {
	}

	/** 서비스별 비교용 가산 지표. 비가산 지표(순방문자·전환율)는 서비스별로 합치거나 평균하지 않으므로 넣지 않는다. */
	public record ServiceRow(long serviceId, String name, long views, long launches, long reactionsAdded, Long detailVisits) {
	}

	public record Marker(long serviceId, String serviceName, long versionId, String version, String title, Instant at,
			LocalDate date) {
	}

	public record ItemRow(long serviceId, String name, boolean mine, long viaClicks, long previousViaClicks) {
	}

	public record ClickDay(LocalDate day, long clicks) {
	}

	public record CollectionPart(long collectionId, String title, String visibility, long likesTotal, long newLikes,
			long previousNewLikes, long serviceClicks, long previousServiceClicks, String clickStatus, String viewsStatus,
			Long detailViews, Long detailVisitors, String detailVisitorsReason, String savesStatus, List<ItemRow> items,
			List<ClickDay> dailyClicks, AnalyticsMetricsService.Coverage coverage) {
	}

	/** 개인 프로필 방문 분석. current·previous는 선택 기간과 직전 동일 길이 기간이다. */
	public record ProfilePart(ProfileSnapshot current, ProfileSnapshot previous, List<ProfileDay> daily) {
	}

	public record Dashboard(String scope, Period period, Period previousPeriod, List<TargetService> targets,
			Snapshot current, Snapshot previous, Series series, List<ServiceRow> perService, List<Marker> versionMarkers,
			CollectionPart collection, Instant generatedAt, Instant lastAggregatedAt, ProfilePart profile) {
	}

	public record Delta(long before, long after, long diff, Double pct) {
		static Delta of(long before, long after) {
			return new Delta(before, after, after - before, before == 0 ? null : (double) (after - before) / before);
		}
	}

	public record Window(LocalDate from, LocalDate to, Totals totals) {
	}

	/**
	 * 버전 기록 시점(WEBTER에 기록된 시각) 전후 비교. 변경 당일은 양쪽에서 제외한다. 변화는 관찰된 차이이며 변경 때문이라고 단정하지 않는다.
	 * comparable이 false이면(전후 기간이 같은 길이로 모두 지나지 않았거나 서비스 등록 전 기간 포함) 수치를 계산하지 않는다.
	 */
	public record VersionCompare(long versionId, String version, String title, Instant changedAt, LocalDate changeDate,
			int windowDays, boolean comparable, String reason, Window before, Window after, Map<String, Delta> changes,
			int otherVersionsInWindows) {
	}

	private final JdbcClient jdbc;
	private final AnalyticsMetricsService metrics;
	private final AnalyticsTargets targets;

	@Transactional(readOnly = true)
	public Targets targets(UUID viewer) {
		requireMember(viewer);
		List<TargetService> services = jdbc.sql("""
				SELECT service_id, name, visibility_status, (created_at AT TIME ZONE 'Asia/Seoul')::date FROM services WHERE owner_id = :u AND team_id IS NULL
				ORDER BY created_at DESC, service_id DESC""")
			.param("u", viewer)
			.query((rs, i) -> new TargetService(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class)))
			.list();
		List<TargetCollection> collections = jdbc.sql("""
				SELECT c.collection_id, c.title, c.visibility, count(i.service_id),
				       count(i.service_id) FILTER (WHERE s.owner_id IS DISTINCT FROM :u OR s.team_id IS NOT NULL)
				FROM collections c
				LEFT JOIN collection_items i ON i.collection_id = c.collection_id
				LEFT JOIN services s ON s.service_id = i.service_id
				WHERE c.owner_user_id = :u GROUP BY c.collection_id, c.title, c.visibility
				ORDER BY c.created_at DESC, c.collection_id DESC""")
			.param("u", viewer)
			.query((rs, i) -> new TargetCollection(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5)))
			.list();
		boolean team = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM team_members m WHERE m.user_id = :u AND (
				  EXISTS (SELECT 1 FROM services s WHERE s.team_id = m.team_id)
				  OR EXISTS (SELECT 1 FROM collections c WHERE c.owner_team_id = m.team_id)))""")
			.param("u", viewer)
			.query(Boolean.class)
			.single();
		return new Targets(services, collections, team);
	}

	/** 개인 소유 서비스 대시보드. serviceIds가 비어 있으면 개인 소유 서비스 전체다. */
	@Transactional(readOnly = true)
	public Dashboard services(UUID viewer, List<Long> serviceIds, LocalDate from, LocalDate to) {
		requireMember(viewer);
		Period period = period(from, to);
		return services(viewer, serviceIds, period, previousOf(period));
	}

	/** 비교 기간을 직접 정한 대시보드(기간 비교). 두 기간은 호출하는 쪽이 검증한 실제 집계 범위다. */
	@Transactional(readOnly = true)
	public Dashboard services(UUID viewer, List<Long> serviceIds, Period period, Period previous) {
		requireMember(viewer);
		Targets all = targets(viewer);
		Map<Long, String> names = new LinkedHashMap<>();
		all.services().forEach(s -> names.put(s.id(), s.name()));
		List<Long> ids = resolveServices(viewer, serviceIds, names);
		Instant generated = Instant.now();
		if (ids.isEmpty()) {
			return new Dashboard("SERVICES", period, previous, List.of(), null, null, null, List.of(), List.of(), null, generated,
					null, null);
		}
		List<TargetService> picked = all.services().stream().filter(s -> ids.contains(s.id())).toList();
		Snapshot current = snapshot(ids, period.from(), period.to());
		Snapshot before = snapshot(ids, previous.from(), previous.to());
		var official = metrics.officialDaily(ids, period.from(), period.to());
		var reactions = metrics.reactionDaily(ids, period.from(), period.to());
		return new Dashboard("SERVICES", period, previous, picked, current, before,
				new Series(dayRows(ids, period, official, reactions), metrics.distribution(ids, period.from(), period.to(), official)),
				perService(ids, names, period, official, reactions), markers(ids, names, period), null, generated,
				metrics.lastAggregatedAt(period.from(), period.to()), null);
	}

	/**
	 * 개인 회원 본인의 프로필 방문 분석. profileId가 있으면 본인 것이어야 하고, 아니면(타인·팀 등) 존재 여부를 드러내지 않도록 404다.
	 * 수집이 꺼져 있던 기간은 값 대신 미수집으로 내려간다.
	 */
	@Transactional(readOnly = true)
	public Dashboard profile(UUID viewer, String profileId, LocalDate from, LocalDate to) {
		requireMember(viewer);
		if (profileId != null && !targets.canViewDetailedReport(Type.PROFILE, profileId, viewer)) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		Period period = period(from, to);
		Period previous = previousOf(period);
		String id = viewer.toString();
		var part = new ProfilePart(metrics.profile(id, period.from(), period.to()),
				metrics.profile(id, previous.from(), previous.to()), metrics.profileDaily(id, period.from(), period.to()));
		return new Dashboard("PROFILE", period, previous, List.of(), null, null, null, List.of(), List.of(), null,
				Instant.now(), metrics.lastAggregatedAt(period.from(), period.to()), part);
	}

	/** 개인 컬렉션의 기본 성과. 포함 서비스의 전체 성과는 보여 주지 않고 이 컬렉션을 경유한 이동만 보여 준다. */
	@Transactional(readOnly = true)
	public Dashboard collection(UUID viewer, long collectionId, LocalDate from, LocalDate to) {
		requireMember(viewer);
		Period period = period(from, to);
		return collection(viewer, collectionId, period, previousOf(period));
	}

	/** 본인 개인 컬렉션의 제목·공개 상태. 팀 컬렉션은 존재를 아는 팀원에게만 보류 안내(403), 그 밖에는 대상이 없는 것과 같은 응답(404). */
	private String[] ownCollection(UUID viewer, long collectionId) {
		return jdbc.sql("SELECT title, visibility FROM collections WHERE collection_id = :c AND owner_user_id = :u")
			.param("c", collectionId)
			.param("u", viewer)
			.query((rs, i) -> new String[] { rs.getString(1), rs.getString(2) })
			.optional()
			.orElseThrow(() -> new BusinessException(targets.canViewReport(Type.COLLECTION, Long.toString(collectionId), viewer)
					? CommonErrorCode.FORBIDDEN : CommonErrorCode.NOT_FOUND));
	}

	/**
	 * 리포트 생성 전에 하는 가벼운 권한·대상 확인. 집계는 하지 않고, 대시보드와 같은 오류 응답(401·403·404)을 낸다.
	 * 확인 범위는 대시보드 조회와 같다(프로필은 본인, 서비스·컬렉션은 본인 개인 소유).
	 */
	@Transactional(readOnly = true)
	public void authorizeReport(UUID viewer, String scope, List<Long> serviceIds, Long collectionId, String profileId) {
		requireMember(viewer);
		if ("profile".equalsIgnoreCase(scope)) {
			if (profileId != null && !targets.canViewDetailedReport(Type.PROFILE, profileId, viewer)) {
				throw new BusinessException(CommonErrorCode.NOT_FOUND);
			}
			return;
		}
		if ("collection".equalsIgnoreCase(scope)) {
			ownCollection(viewer, collectionId == null ? -1L : collectionId);
			return;
		}
		Map<Long, String> names = new LinkedHashMap<>();
		targets(viewer).services().forEach(s -> names.put(s.id(), s.name()));
		if (resolveServices(viewer, serviceIds, names).isEmpty()) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
	}

	/** 비교 기간을 직접 정한 컬렉션 성과(기간 비교). */
	@Transactional(readOnly = true)
	public Dashboard collection(UUID viewer, long collectionId, Period period, Period previous) {
		requireMember(viewer);
		var row = ownCollection(viewer, collectionId);
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		var coverage = metrics.coverage(period.from(), period.to(), today);
		long likesTotal = scalar("SELECT count(*) FROM collection_likes WHERE collection_id = :c", collectionId, null, null);
		long newLikes = scalar("""
				SELECT count(*) FROM collection_likes WHERE collection_id = :c AND created_at >= :s AND created_at < :e""",
				collectionId, period.from(), period.to());
		long prevLikes = scalar("""
				SELECT count(*) FROM collection_likes WHERE collection_id = :c AND created_at >= :s AND created_at < :e""",
				collectionId, previous.from(), previous.to());
		long clicks = scalar("""
				SELECT count(*) FROM collection_service_clicks WHERE collection_id = :c AND counted AND created_at >= :s AND created_at < :e""",
				collectionId, period.from(), period.to());
		long prevClicks = scalar("""
				SELECT count(*) FROM collection_service_clicks WHERE collection_id = :c AND counted AND created_at >= :s AND created_at < :e""",
				collectionId, previous.from(), previous.to());
		boolean clicksComplete = !(previous.from().isBefore(period.from()) ? previous.from() : period.from())
			.isBefore(today.minusDays(CLICK_RETENTION_DAYS));
		List<ItemRow> items = jdbc.sql("""
				SELECT i.service_id, s.name, (s.owner_id = :u AND s.team_id IS NULL),
				  (SELECT count(*) FROM collection_service_clicks k WHERE k.collection_id = :c AND k.service_id = i.service_id
				     AND k.counted AND k.created_at >= :s AND k.created_at < :e),
				  (SELECT count(*) FROM collection_service_clicks k WHERE k.collection_id = :c AND k.service_id = i.service_id
				     AND k.counted AND k.created_at >= :ps AND k.created_at < :pe)
				FROM collection_items i JOIN services s ON s.service_id = i.service_id
				WHERE i.collection_id = :c AND (s.visibility_status = 'PUBLIC' OR (s.owner_id = :u AND s.team_id IS NULL))
				ORDER BY 4 DESC, i.service_id""")
			.param("u", viewer)
			.param("c", collectionId)
			.param("s", start(period.from()))
			.param("e", end(period.to()))
			.param("ps", start(previous.from()))
			.param("pe", end(previous.to()))
			.query((rs, i) -> new ItemRow(rs.getLong(1), rs.getString(2), rs.getBoolean(3), rs.getLong(4), rs.getLong(5)))
			.list();
		Map<LocalDate, Long> perDay = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT (created_at AT TIME ZONE 'Asia/Seoul')::date, count(*) FROM collection_service_clicks
				WHERE collection_id = :c AND counted AND created_at >= :s AND created_at < :e GROUP BY 1""")
			.param("c", collectionId)
			.param("s", start(period.from()))
			.param("e", end(period.to()))
			.query((rs, i) -> {
				perDay.put(rs.getDate(1).toLocalDate(), rs.getLong(2));
				return null;
			})
			.list();
		List<ClickDay> days = new ArrayList<>();
		for (LocalDate d = period.from(); !d.isAfter(period.to()); d = d.plusDays(1)) {
			days.add(new ClickDay(d, perDay.getOrDefault(d, 0L)));
		}
		boolean none = coverage.status().equals("NOT_COLLECTED");
		Long views = null;
		Long visitors = null;
		String visitorReason = none ? "NOT_COLLECTED" : null;
		if (!none) {
			long[] v = jdbc.sql("""
					SELECT count(*), count(DISTINCT actor) FROM analytics_facts
					WHERE metric = 'collection_viewed' AND target_type = 'COLLECTION' AND target_id = :id
					  AND occurred_at >= :s AND occurred_at < :e""")
				.param("id", Long.toString(collectionId))
				.param("s", start(period.from()))
				.param("e", end(period.to()))
				.query((rs, i) -> new long[] { rs.getLong(1), rs.getLong(2) })
				.single();
			views = v[0];
			if (period.from().isAfter(today.minusMonths(13))) {
				visitors = v[1];
			}
			else {
				visitorReason = "RAW_EXPIRED";
			}
		}
		var part = new CollectionPart(collectionId, row[0], row[1], likesTotal, newLikes, prevLikes, clicks,
				prevClicks, clicksComplete ? "READY" : "PARTIAL", coverage.status(), views, visitors, visitorReason,
				"UNAVAILABLE", items, days, coverage);
		return new Dashboard("COLLECTION", period, previous, List.of(), null, null, null, List.of(), List.of(), part,
				Instant.now(), metrics.lastAggregatedAt(period.from(), period.to()), null);
	}

	/** 서비스 하나의 버전 기록 시점 전후 비교. */
	@Transactional(readOnly = true)
	public List<VersionCompare> versions(UUID viewer, long serviceId, int window) {
		requireMember(viewer);
		if (!VERSION_WINDOWS.contains(window)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		resolveServices(viewer, List.of(serviceId), Map.of());
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		LocalDate created = jdbc.sql("SELECT (created_at AT TIME ZONE 'Asia/Seoul')::date FROM services WHERE service_id = :id")
			.param("id", serviceId)
			.query(LocalDate.class)
			.single();
		record V(long id, String version, String title, Instant at) {
		}
		List<V> all = jdbc.sql("""
				SELECT service_version_id, version, title, created_at FROM service_versions WHERE service_id = :id
				ORDER BY created_at DESC, service_version_id DESC LIMIT 30""")
			.param("id", serviceId)
			.query((rs, i) -> new V(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()))
			.list();
		List<VersionCompare> out = new ArrayList<>();
		for (V v : all) {
			LocalDate day = v.at().atZone(AnalyticsJobs.KST).toLocalDate();
			LocalDate bFrom = day.minusDays(window);
			LocalDate bTo = day.minusDays(1);
			LocalDate aFrom = day.plusDays(1);
			LocalDate aTo = day.plusDays(window);
			int others = (int) all.stream().filter(o -> o.id() != v.id()).filter(o -> {
				LocalDate od = o.at().atZone(AnalyticsJobs.KST).toLocalDate();
				return !od.isBefore(bFrom) && !od.isAfter(aTo);
			}).count();
			String reason = bFrom.isBefore(created) ? "BEFORE_SERVICE_CREATED"
					: !aTo.isBefore(today) ? "AFTER_PERIOD_NOT_COMPLETE" : null;
			if (reason != null) {
				out.add(new VersionCompare(v.id(), v.version(), v.title(), v.at(), day, window, false, reason, null, null,
						Map.of(), others));
				continue;
			}
			Totals b = metrics.totals(List.of(serviceId), bFrom, bTo);
			Totals a = metrics.totals(List.of(serviceId), aFrom, aTo);
			Map<String, Delta> changes = new LinkedHashMap<>();
			changes.put("views", Delta.of(b.views(), a.views()));
			changes.put("launches", Delta.of(b.launches(), a.launches()));
			changes.put("recommend", Delta.of(b.recommend(), a.recommend()));
			changes.put("notRecommend", Delta.of(b.notRecommend(), a.notRecommend()));
			changes.put("save", Delta.of(b.save(), a.save()));
			changes.put("review", Delta.of(b.review(), a.review()));
			out.add(new VersionCompare(v.id(), v.version(), v.title(), v.at(), day, window, true, null,
					new Window(bFrom, bTo, b), new Window(aFrom, aTo, a), changes, others));
		}
		return out;
	}

	// ----------------------------------------------------------------------------------------------------------------

	Snapshot snapshot(List<Long> ids, LocalDate from, LocalDate to) {
		Metrics m = metrics.compute(ids, from, to);
		return new Snapshot(m, metrics.reactions(ids, from, to), metrics.impressions(ids, from, to, m.coverage()),
				metrics.visitors(ids, from, to, m), metrics.sources(ids, from, to, m.coverage()));
	}

	private List<DayRow> dayRows(List<Long> ids, Period period, Map<Long, Map<LocalDate, long[]>> official,
			Map<Long, Map<LocalDate, long[]>> reactions) {
		Map<LocalDate, String> status = metrics.dayStatuses(period.from(), period.to());
		Map<LocalDate, long[]> detail = metrics.detailDaily(ids, period.from(), period.to());
		List<DayRow> rows = new ArrayList<>();
		for (LocalDate d = period.from(); !d.isAfter(period.to()); d = d.plusDays(1)) {
			long views = 0;
			long launches = 0;
			long[] r = new long[4];
			for (var byDay : official.values()) {
				long[] v = byDay.get(d);
				if (v != null) {
					views += v[0];
					launches += v[1];
				}
			}
			for (var byDay : reactions.values()) {
				long[] v = byDay.get(d);
				if (v != null) {
					for (int i = 0; i < 4; i++) {
						r[i] += v[i];
					}
				}
			}
			String st = status.get(d);
			boolean collected = !"NOT_COLLECTED".equals(st);
			long[] dd = detail.get(d);
			rows.add(new DayRow(d, st, views, launches, r[0], r[1], r[2], r[3], collected ? (dd == null ? 0L : dd[0]) : null,
					collected ? (dd == null ? 0L : dd[1]) : null));
		}
		return rows;
	}

	private List<ServiceRow> perService(List<Long> ids, Map<Long, String> names, Period period,
			Map<Long, Map<LocalDate, long[]>> official, Map<Long, Map<LocalDate, long[]>> reactions) {
		Map<Long, Long> visits = metrics.detailVisitsByService(ids, period.from(), period.to());
		List<ServiceRow> rows = new ArrayList<>();
		for (long id : ids) {
			long v = 0;
			long l = 0;
			for (long[] x : official.getOrDefault(id, Map.of()).values()) {
				v += x[0];
				l += x[1];
			}
			long r = 0;
			for (long[] x : reactions.getOrDefault(id, Map.of()).values()) {
				r += x[0] + x[1] + x[2] + x[3];
			}
			rows.add(new ServiceRow(id, names.getOrDefault(id, ""), v, l, r, visits.get(id)));
		}
		rows.sort(Comparator.comparingLong(ServiceRow::views).reversed().thenComparing(Comparator.comparingLong(ServiceRow::launches).reversed()));
		return rows;
	}

	private List<Marker> markers(List<Long> ids, Map<Long, String> names, Period period) {
		return jdbc.sql("""
				SELECT service_id, service_version_id, version, title, created_at FROM service_versions
				WHERE service_id IN (:ids) AND created_at >= :s AND created_at < :e ORDER BY created_at""")
			.param("ids", ids)
			.param("s", start(period.from()))
			.param("e", end(period.to()))
			.query((rs, i) -> {
				Instant at = rs.getTimestamp(5).toInstant();
				return new Marker(rs.getLong(1), names.getOrDefault(rs.getLong(1), ""), rs.getLong(2), rs.getString(3),
						rs.getString(4), at, at.atZone(AnalyticsJobs.KST).toLocalDate());
			})
			.list();
	}

	/** 요청 서비스가 모두 개인 소유인지 확인한다. 팀 소유 서비스는 보류 안내(403), 없거나 권한 없는 서비스는 대상 없음(404). */
	private List<Long> resolveServices(UUID viewer, List<Long> requested, Map<Long, String> personal) {
		if (requested == null || requested.isEmpty()) {
			return List.copyOf(personal.keySet());
		}
		List<Long> ids = requested.stream().distinct().sorted().toList();
		if (ids.size() > MAX_SERVICES) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		for (long id : ids) {
			boolean mine = jdbc.sql("SELECT EXISTS (SELECT 1 FROM services WHERE service_id = :id AND owner_id = :u AND team_id IS NULL)")
				.param("id", id)
				.param("u", viewer)
				.query(Boolean.class)
				.single();
			if (!mine) {
				throw new BusinessException(targets.canViewReport(Type.SERVICE, Long.toString(id), viewer)
						? CommonErrorCode.FORBIDDEN : CommonErrorCode.NOT_FOUND);
			}
		}
		return ids;
	}

	public static Period period(LocalDate from, LocalDate to) {
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		if (to == null) {
			to = today;
		}
		if (from == null) {
			from = to.minusDays(29);
		}
		if (to.isBefore(from) || to.isAfter(today) || from.plusDays(MAX_DAYS - 1).isBefore(to)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return new Period(from, to, (int) (to.toEpochDay() - from.toEpochDay()) + 1);
	}

	/** 같은 길이의 바로 앞 기간. */
	public static Period previousOf(Period p) {
		LocalDate to = p.from().minusDays(1);
		return new Period(to.minusDays(p.days() - 1L), to, p.days());
	}

	private static void requireMember(UUID viewer) {
		if (viewer == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
	}

	private static Timestamp start(LocalDate d) {
		return Timestamp.from(d.atStartOfDay(AnalyticsJobs.KST).toInstant());
	}

	private static Timestamp end(LocalDate d) {
		return Timestamp.from(d.plusDays(1).atStartOfDay(AnalyticsJobs.KST).toInstant());
	}

	private long scalar(String sql, long collectionId, LocalDate from, LocalDate to) {
		var q = jdbc.sql(sql).param("c", collectionId);
		if (from != null) {
			q = q.param("s", start(from)).param("e", end(to));
		}
		return q.query(Long.class).single();
	}

}
