package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsMetricsService.Figure;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Rate;
import com.webter.domain.analytics.service.CreatorDashboardService.Dashboard;
import com.webter.domain.analytics.service.CreatorDashboardService.Snapshot;
import com.webter.domain.analytics.service.PeriodComparisonService.Extras;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 성과 분석 PDF·CSV 분석 리포트. 대시보드와 같은 {@link CreatorDashboardService} 결과를 그대로 쓰고, 파일은 요청마다 만들어 바로 내려주며
 * 서버에 저장하지 않는다(보관함 없음). 개인 식별 정보·원본 방문자 값·개인별 행동 이력은 넣지 않는다.
 * 요청 반복·동시 생성을 제한한다(회원당 {@value #DEFAULT_MIN_INTERVAL_MS}ms 간격(설정 가능), {@value #PER_WINDOW}회/{@value #WINDOW_MS}ms, 서버 전체 동시 {@value #CONCURRENT}건).
 */
@Service
@RequiredArgsConstructor
public class CreatorReportService {

	static final long DEFAULT_MIN_INTERVAL_MS = 3_000;
	static final int PER_WINDOW = 10;
	static final long WINDOW_MS = 10 * 60_000L;
	static final int CONCURRENT = 3;
	/** CSV 일별 행(서비스 × 날짜) 상한. 넘으면 서비스 수나 기간을 줄여야 한다. */
	static final int MAX_CSV_ROWS = 20_000;

	public record Report(byte[] bytes, String filename, String contentType) {
	}

	/**
	 * 요약 표 한 줄. cur·prev는 Long(값), Double(비율, %), String(상태 문구) 중 하나이며 curKind·prevKind가 값의 종류를 구분한다
	 * (VALUE 실제 값(0 포함), NOT_COLLECTED 미수집, OUT_OF_RETENTION 보관 범위 밖, UNAVAILABLE 계산 불가, ZERO_DENOMINATOR 분모 0,
	 * AGGREGATING·PARTIAL). changeKind: COMPUTED(변화율 계산) / BASE_ZERO(기준값 0) / BOTH_ZERO / POINTS(비율의 %p 차이) / NOT_COMPARABLE.
	 * curAvg·prevAvg는 값이 있는 건수 지표의 일평균(소수 첫째 자리)이다.
	 */
	public record SumRow(String name, Object cur, Object prev, Double changePct, String status, String basis, String definition,
			String curKind, String prevKind, Double curAvg, Double prevAvg, String changeKind, Double changePoints) {
	}

	/** 값과 종류 */
	private record V(Object v, String kind) {
	}

	/** 일평균에 쓰는 일수(현재·기준). 상세 지표는 수집한 날만, 공식 지표는 기간 전체다. */
	private record Days(int cur, int prev) {
	}

	private final CreatorDashboardService dashboards;
	private final AnalyticsMetricsService metrics;
	private final PeriodComparisonService comparisons;
	private final AnalyticsEventService events;

	private final Map<UUID, Deque<Long>> recent = new ConcurrentHashMap<>();
	private final Semaphore slots = new Semaphore(CONCURRENT);

	@org.springframework.beans.factory.annotation.Value("${app.analytics.report-min-interval-ms:3000}")
	private long minIntervalMs = DEFAULT_MIN_INTERVAL_MS;

	public Report build(UUID viewer, String format, String scope, List<Long> serviceIds, Long collectionId,
			String profileId, LocalDate from, LocalDate to, LocalDate baseFrom, LocalDate baseTo, boolean equalDays) {
		return build(viewer, format, scope, serviceIds, collectionId, profileId, from, to, baseFrom, baseTo, equalDays, null, null);
	}

	/**
	 * eventKey가 있으면 분석 이벤트 기준 비교다: 서비스 하나(scope=services, serviceIds 1개)의 이벤트 전후 7일(otherEventKey가 없을 때) 또는
	 * 두 이벤트 이후 7일 구간을 기존 두 기간 비교 경로로 집계하고, 선택한 이벤트와 구간 정보를 PDF·CSV에 함께 싣는다.
	 * 이때 from·to·baseFrom·baseTo·equalDays는 쓰지 않는다.
	 */
	public Report build(UUID viewer, String format, String scope, List<Long> serviceIds, Long collectionId,
			String profileId, LocalDate from, LocalDate to, LocalDate baseFrom, LocalDate baseTo, boolean equalDays,
			String eventKey, String otherEventKey) {
		boolean pdf = "pdf".equalsIgnoreCase(format);
		if (!pdf && !"csv".equalsIgnoreCase(format)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (viewer == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		// 가벼운 권한·대상 확인 → 요청 한도 → 동시 처리 칸 순으로 확인하고, 허용된 요청만 집계·파일 생성을 한다.
		// 한도는 권한이 없는 요청에는 소모하지 않고, 집계 단계에서 실패한 요청의 한도는 돌려준다.
		AnalyticsEventService.Context event = null;
		if (eventKey != null && !eventKey.isBlank()) {
			if (!"services".equalsIgnoreCase(scope) || serviceIds == null || serviceIds.size() != 1) {
				throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
			}
			event = events.resolveForReport(viewer, serviceIds.get(0), eventKey, otherEventKey);
			from = event.current().from();
			to = event.current().to();
			baseFrom = event.base().from();
			baseTo = event.base().to();
			equalDays = false;
		}
		dashboards.authorizeReport(viewer, scope, serviceIds, collectionId, profileId);
		long stamp = throttle(viewer);
		if (!slots.tryAcquire()) {
			refund(viewer, stamp);
			throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
		}
		try {
			Dashboard d;
			Extras extras = null;
			try {
				if ("profile".equalsIgnoreCase(scope)) {
					d = dashboards.profile(viewer, profileId, from, to);
				}
				else {
					boolean collection = "collection".equalsIgnoreCase(scope);
					// 서비스·컬렉션은 기간 비교 경로를 쓴다(baseFrom·baseTo가 없으면 직전 동일 길이 비교).
					var c = comparisons.build(viewer, collection ? "collection" : "services", serviceIds,
							collection && collectionId == null ? Long.valueOf(-1) : collectionId, from, to, baseFrom, baseTo,
							equalDays, null);
					d = c.dashboard();
					extras = c.compare();
					if (event != null) {
						extras = extras.withEvent(event);
					}
				}
				if (d.targets().isEmpty() && d.collection() == null && d.profile() == null) {
					throw new BusinessException(CommonErrorCode.NOT_FOUND);
				}
			}
			catch (RuntimeException e) {
				refund(viewer, stamp);
				throw e;
			}
			String name = "webter-analytics-" + d.period().from().toString().replace("-", "") + "-"
					+ d.period().to().toString().replace("-", "");
			if (pdf) {
				return new Report(ReportPdf.render(d, summary(d), definitions(d, extras), extras), name + ".pdf", "application/pdf");
			}
			return new Report(csv(d, extras), name + ".csv", "text/csv; charset=UTF-8");
		}
		finally {
			slots.release();
		}
	}

	/** 이번 요청을 한도에 기록하고 그 시각을 돌려준다(되돌릴 때 쓴다). */
	private long throttle(UUID viewer) {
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
			if (dq.size() >= PER_WINDOW || (!dq.isEmpty() && now - dq.peekLast() < minIntervalMs)) {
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
		return now;
	}

	/** 집계 전에 실패한 요청이 쓴 한도를 돌려준다. */
	private void refund(UUID viewer, long stamp) {
		recent.computeIfPresent(viewer, (k, q) -> {
			q.removeLastOccurrence(stamp);
			return q;
		});
	}

	// ---------------------------------------------------------------------------------------------------------------
	// 표시 문구·요약 행(PDF와 CSV가 공유)
	// ---------------------------------------------------------------------------------------------------------------

	static String statusLabel(String status) {
		return switch (status == null ? "" : status) {
			case "READY" -> "집계 완료";
			case "AGGREGATING" -> "집계 중";
			case "NOT_COLLECTED" -> "미수집";
			case "PARTIAL" -> "일부 기간만 수집";
			case "UNAVAILABLE" -> "계산 불가";
			default -> status == null ? "" : status;
		};
	}

	private static V figV(Figure f) {
		if (f == null) {
			return new V("미수집", "NOT_COLLECTED");
		}
		if (f.value() != null) {
			return new V(f.value(), "VALUE");
		}
		if ("NOT_COLLECTED".equals(f.status())) {
			return new V("미수집", "NOT_COLLECTED");
		}
		if ("UNAVAILABLE".equals(f.status())) {
			return f.reason() != null && f.reason().startsWith("RAW_EXPIRED") ? new V("보관 범위 밖", "OUT_OF_RETENTION")
					: new V("계산 불가", "UNAVAILABLE");
		}
		return new V(statusLabel(f.status()), f.status());
	}

	private static V rateV(Rate r) {
		if (r == null) {
			return new V("미수집", "NOT_COLLECTED");
		}
		if (r.numerator() == null) {
			return "NOT_COLLECTED".equals(r.status()) ? new V("미수집", "NOT_COLLECTED") : new V(statusLabel(r.status()), "UNAVAILABLE");
		}
		if (r.rate() == null) {
			return new V("해당 없음(분모 0)", "ZERO_DENOMINATOR");
		}
		return new V(Math.round(r.rate() * 1000) / 10.0, "VALUE");
	}

	private static V longV(long v) {
		return new V(v, "VALUE");
	}

	private static String basis(Rate r) {
		return r == null || r.numerator() == null ? "" : r.numerator() + " / " + r.denominator();
	}

	static String kindLabel(String kind) {
		return switch (kind == null ? "" : kind) {
			case "VALUE" -> "값";
			case "NOT_COLLECTED" -> "미수집";
			case "OUT_OF_RETENTION" -> "보관 범위 밖";
			case "UNAVAILABLE" -> "계산 불가";
			case "ZERO_DENOMINATOR" -> "분모 0";
			case "NOT_APPLICABLE" -> "해당 없음";
			case "AGGREGATING" -> "집계 중";
			case "PARTIAL" -> "일부 기간만 수집";
			default -> kind == null ? "" : kind;
		};
	}

	static String changeKindLabel(String kind) {
		return switch (kind == null ? "" : kind) {
			case "COMPUTED" -> "변화율 계산";
			case "BASE_ZERO" -> "기준값 0(변화율 계산 안 함)";
			case "BOTH_ZERO" -> "둘 다 0";
			case "POINTS" -> "비율 차이(%p)";
			case "NOT_COMPARABLE" -> "비교 불가(값 없음)";
			default -> kind == null ? "" : kind;
		};
	}

	private static Double avg(V v, int days) {
		return v.v() instanceof Long l && "VALUE".equals(v.kind()) && days > 0 ? Math.round((double) l * 10 / days) / 10.0 : null;
	}

	private static SumRow row(String name, V cur, V prev, String status, String basis, String def, Days days) {
		Double pct = null;
		Double points = null;
		String kind;
		boolean both = "VALUE".equals(cur.kind()) && "VALUE".equals(prev.kind());
		if (!both) {
			kind = "NOT_COMPARABLE";
		}
		else if (cur.v() instanceof Long c && prev.v() instanceof Long p) {
			if (p == 0) {
				kind = c == 0 ? "BOTH_ZERO" : "BASE_ZERO";
			}
			else {
				kind = "COMPUTED";
				pct = Math.round((double) (c - p) / p * 1000) / 10.0;
			}
		}
		else if (cur.v() instanceof Double c && prev.v() instanceof Double p) {
			kind = "POINTS";
			points = Math.round((c - p) * 10) / 10.0;
		}
		else {
			kind = "NOT_COMPARABLE";
		}
		return new SumRow(name, cur.v(), prev.v(), pct, status, basis, def, cur.kind(), prev.kind(), avg(cur, days.cur()),
				avg(prev, days.prev()), kind, points);
	}

	private static int collectedDays(AnalyticsMetricsService.Coverage c) {
		return c == null ? 0 : c.days() - c.notCollectedDays();
	}

	static List<SumRow> summary(Dashboard d) {
		List<SumRow> rows = new ArrayList<>();
		Days all = new Days(d.period().days(), d.previousPeriod().days());
		if (d.profile() != null) {
			var a = d.profile().current();
			var b = d.profile().previous();
			String cov = statusLabel(a.coverage().status());
			Days det = new Days(collectedDays(a.coverage()), collectedDays(b.coverage()));
			rows.add(row("프로필 조회(동의 기반)", figV(a.views()), figV(b.views()), cov, "",
					"선택 동의한 방문자의 개인 프로필 조회 이벤트 수. 본인 방문은 제외", det));
			rows.add(row("프로필 순방문자(동의 기반)", figV(a.visitors()), figV(b.visitors()), cov, "",
					"기간 안에 중복을 제거한 프로필 방문 행위자 수. 일별 값을 합산하지 않으며 원본 보관(13개월) 밖 기간은 계산하지 않음", det));
			return rows;
		}
		if (d.collection() != null) {
			var c = d.collection();
			rows.add(row("컬렉션 좋아요(기간 내 신규, 현재 유지 중인 것)", longV(c.newLikes()), longV(c.previousNewLikes()), "집계 완료", "",
					"기간 안에 누른 좋아요 중 지금도 유지된 수", all));
			rows.add(row("포함 서비스 상세 이동", longV(c.serviceClicks()), longV(c.previousServiceClicks()), statusLabel(c.clickStatus()), "",
					"이 컬렉션에서 포함 서비스 상세로 이동한 유효 횟수(본인·팀원·한도 초과 제외). 원본은 90일만 보관", all));
			V views = c.detailViews() != null ? longV(c.detailViews())
					: "NOT_COLLECTED".equals(c.viewsStatus()) ? new V("미수집", "NOT_COLLECTED") : new V(statusLabel(c.viewsStatus()), c.viewsStatus());
			rows.add(row("컬렉션 상세 조회(동의 기반)", views, new V("", "NOT_APPLICABLE"), statusLabel(c.viewsStatus()), "",
					"선택 동의한 방문자의 컬렉션 상세 조회 이벤트 수", all));
			return rows;
		}
		Snapshot a = d.current();
		Snapshot b = d.previous();
		String cov = statusLabel(a.metrics().coverage().status());
		Days det = new Days(collectedDays(a.metrics().coverage()), collectedDays(b.metrics().coverage()));
		String official = "공식 집계";
		rows.add(row("상세 조회(공식)", longV(a.metrics().official().views()), longV(b.metrics().official().views()), official, "",
				"집계에 포함된 상세 조회 수. 선택 동의와 무관하며 본인·팀원·제한 건 제외", all));
		rows.add(row("이용하기 클릭 수(공식)", longV(a.metrics().official().launches()), longV(b.metrics().official().launches()), official, "",
				"집계에 포함된 이용하기 버튼 클릭 수. 외부 서비스에 실제 접속하거나 가입에 성공했다는 뜻이 아님", all));
		var ra = a.reactions();
		var rb = b.reactions();
		rows.add(row("신규 추천", longV(ra.recommend().added()), longV(rb.recommend().added()), official, "", "기간 안 추천 신규 횟수", all));
		rows.add(row("추천 취소", longV(ra.recommend().cancelled()), longV(rb.recommend().cancelled()), official, "", "기간 안 추천 취소 횟수", all));
		rows.add(row("신규 비추천", longV(ra.notRecommend().added()), longV(rb.notRecommend().added()), official, "", "기간 안 비추천 신규 횟수", all));
		rows.add(row("비추천 취소", longV(ra.notRecommend().cancelled()), longV(rb.notRecommend().cancelled()), official, "", "기간 안 비추천 취소 횟수", all));
		rows.add(row("신규 저장", longV(ra.save().added()), longV(rb.save().added()), official, "", "기간 안 저장 신규 횟수", all));
		rows.add(row("저장 취소", longV(ra.save().cancelled()), longV(rb.save().cancelled()), official, "", "기간 안 저장 취소 횟수", all));
		rows.add(row("신규 리뷰", longV(ra.review().added()), longV(rb.review().added()), official, "", "기간 안 리뷰 신규 횟수(제작자 리뷰·비공개 제외)", all));
		rows.add(row("리뷰 삭제", longV(ra.review().cancelled()), longV(rb.review().cancelled()), official, "", "기간 안 리뷰 삭제 횟수", all));
		var da = a.metrics().detail();
		var db = b.metrics().detail();
		rows.add(row("순방문자(상세 방문, 동의 기반)", figV(da.detailVisitors()), figV(db.detailVisitors()), cov, "",
				"선택한 서비스 전체에서 각 기간의 실제 모집단으로 중복 제거한 상세 방문 행위자 수. 일별 값을 합산하지 않음", det));
		rows.add(row("신규 방문자", figV(a.visitors().newVisitors()), figV(b.visitors().newVisitors()), cov, "",
				"기간 시작 전 같은 서비스 상세 방문 기록이 없는 순방문자", det));
		rows.add(row("재방문자", figV(a.visitors().returningVisitors()), figV(b.visitors().returningVisitors()), cov, "",
				"기간 시작 전 같은 서비스 상세 방문 기록이 있는 순방문자", det));
		rows.add(row("상세 방문 세션(동의 기반)", figV(da.detailVisitSessions()), figV(db.detailVisitSessions()), cov, "", "상세 방문이 있는 고유 세션 수", det));
		rows.add(row("이용 세션(동의 기반)", figV(da.launchSessions()), figV(db.launchSessions()), cov, "", "이용하기 클릭이 연결된 고유 세션 수", det));
		rows.add(row("카드 노출(동의 기반)", figV(a.impressions().impressionEvents()), figV(b.impressions().impressionEvents()), cov, "",
				"카드가 면적 50% 이상 1초 이상 표시된 이벤트 수", det));
		rows.add(row("카드 노출 대비 상세 이동률(%)", rateV(a.impressions().detailTransition()), rateV(b.impressions().detailTransition()), cov,
				basis(a.impressions().detailTransition()),
				"각 기간의 분자·분모로 계산(일별 비율 평균 아님). 분모: 카드 노출이 있던 (세션, 서비스). 분자: 그 중 노출 뒤 같은 세션에서 상세를 방문한 쌍", det));
		rows.add(row("상세 방문 후 이용하기 전환율(%)", rateV(da.viaDetailConversion()), rateV(db.viaDetailConversion()), cov,
				basis(da.viaDetailConversion()), "각 기간의 분자·분모로 계산. 분모: 상세 방문이 있는 (세션, 서비스). 분자: 그 중 상세 방문 뒤 최초 유효 이용하기 클릭한 쌍", det));
		rows.add(row("카드 직접 이용 전환율(%)", rateV(da.cardDirectConversion()), rateV(db.cardDirectConversion()), cov,
				basis(da.cardDirectConversion()), "각 기간의 분자·분모로 계산. 분모: 카드 노출이 있던 (세션, 서비스). 분자: 그 중 상세 방문 없이 카드에서 최초 유효 이용한 쌍", det));
		rows.add(row("분석 포괄 비율(%)", rateV(da.launchObservedShare()), rateV(db.launchObservedShare()), cov,
				basis(da.launchObservedShare()), "분모: 공식 이용하기 클릭 수. 분자: 그 중 분석 세션이 연결된 클릭 수(동의 기반)", det));
		for (String p : List.of("CARD_DIRECT", "VIA_DETAIL", "OTHER", "UNKNOWN")) {
			rows.add(row("최초 유효 이용 경로: " + pathLabel(p) + "(동의 기반)", figV(da.firstValidLaunchPairsByPath().get(p)),
					figV(db.firstValidLaunchPairsByPath().get(p)), cov, "",
					"같은 (세션, 서비스)의 최초 유효 이용하기 클릭을 경로별로 센 값(경로 비중은 네 경로 합이 분모)", det));
		}
		return rows;
	}

	static boolean custom(Extras x) {
		return x != null && "CUSTOM".equals(x.mode());
	}

	static boolean eventBased(Extras x) {
		return x != null && x.event() != null;
	}

	static String curLabel(Extras x) {
		if (eventBased(x)) {
			return "PAIR".equals(x.event().mode()) ? "이벤트 B 이후 " + x.event().windowDays() + "일" : "이벤트 이후 " + x.event().windowDays() + "일";
		}
		return custom(x) ? "기간 B(현재)" : "현재 기간";
	}

	static String prevLabel(Extras x) {
		if (eventBased(x)) {
			return "PAIR".equals(x.event().mode()) ? "이벤트 A 이후 " + x.event().windowDays() + "일" : "이벤트 이전 " + x.event().windowDays() + "일";
		}
		return custom(x) ? "기간 A(기준)" : "직전 기간";
	}

	static String eventStateLabel(String state) {
		return switch (state == null ? "" : state) {
			case "READY" -> "실제 데이터 있음";
			case "NO_DATA" -> "서비스 등록 이전(실제 데이터 없음)";
			case "PARTIAL" -> "일부가 서비스 등록 이전";
			case "NOT_COMPLETE" -> "아직 끝나지 않음";
			default -> state == null ? "" : state;
		};
	}

	static String eventKindLabel(AnalyticsEventService.EventItem e) {
		return "AUTO".equals(e.kind()) ? "자동 기록(버전 업데이트)" : "사용자 지정";
	}

	static String sourceLabel(String key) {
		return switch (key == null ? "" : key) {
			case "direct" -> "직접 접속";
			case "home" -> "홈";
			case "trending" -> "트렌딩";
			case "popular" -> "인기";
			case "latest" -> "최신";
			case "category" -> "카테고리";
			case "search" -> "WEBTER 검색";
			case "collection" -> "컬렉션";
			case "profile" -> "프로필";
			case "team" -> "팀";
			case "similar" -> "비슷한 서비스";
			case "saved" -> "저장한 서비스";
			case "google" -> "구글";
			case "naver" -> "네이버";
			case "bing" -> "빙";
			case "daum" -> "다음";
			case "duckduckgo" -> "덕덕고";
			case "chatgpt" -> "ChatGPT";
			case "perplexity" -> "Perplexity";
			case "gemini" -> "Gemini";
			case "claude" -> "Claude";
			case "copilot" -> "Copilot";
			case "instagram" -> "인스타그램";
			case "youtube" -> "유튜브";
			case "x" -> "X";
			case "messenger" -> "메신저";
			case "external" -> "기타 외부(출처 미확인)";
			default -> "출처 미확인";
		};
	}

	static String categoryLabel(String category) {
		return switch (category == null ? "" : category) {
			case SourceCatalog.INTERNAL -> "WEBTER 내부 화면";
			case SourceCatalog.GENERAL_SEARCH -> "일반 검색";
			case SourceCatalog.AI_SEARCH -> "AI 검색";
			case SourceCatalog.SNS -> "SNS·메신저";
			case SourceCatalog.DIRECT -> "직접 방문";
			default -> "출처 미확인";
		};
	}

	static String limitedReasonLabel(String reason) {
		return switch (reason == null ? "" : reason) {
			case "INSUFFICIENT_SAMPLE" -> "표본 부족";
			case "NOT_COLLECTED" -> "미수집";
			case "OUT_OF_RETENTION" -> "보관 범위 밖";
			case "RETENTION_PARTIAL" -> "원본 보관 범위 일부만 남음";
			case "BEFORE_SERVICE_CREATED" -> "서비스 등록 전 기간 포함";
			case "AFTER_PERIOD_NOT_COMPLETE" -> "비교 기간이 아직 끝나지 않음";
			default -> "비교 불가";
		};
	}

	static String pathLabel(String p) {
		return switch (p) {
			case "CARD_DIRECT" -> "카드 직접";
			case "VIA_DETAIL" -> "상세 경유";
			case "OTHER" -> "기타";
			default -> "미확인";
		};
	}

	static List<String> definitions(Dashboard d, Extras x) {
		List<String> out = definitions(d);
		if (eventBased(x)) {
			out.add("분석 이벤트는 회원이 직접 기록한 날짜(KST)이며 외부 서비스의 실제 변경 시각을 보증하지 않습니다. 이벤트 당일은 비교 구간에서 제외하고, 서비스 등록 이전이거나 아직 끝나지 않은 구간은 0건으로 채우지 않고 비교하지 않습니다. 전후 차이가 이벤트 때문이라고 단정할 수 없습니다.");
		}
		if (x != null) {
			out.add("기간 비교는 선택한 두 기간(또는 직전 동일 길이 기간)을 각각 집계해 비교합니다. 순방문자는 각 기간의 실제 모집단에서 중복을 제거하고, 전환율은 각 기간의 분자·분모로 계산하며 일별 값을 더하거나 평균하지 않습니다.");
			out.add("진행 중인 기간은 오늘(KST)까지만 집계하며 실제 집계 범위와 일수를 함께 표시합니다. 일평균은 총량을 집계한 일수로 나눈 값이고, 상세 지표는 수집한 날만 기준입니다. 동일 일수 비교를 켜면 두 기간을 짧은 쪽 일수에 맞춰 앞에서부터 자릅니다.");
			out.add("값 구분: 값(실제 0 포함)·미수집(수집하지 않은 기간)·보관 범위 밖(원본 보관 13개월을 지나 계산하지 않음)·계산 불가·분모 0은 서로 다른 상태입니다. 기준값이 0이거나 값이 없으면 변화율을 계산하지 않습니다.");
			out.add("인사이트는 규칙으로 계산한 관측 사실과 점검 제안이며, 원인이나 인과관계를 단정하지 않습니다. 표본이 최소 기준 미만이면 제공하지 않습니다.");
			out.add("유입 분류는 Referrer와 허용된 파라미터로 확인된 출처만 일반 검색·AI 검색·SNS로 분류하며, 확인할 수 없는 유입은 직접 방문 또는 출처 미확인으로 둡니다. 전체 URL과 검색어는 저장하지 않습니다.");
		}
		return out;
	}

	static List<String> definitions(Dashboard d) {
		List<String> out = new ArrayList<>();
		if (d.profile() != null) {
			out.add("프로필 지표는 분석 수집에 동의한 방문자만의 값이며, 본인과 소속 팀원의 방문은 제외합니다.");
			out.add("미수집·집계 중 표시는 실제 0건이 아닙니다. 수집이 꺼져 있던 기간은 미수집, 아직 집계가 끝나지 않은 날은 집계 중입니다.");
			out.add("순방문자는 기간 전체에서 중복을 제거한 값이며 일별 순방문자를 더해 만들지 않습니다. 원본 보관 기간(13개월)을 벗어난 기간은 계산하지 않습니다.");
			out.add("직전 기간은 선택한 기간과 같은 길이의 바로 앞 기간입니다. 기준값이 0이거나 값이 없으면 변화율을 계산하지 않습니다.");
			out.add("프로필 분석은 개인 회원 본인의 프로필 방문만 대상이며, 팀 프로필의 분석은 제공하지 않습니다.");
			out.add("모든 날짜와 시간은 한국 표준시(KST) 기준입니다.");
			return out;
		}
		out.add("공식 지표는 선택 동의와 무관한 전체 성과이고, 동의 기반 상세 지표는 분석 수집에 동의한 방문자만의 값입니다. 둘을 섞어 계산하지 않습니다.");
		out.add("이용하기 클릭은 외부 서비스에 실제 접속했거나 가입에 성공했다는 뜻이 아닙니다.");
		out.add("미수집·집계 중 표시는 실제 0건이 아닙니다. 수집이 꺼져 있던 기간은 미수집, 아직 집계가 끝나지 않은 날은 집계 중입니다.");
		out.add("순방문자는 선택한 서비스 전체에서 중복을 제거한 값이며 일별 순방문자를 더해 만들지 않습니다. 계산할 수 없는 기간은 표시하지 않습니다.");
		out.add("서비스를 여러 개 선택하면 조회·클릭·반응처럼 더할 수 있는 지표만 합산하고, 순방문자와 전환율은 전체 대상을 기준으로 다시 계산합니다.");
		out.add("컬렉션을 경유한 방문은 유입 경로 항목으로만 보여 주며 합계에 다시 더하지 않습니다.");
		out.add("직전 기간은 선택한 기간과 같은 길이의 바로 앞 기간입니다. 기준값이 0이면 변화율을 계산하지 않습니다.");
		out.add("모든 날짜와 시간은 한국 표준시(KST) 기준입니다.");
		return out;
	}

	// ---------------------------------------------------------------------------------------------------------------
	// CSV (UTF-8 BOM, 수식 삽입 방지)
	// ---------------------------------------------------------------------------------------------------------------

	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'KST'", Locale.KOREA);

	static String stamp(Instant at) {
		return at == null ? "" : ZonedDateTime.ofInstant(at, AnalyticsJobs.KST).format(STAMP);
	}

	/** 문자열 셀의 수식 삽입을 막고(맨 앞 = + - @ 탭 CR이면 작은따옴표를 붙인다) 쉼표·따옴표·줄바꿈을 따옴표로 감싼다. 숫자는 그대로 쓴다. */
	static String cell(Object v) {
		if (v == null) {
			return "";
		}
		if (v instanceof Number n) {
			return n.toString();
		}
		String s = v.toString().replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
		if (!s.isEmpty() && "=+-@\t".indexOf(s.charAt(0)) >= 0) {
			s = "'" + s;
		}
		if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0) {
			s = "\"" + s.replace("\"", "\"\"") + "\"";
		}
		return s;
	}

	private static void line(StringBuilder sb, Object... cells) {
		for (int i = 0; i < cells.length; i++) {
			if (i > 0) {
				sb.append(',');
			}
			sb.append(cell(cells[i]));
		}
		sb.append("\r\n");
	}

	byte[] csv(Dashboard d, Extras x) {
		StringBuilder sb = new StringBuilder("﻿");
		line(sb, "WEBTER 성과 분석 리포트");
		line(sb, "분석 대상", d.profile() != null ? "내 프로필" : d.collection() != null ? "컬렉션: " + d.collection().title()
				: d.targets().stream().map(t -> t.name()).collect(java.util.stream.Collectors.joining(" / ")));
		line(sb, "분석 기간(KST)", d.period().from() + " ~ " + d.period().to());
		if (eventBased(x)) {
			var ev = x.event();
			line(sb, "분석 이벤트", ev.event().date() + " " + ev.event().title() + " (" + eventKindLabel(ev.event()) + ")");
			if (ev.event().description() != null) {
				line(sb, "이벤트 설명", ev.event().description());
			}
			if (ev.other() != null) {
				line(sb, "비교 이벤트", ev.other().date() + " " + ev.other().title() + " (" + eventKindLabel(ev.other()) + ")");
			}
			line(sb, "비교 방식", "PAIR".equals(ev.mode()) ? "두 이벤트 각각의 다음 날부터 " + ev.windowDays() + "일 비교"
					: "이벤트 당일을 제외한 이전 " + ev.windowDays() + "일과 이후 " + ev.windowDays() + "일 비교");
			line(sb, prevLabel(x) + " 구간(KST)", ev.base().from() + " ~ " + ev.base().to() + " · " + eventStateLabel(ev.base().state()));
			line(sb, curLabel(x) + " 구간(KST)", ev.current().from() + " ~ " + ev.current().to() + " · " + eventStateLabel(ev.current().state()));
			line(sb, "유의", "이벤트 전후의 차이는 관찰된 값이며 이벤트 때문에 생긴 변화라고 단정할 수 없습니다.");
		}
		else if (custom(x)) {
			line(sb, "비교 방식", "두 기간 직접 선택" + (x.equalDays() ? " (동일 일수 비교)" : ""));
			line(sb, "기간 A(기준) 집계 범위(KST)", periodText(x.base()));
			line(sb, "기간 B(현재) 집계 범위(KST)", periodText(x.current()));
			if (x.overlapping()) {
				line(sb, "유의", "두 기간이 겹칩니다. 겹친 날짜는 양쪽에 모두 포함됩니다.");
			}
		}
		else {
			line(sb, "비교 기간(직전 동일 길이)", d.previousPeriod().from() + " ~ " + d.previousPeriod().to());
			if (x != null && (x.current().inProgress() || x.equalDays())) {
				line(sb, "기간 집계 범위(KST)", periodText(x.current()));
			}
		}
		line(sb, "생성 시각", stamp(d.generatedAt()));
		line(sb, "마지막 집계 시각", stamp(d.lastAggregatedAt()));
		var coverage = d.current() != null ? d.current().metrics().coverage()
				: d.profile() != null ? d.profile().current().coverage() : null;
		if (coverage != null) {
			var cov = coverage;
			line(sb, "상세 분석 수집 범위", statusLabel(cov.status()) + " (" + cov.days() + "일 중 집계 완료 " + cov.readyDays() + "일, 집계 중 "
					+ cov.aggregatingDays() + "일, 미수집 " + cov.notCollectedDays() + "일)");
		}
		for (String def : definitions(d, x)) {
			line(sb, "유의", def);
		}
		sb.append("\r\n");
		line(sb, "[요약]");
		line(sb, "지표", curLabel(x), prevLabel(x), "변화율(%)", "상태", "분자 / 분모", "정의", curLabel(x) + " 일평균", prevLabel(x) + " 일평균",
				curLabel(x) + " 값 구분", prevLabel(x) + " 값 구분", "변화 구분", "변화(%p)");
		for (SumRow r : summary(d)) {
			line(sb, r.name(), r.cur(), r.prev(), r.changePct(), r.status(), r.basis(), r.definition(), r.curAvg(), r.prevAvg(),
					kindLabel(r.curKind()), kindLabel(r.prevKind()), changeKindLabel(r.changeKind()), r.changePoints());
		}
		sb.append("\r\n");
		if (d.profile() != null) {
			line(sb, "[일별 프로필 조회(동의 기반, 날짜별 순방문자는 서로 더할 수 없음)]");
			line(sb, "날짜", "상태", "프로필 조회", "그날 순방문자");
			for (var r : d.profile().daily()) {
				line(sb, r.day().toString(), statusLabel(r.status()), r.views() == null ? "미수집" : r.views(),
						r.visitors() == null ? "미수집" : r.visitors());
			}
			sb.append("\r\n");
			line(sb, "[유입 경로별 프로필 조회(동의 기반, 경로별 방문자는 경로 간 합산 불가)]");
			line(sb, "유입 경로", "프로필 조회", "순방문자", "유입 분류", "유입 경로 이름");
			var src = d.profile().current().sources();
			if (src.rows().isEmpty()) {
				line(sb, statusLabel(src.status()));
			}
			src.rows().forEach(s -> line(sb, s.source(), s.events(), s.visitors(), categoryLabel(s.category()), sourceLabel(s.source())));
		}
		else if (d.collection() != null) {
			var c = d.collection();
			line(sb, "[일별 포함 서비스 상세 이동]");
			line(sb, "날짜", "이동 수");
			c.dailyClicks().forEach(dc -> line(sb, dc.day().toString(), dc.clicks()));
			sb.append("\r\n");
			line(sb, "[포함 서비스별 이 컬렉션 경유 이동]");
			line(sb, "서비스", "내 서비스 여부", "현재 기간", "직전 기간");
			c.items().forEach(i -> line(sb, i.name(), i.mine() ? "예" : "아니오", i.viaClicks(), i.previousViaClicks()));
		}
		else {
			List<Long> ids = d.targets().stream().map(CreatorDashboardService.TargetService::id).toList();
			if ((long) ids.size() * d.period().days() > MAX_CSV_ROWS) {
				throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
			}
			line(sb, "[일별 합계(상세 지표는 동의 기반, 날짜별 순방문자는 서로 더할 수 없음)]");
			line(sb, "날짜", "상태", "공식 조회", "공식 이용하기 클릭 수", "신규 추천", "신규 비추천", "신규 저장", "신규 리뷰", "상세 방문(동의 기반)",
					"그날 순방문자(동의 기반)");
			for (var r : d.series().daily()) {
				line(sb, r.day().toString(), statusLabel(r.detailStatus()), r.views(), r.launches(), r.recommend(), r.notRecommend(),
						r.save(), r.review(), r.detailVisits() == null ? "미수집" : r.detailVisits(),
						r.detailVisitors() == null ? "미수집" : r.detailVisitors());
			}
			sb.append("\r\n");
			line(sb, "[유입 경로별 상세 방문(동의 기반, 경로별 방문자는 경로 간 합산 불가)]");
			line(sb, "유입 경로", "상세 방문", "순방문자", "유입 분류", "유입 경로 이름");
			if (d.current().sources().rows().isEmpty()) {
				line(sb, statusLabel(d.current().sources().status()));
			}
			d.current().sources().rows().forEach(s -> line(sb, s.source(), s.events(), s.visitors(), categoryLabel(s.category()), sourceLabel(s.source())));
			sb.append("\r\n");
			line(sb, "[유입 분류별 상세 방문(동의 기반, " + prevLabel(x) + "와 " + curLabel(x) + " 비교, 분류별 방문자는 분류 간 합산 불가)]");
			line(sb, "유입 분류", curLabel(x) + " 상세 방문", curLabel(x) + " 순방문자", prevLabel(x) + " 상세 방문", prevLabel(x) + " 순방문자");
			for (String cat : List.of(SourceCatalog.GENERAL_SEARCH, SourceCatalog.AI_SEARCH, SourceCatalog.SNS, SourceCatalog.INTERNAL,
					SourceCatalog.DIRECT, SourceCatalog.UNVERIFIED)) {
				var a = group(d.current().sources(), cat);
				var b = group(d.previous().sources(), cat);
				line(sb, categoryLabel(cat), a == null ? "미수집" : a.events(), a == null ? "미수집" : a.visitors(),
						b == null ? "미수집" : b.events(), b == null ? "미수집" : b.visitors());
			}
			sb.append("\r\n");
			var official = metrics.officialDaily(ids, d.period().from(), d.period().to());
			var reactions = metrics.reactionDaily(ids, d.period().from(), d.period().to());
			line(sb, "[일별 서비스별(공식 집계)]");
			line(sb, "날짜", "서비스 ID", "서비스", "공식 조회", "공식 이용하기 클릭 수", "신규 추천", "신규 비추천", "신규 저장", "신규 리뷰");
			for (var t : d.targets()) {
				for (LocalDate day = d.period().from(); !day.isAfter(d.period().to()); day = day.plusDays(1)) {
					long[] o = official.getOrDefault(t.id(), Map.of()).getOrDefault(day, new long[2]);
					long[] r = reactions.getOrDefault(t.id(), Map.of()).getOrDefault(day, new long[4]);
					line(sb, day.toString(), t.id(), t.name(), o[0], o[1], r[0], r[1], r[2], r[3]);
				}
			}
		}
		if (x != null) {
			sb.append("\r\n");
			appendMonthly(sb, x);
			sb.append("\r\n");
			appendInsights(sb, x);
		}
		return sb.toString().getBytes(StandardCharsets.UTF_8);
	}

	static String periodText(PeriodComparisonService.PeriodInfo p) {
		String text = p.from() + " ~ " + p.to() + " (" + p.days() + "일)";
		if (p.inProgress()) {
			text += ", 요청 " + p.requestedFrom() + " ~ " + p.requestedTo() + " 중 진행 중이라 오늘까지만 집계";
		}
		if (p.trimmedForEqualDays()) {
			text += ", 동일 일수 비교를 위해 요청 " + p.requestedDays() + "일 중 앞 " + p.days() + "일만 사용";
		}
		return text;
	}

	private static AnalyticsMetricsService.GroupRow group(AnalyticsMetricsService.Sources src, String category) {
		if (src == null || "NOT_COLLECTED".equals(src.status())) {
			return null;
		}
		return src.groups().stream().filter(g -> g.category().equals(category)).findFirst()
			.orElse(new AnalyticsMetricsService.GroupRow(category, 0, 0));
	}

	private static Object figCell(Figure f) {
		return figV(f).v();
	}

	private static void appendMonthly(StringBuilder sb, Extras x) {
		boolean services = !x.monthly().isEmpty() && x.monthly().get(0).values().containsKey("views");
		line(sb, "[월별 전체 성과 추이(KST, 진행 중인 달은 오늘까지, 순방문자는 월 전체에서 중복 제거)]");
		if (services) {
			line(sb, "월", "집계 범위", "일수", "공식 조회", "공식 이용하기 클릭", "신규 반응 합계", "신규 저장", "순방문자(동의 기반)", "순방문자 값 구분");
			for (var m : x.monthly()) {
				var v = m.values();
				line(sb, m.month(), m.from() + " ~ " + m.to() + (m.inProgress() ? " (진행 중)" : ""), m.days(), figCell(v.get("views")),
						figCell(v.get("launches")), figCell(v.get("reactions")), figCell(v.get("save")), figCell(v.get("visitors")),
						kindLabel(figV(v.get("visitors")).kind()));
			}
		}
		else {
			line(sb, "월", "집계 범위", "일수", "포함 서비스 상세 이동", "상세 이동 값 구분", "신규 좋아요", "컬렉션 상세 조회(동의 기반)", "상세 조회 값 구분");
			for (var m : x.monthly()) {
				var v = m.values();
				line(sb, m.month(), m.from() + " ~ " + m.to() + (m.inProgress() ? " (진행 중)" : ""), m.days(), figCell(v.get("serviceClicks")),
						v.get("serviceClicks").status().equals("PARTIAL") ? "일부 기간만 수집" : kindLabel(figV(v.get("serviceClicks")).kind()),
						figCell(v.get("newLikes")), figCell(v.get("detailViews")), kindLabel(figV(v.get("detailViews")).kind()));
			}
		}
	}

	private static void appendInsights(StringBuilder sb, Extras x) {
		var ins = x.insights();
		line(sb, "[성과 인사이트(규칙 기반, 원인을 단정하지 않음)]");
		line(sb, "구분", "규칙", "내용", "근거");
		if (ins.items().isEmpty()) {
			line(sb, "안내", "-", "표본·변화 기준을 충족한 인사이트가 없습니다.", "");
		}
		for (var i : ins.items()) {
			line(sb, "관측 사실", i.title(), i.observation(), i.basis());
			if (i.suggestion() != null) {
				line(sb, "개선 제안", i.title(), i.suggestion(), "");
			}
		}
		sb.append("\r\n");
		line(sb, "[인사이트 제공 제한]", "최소 표본 " + ins.thresholds().minSample() + "건, 변화 기준 ±" + Math.round(ins.thresholds().changeThreshold() * 100) + "%");
		line(sb, "규칙", "사유", "현재 표본", "필요 표본");
		for (var l : ins.limited()) {
			line(sb, l.title(), limitedReasonLabel(l.reason()), l.have(), l.need());
		}
	}

}
