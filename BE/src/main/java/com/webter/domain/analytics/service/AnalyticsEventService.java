package com.webter.domain.analytics.service;

import com.webter.domain.analytics.exception.AnalyticsEventErrorCode;
import com.webter.domain.analytics.service.AnalyticsTargets.Type;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사용자 지정 분석 이벤트(5차 A-6). 본인 소유 개인 서비스에만 제목·날짜·선택 설명을 기록한다. 서비스당 최대 {@value #MAX_PER_SERVICE}개,
 * 날짜는 2000-01-01부터 오늘(KST)까지(서비스 등록 이전 날짜 포함, 미래 제외)이며 같은 날짜에 여러 개를 둘 수 있다.
 * 이벤트는 성과 원본 데이터와 분리돼 있어 만들고 고치고 지워도 집계 값을 바꾸지 않는다. 버전 업데이트 자동 기록(service_versions)은
 * 목록에 함께 보여 주되 수정·삭제할 수 없다. 이벤트 CRUD는 무료이고, 전후 비교와 리포트는 기존 비교 경로({@link PeriodComparisonService})와
 * 같은 권한·한도를 따른다.
 * <p>
 * 비교 규칙: 이벤트 전후는 당일을 제외한 이전 {@value #WINDOW_DAYS}일과 이후 {@value #WINDOW_DAYS}일, 두 이벤트 비교는 각 이벤트 다음 날부터
 * {@value #WINDOW_DAYS}일이다. 서비스 등록 이전 구간이나 아직 끝나지 않은(미래를 포함한) 구간이 있으면 비교하지 않고 이유를 알려 주며,
 * 없는 데이터를 0건으로 채우지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AnalyticsEventService {

	public static final int MAX_PER_SERVICE = 100;
	public static final int WINDOW_DAYS = 7;
	static final LocalDate DATE_FLOOR = LocalDate.of(2000, 1, 1);
	static final int TITLE_MAX = 60;
	static final int DESCRIPTION_MAX = 500;
	private static final int AUTO_LIMIT = 200;

	/** key: 사용자 지정 c-{id}, 자동 기록(버전 업데이트) v-{id}. 자동 기록은 editable=false다. */
	public record EventItem(String key, String kind, Long id, String title, LocalDate date, String description, boolean editable,
			String version) {
	}

	public record EventList(long serviceId, String serviceName, LocalDate registeredDate, int customCount, int limit,
			List<EventItem> items) {
	}

	/** state: READY 실제 데이터가 있는 완료 구간, NO_DATA 서비스 등록 이전 구간, PARTIAL 일부가 등록 이전, NOT_COMPLETE 아직 끝나지 않은 구간 */
	public record Window(LocalDate from, LocalDate to, String state) {
	}

	/** mode: AROUND(이벤트 전 7일=기준, 후 7일=현재) 또는 PAIR(이벤트 A 이후=기준, 이벤트 B 이후=현재). */
	public record Context(String mode, EventItem event, EventItem other, int windowDays, Window base, Window current,
			boolean comparable, String reason) {
	}

	public record EventCompare(Context context, PeriodComparisonService.Comparison comparison) {
	}

	private final JdbcClient jdbc;
	private final com.webter.domain.wallet.service.ReportAccess reportAccess;
	private final AnalyticsTargets targets;
	private final PeriodComparisonService comparisons;

	// ---------------------------------------------------------------------------------------------------------------
	// 목록·CRUD
	// ---------------------------------------------------------------------------------------------------------------

	@Transactional(readOnly = true)
	public EventList list(UUID viewer, long serviceId) {
		var svc = owned(viewer, serviceId);
		List<EventItem> items = new ArrayList<>(customEvents(serviceId));
		int custom = items.size();
		items.addAll(autoEvents(serviceId));
		items.sort(Comparator.comparing(EventItem::date).reversed().thenComparing(e -> e.editable() ? 0 : 1)
			.thenComparing(EventItem::key));
		return new EventList(serviceId, svc.name(), svc.registered(), custom, MAX_PER_SERVICE, items);
	}

	@Transactional
	public EventItem create(UUID viewer, long serviceId, String title, LocalDate date, String description) {
		owned(viewer, serviceId);
		String t = cleanTitle(title);
		String d = cleanDescription(description);
		requireDate(date);
		// 같은 서비스의 동시 생성이 한도를 넘지 않도록 서비스 행을 잠근 뒤 센다
		jdbc.sql("SELECT service_id FROM services WHERE service_id = :id FOR UPDATE").param("id", serviceId).query(Long.class).single();
		long count = jdbc.sql("SELECT count(*) FROM service_analytics_events WHERE service_id = :id")
			.param("id", serviceId)
			.query(Long.class)
			.single();
		if (count >= MAX_PER_SERVICE) {
			throw new BusinessException(AnalyticsEventErrorCode.EVENT_LIMIT);
		}
		long id = jdbc.sql("""
				INSERT INTO service_analytics_events (service_id, owner_id, title, event_date, description)
				VALUES (:s, :o, :t, :d, :desc) RETURNING event_id""")
			.param("s", serviceId)
			.param("o", viewer)
			.param("t", t)
			.param("d", date)
			.param("desc", d)
			.query(Long.class)
			.single();
		return custom(id, serviceId);
	}

	@Transactional
	public EventItem update(UUID viewer, long serviceId, long eventId, String title, LocalDate date, String description) {
		owned(viewer, serviceId);
		String t = cleanTitle(title);
		String d = cleanDescription(description);
		requireDate(date);
		int n = jdbc.sql("""
				UPDATE service_analytics_events SET title = :t, event_date = :d, description = :desc, updated_at = now()
				WHERE event_id = :id AND service_id = :s""")
			.param("t", t)
			.param("d", date)
			.param("desc", d)
			.param("id", eventId)
			.param("s", serviceId)
			.update();
		if (n == 0) {
			throw new BusinessException(AnalyticsEventErrorCode.EVENT_NOT_FOUND);
		}
		return custom(eventId, serviceId);
	}

	@Transactional
	public void delete(UUID viewer, long serviceId, long eventId) {
		owned(viewer, serviceId);
		int n = jdbc.sql("DELETE FROM service_analytics_events WHERE event_id = :id AND service_id = :s")
			.param("id", eventId)
			.param("s", serviceId)
			.update();
		if (n == 0) {
			throw new BusinessException(AnalyticsEventErrorCode.EVENT_NOT_FOUND);
		}
	}

	// ---------------------------------------------------------------------------------------------------------------
	// 전후·두 이벤트 비교
	// ---------------------------------------------------------------------------------------------------------------

	/** 화면용 비교. 비교할 수 없으면 comparison 없이 이유와 구간 상태만 내려간다. */
	@Transactional(readOnly = true)
	public EventCompare compare(UUID viewer, long serviceId, String eventKey, String otherKey) {
		requireDetailedAnalysisAccess(viewer, serviceId);
		Context ctx = resolve(viewer, serviceId, eventKey, otherKey);
		if (!ctx.comparable()) {
			return new EventCompare(ctx, null);
		}
		var c = comparisons.compare(viewer, "services", List.of(serviceId), null, ctx.current().from(), ctx.current().to(),
				ctx.base().from(), ctx.base().to(), false, 1);
		return new EventCompare(ctx, new PeriodComparisonService.Comparison(c.dashboard(), c.compare().withEvent(ctx), c.rows()));
	}

	/** 리포트용 구간 해석. 비교할 수 없는 이벤트는 거절한다(없는 데이터를 0건으로 채운 리포트를 만들지 않는다). */
	@Transactional(readOnly = true)
	public Context resolveForReport(UUID viewer, long serviceId, String eventKey, String otherKey) {
		requireDetailedAnalysisAccess(viewer, serviceId);
		Context ctx = resolve(viewer, serviceId, eventKey, otherKey);
		if (!ctx.comparable()) {
			throw new BusinessException(AnalyticsEventErrorCode.COMPARE_NOT_AVAILABLE);
		}
		return ctx;
	}

	/**
	 * 상세 비교·리포트(이벤트 기준 /compare, /report의 eventKey 경로)의 분석 이용 권한 확장 지점이다. 이벤트 CRUD는 무료라 거치지 않는다.
	 * 현재는 기존 분석과 같이 항상 허용한다(동작 변경 없음). 분석 이용권을 도입할 때 이 메서드 안에서 이용권 검사를 한 줄로 호출하고
	 * 권한이 없으면 예외를 던진다.
	 */
	void requireDetailedAnalysisAccess(UUID viewer, long serviceId) {
		// 일반 회원과 테스트 모드가 아닌 계정은 기존처럼 항상 허용한다. 테스트 모드의 테스트 계정은 활성 분석 기간권이 필요하다.
		reportAccess.requireAnalysis(viewer);
	}

	Context resolve(UUID viewer, long serviceId, String eventKey, String otherKey) {
		var svc = owned(viewer, serviceId);
		EventItem ev = find(serviceId, eventKey);
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		if (otherKey == null || otherKey.isBlank()) {
			Window before = window(ev.date().minusDays(WINDOW_DAYS), ev.date().minusDays(1), svc.registered(), today);
			Window after = window(ev.date().plusDays(1), ev.date().plusDays(WINDOW_DAYS), svc.registered(), today);
			String reason = !"READY".equals(before.state()) ? "BEFORE_" + before.state()
					: !"READY".equals(after.state()) ? "AFTER_" + after.state() : null;
			return new Context("AROUND", ev, null, WINDOW_DAYS, before, after, reason == null, reason);
		}
		EventItem other = find(serviceId, otherKey);
		if (other.key().equals(ev.key()) || other.date().equals(ev.date())) {
			throw new BusinessException(AnalyticsEventErrorCode.INVALID_COMPARE);
		}
		Window a = window(ev.date().plusDays(1), ev.date().plusDays(WINDOW_DAYS), svc.registered(), today);
		Window b = window(other.date().plusDays(1), other.date().plusDays(WINDOW_DAYS), svc.registered(), today);
		String reason = !"READY".equals(a.state()) ? "FIRST_" + a.state() : !"READY".equals(b.state()) ? "SECOND_" + b.state() : null;
		return new Context("PAIR", ev, other, WINDOW_DAYS, a, b, reason == null, reason);
	}

	static Window window(LocalDate from, LocalDate to, LocalDate registered, LocalDate today) {
		String state = !to.isBefore(today) ? "NOT_COMPLETE" : to.isBefore(registered) ? "NO_DATA" : from.isBefore(registered) ? "PARTIAL" : "READY";
		return new Window(from, to, state);
	}

	// ---------------------------------------------------------------------------------------------------------------

	private record Svc(String name, LocalDate registered) {
	}

	/** 본인 소유 개인 서비스만 허용한다. 팀 소유(상세 분석 보류)는 403, 없거나 남의 서비스는 존재를 드러내지 않도록 404다. */
	private Svc owned(UUID viewer, long serviceId) {
		if (viewer == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		var mine = jdbc.sql("""
				SELECT name, (created_at AT TIME ZONE 'Asia/Seoul')::date FROM services
				WHERE service_id = :id AND owner_id = :u AND team_id IS NULL""")
			.param("id", serviceId)
			.param("u", viewer)
			.query((rs, i) -> new Svc(rs.getString(1), rs.getObject(2, LocalDate.class)))
			.optional();
		if (mine.isPresent()) {
			return mine.get();
		}
		throw new BusinessException(targets.canViewReport(Type.SERVICE, Long.toString(serviceId), viewer) ? CommonErrorCode.FORBIDDEN
				: CommonErrorCode.NOT_FOUND);
	}

	private List<EventItem> customEvents(long serviceId) {
		return jdbc.sql("""
				SELECT event_id, title, event_date, description FROM service_analytics_events WHERE service_id = :id
				ORDER BY event_date DESC, event_id DESC""")
			.param("id", serviceId)
			.query((rs, i) -> item(rs.getLong(1), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getString(4)))
			.list();
	}

	private EventItem custom(long eventId, long serviceId) {
		return jdbc.sql("SELECT event_id, title, event_date, description FROM service_analytics_events WHERE event_id = :e AND service_id = :s")
			.param("e", eventId)
			.param("s", serviceId)
			.query((rs, i) -> item(rs.getLong(1), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getString(4)))
			.optional()
			.orElseThrow(() -> new BusinessException(AnalyticsEventErrorCode.EVENT_NOT_FOUND));
	}

	private static EventItem item(long id, String title, LocalDate date, String description) {
		return new EventItem("c-" + id, "CUSTOM", id, title, date, description, true, null);
	}

	private List<EventItem> autoEvents(long serviceId) {
		return jdbc.sql("""
				SELECT service_version_id, version, title, (created_at AT TIME ZONE 'Asia/Seoul')::date FROM service_versions
				WHERE service_id = :id ORDER BY created_at DESC, service_version_id DESC LIMIT :n""")
			.param("id", serviceId)
			.param("n", AUTO_LIMIT)
			.query((rs, i) -> {
				String version = rs.getString(2);
				String title = rs.getString(3);
				return new EventItem("v-" + rs.getLong(1), "AUTO", rs.getLong(1),
						title == null || title.isBlank() ? version + " 업데이트" : title, rs.getObject(4, LocalDate.class), null, false,
						version);
			})
			.list();
	}

	private EventItem find(long serviceId, String key) {
		if (key == null || !key.matches("[cv]-\\d{1,18}")) {
			throw new BusinessException(AnalyticsEventErrorCode.INVALID_COMPARE);
		}
		long id = Long.parseLong(key.substring(2));
		if (key.charAt(0) == 'c') {
			return custom(id, serviceId);
		}
		return autoEvents(serviceId).stream()
			.filter(e -> e.id() == id)
			.findFirst()
			.orElseThrow(() -> new BusinessException(AnalyticsEventErrorCode.EVENT_NOT_FOUND));
	}

	private static String cleanTitle(String raw) {
		String t = raw == null ? "" : raw.replaceAll("\\p{Cntrl}", " ").strip();
		if (t.isEmpty() || t.codePointCount(0, t.length()) > TITLE_MAX) {
			throw new BusinessException(AnalyticsEventErrorCode.INVALID_EVENT);
		}
		return t;
	}

	private static String cleanDescription(String raw) {
		if (raw == null) {
			return null;
		}
		String d = raw.replaceAll("[\\p{Cntrl}&&[^\\n]]", " ").strip();
		if (d.codePointCount(0, d.length()) > DESCRIPTION_MAX) {
			throw new BusinessException(AnalyticsEventErrorCode.INVALID_EVENT);
		}
		return d.isEmpty() ? null : d;
	}

	private static void requireDate(LocalDate date) {
		if (date == null || date.isBefore(DATE_FLOOR) || date.isAfter(LocalDate.now(AnalyticsJobs.KST))) {
			throw new BusinessException(AnalyticsEventErrorCode.INVALID_DATE);
		}
	}

}
