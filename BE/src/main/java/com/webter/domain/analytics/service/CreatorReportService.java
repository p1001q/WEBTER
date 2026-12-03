package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsMetricsService.Figure;
import com.webter.domain.analytics.service.AnalyticsMetricsService.Rate;
import com.webter.domain.analytics.service.CreatorDashboardService.Dashboard;
import com.webter.domain.analytics.service.CreatorDashboardService.Snapshot;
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
 * 제작자 분석 PDF·CSV 리포트. 대시보드와 같은 {@link CreatorDashboardService} 결과를 그대로 쓰고, 파일은 요청마다 만들어 바로 내려주며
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

	/** 요약 표 한 줄. cur·prev는 Long(값), Double(비율, %), String(상태 문구) 중 하나다. */
	record SumRow(String name, Object cur, Object prev, Double changePct, String status, String basis, String definition) {
	}

	private final CreatorDashboardService dashboards;
	private final AnalyticsMetricsService metrics;

	private final Map<UUID, Deque<Long>> recent = new ConcurrentHashMap<>();
	private final Semaphore slots = new Semaphore(CONCURRENT);

	@org.springframework.beans.factory.annotation.Value("${app.analytics.report-min-interval-ms:3000}")
	private long minIntervalMs = DEFAULT_MIN_INTERVAL_MS;

	public Report build(UUID viewer, String format, String scope, List<Long> serviceIds, Long collectionId,
			String profileId, LocalDate from, LocalDate to) {
		boolean pdf = "pdf".equalsIgnoreCase(format);
		if (!pdf && !"csv".equalsIgnoreCase(format)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (viewer == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		// 권한 재검증은 대시보드와 같은 경로에서 한다. 한도는 권한이 없는 요청에는 소모하지 않는다.
		Dashboard d = "profile".equalsIgnoreCase(scope) ? dashboards.profile(viewer, profileId, from, to)
				: "collection".equalsIgnoreCase(scope)
						? dashboards.collection(viewer, collectionId == null ? -1 : collectionId, from, to)
						: dashboards.services(viewer, serviceIds, from, to);
		if (d.targets().isEmpty() && d.collection() == null && d.profile() == null) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		throttle(viewer);
		if (!slots.tryAcquire()) {
			throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
		}
		try {
			String name = "webter-analytics-" + d.period().from().toString().replace("-", "") + "-"
					+ d.period().to().toString().replace("-", "");
			if (pdf) {
				return new Report(ReportPdf.render(d, summary(d), definitions(d)), name + ".pdf", "application/pdf");
			}
			return new Report(csv(d), name + ".csv", "text/csv; charset=UTF-8");
		}
		finally {
			slots.release();
		}
	}

	private void throttle(UUID viewer) {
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

	private static Object fig(Figure f) {
		return f == null ? "미수집" : f.value() != null ? f.value() : f.status().equals("UNAVAILABLE") ? "계산 불가" : statusLabel(f.status());
	}

	private static Object rate(Rate r) {
		if (r == null || r.numerator() == null) {
			return r == null ? "미수집" : statusLabel(r.status());
		}
		if (r.rate() == null) {
			return "해당 없음(분모 0)";
		}
		return Math.round(r.rate() * 1000) / 10.0;
	}

	private static String basis(Rate r) {
		return r == null || r.numerator() == null ? "" : r.numerator() + " / " + r.denominator();
	}

	private static Double change(Object cur, Object prev) {
		if (cur instanceof Long c && prev instanceof Long p && p != 0) {
			return Math.round((double) (c - p) / p * 1000) / 10.0;
		}
		return null;
	}

	private static SumRow row(String name, Object cur, Object prev, String status, String basis, String def) {
		return new SumRow(name, cur, prev, change(cur, prev), status, basis, def);
	}

	static List<SumRow> summary(Dashboard d) {
		List<SumRow> rows = new ArrayList<>();
		if (d.profile() != null) {
			var a = d.profile().current();
			var b = d.profile().previous();
			String cov = statusLabel(a.coverage().status());
			rows.add(row("프로필 조회(동의 기반)", fig(a.views()), fig(b.views()), cov, "",
					"선택 동의한 방문자의 개인 프로필 조회 이벤트 수. 본인 방문은 제외"));
			rows.add(row("프로필 순방문자(동의 기반)", fig(a.visitors()), fig(b.visitors()), cov, "",
					"기간 안에 중복을 제거한 프로필 방문 행위자 수. 일별 값을 합산하지 않으며 원본 보관(13개월) 밖 기간은 계산하지 않음"));
			return rows;
		}
		if (d.collection() != null) {
			var c = d.collection();
			rows.add(row("모음터 좋아요(기간 내 신규, 현재 유지 중인 것)", c.newLikes(), c.previousNewLikes(), "집계 완료", "",
					"기간 안에 누른 좋아요 중 지금도 유지된 수"));
			rows.add(row("포함 서비스 상세 이동", c.serviceClicks(), c.previousServiceClicks(), statusLabel(c.clickStatus()), "",
					"이 모음터에서 포함 서비스 상세로 이동한 유효 횟수(본인·팀원·한도 초과 제외). 원본은 90일만 보관"));
			rows.add(row("모음터 상세 조회(동의 기반)", c.detailViews() != null ? (Object) c.detailViews() : statusLabel(c.viewsStatus()),
					"", statusLabel(c.viewsStatus()), "", "선택 동의한 방문자의 모음터 상세 조회 이벤트 수"));
			return rows;
		}
		Snapshot a = d.current();
		Snapshot b = d.previous();
		String cov = statusLabel(a.metrics().coverage().status());
		String official = "공식 집계";
		rows.add(row("상세 조회(공식)", a.metrics().official().views(), b.metrics().official().views(), official, "",
				"집계에 포함된 상세 조회 수. 선택 동의와 무관하며 본인·팀원·제한 건 제외"));
		rows.add(row("이용하기 클릭(공식)", a.metrics().official().launches(), b.metrics().official().launches(), official, "",
				"집계에 포함된 이용하기 버튼 클릭 수. 외부 서비스에 실제 접속하거나 가입에 성공했다는 뜻이 아님"));
		var ra = a.reactions();
		var rb = b.reactions();
		rows.add(row("신규 추천", ra.recommend().added(), rb.recommend().added(), official, "", "기간 안 추천 신규 횟수"));
		rows.add(row("추천 취소", ra.recommend().cancelled(), rb.recommend().cancelled(), official, "", "기간 안 추천 취소 횟수"));
		rows.add(row("신규 비추천", ra.notRecommend().added(), rb.notRecommend().added(), official, "", "기간 안 비추천 신규 횟수"));
		rows.add(row("비추천 취소", ra.notRecommend().cancelled(), rb.notRecommend().cancelled(), official, "", "기간 안 비추천 취소 횟수"));
		rows.add(row("신규 저장", ra.save().added(), rb.save().added(), official, "", "기간 안 저장 신규 횟수"));
		rows.add(row("저장 취소", ra.save().cancelled(), rb.save().cancelled(), official, "", "기간 안 저장 취소 횟수"));
		rows.add(row("신규 리뷰", ra.review().added(), rb.review().added(), official, "", "기간 안 리뷰 신규 횟수(제작자 리뷰·비공개 제외)"));
		rows.add(row("리뷰 삭제", ra.review().cancelled(), rb.review().cancelled(), official, "", "기간 안 리뷰 삭제 횟수"));
		var da = a.metrics().detail();
		var db = b.metrics().detail();
		rows.add(row("순방문자(상세 방문, 동의 기반)", fig(da.detailVisitors()), fig(db.detailVisitors()), cov, "",
				"선택한 서비스 전체에서 중복 제거한 상세 방문 행위자 수. 일별 값을 합산하지 않음"));
		rows.add(row("신규 방문자", fig(a.visitors().newVisitors()), fig(b.visitors().newVisitors()), cov, "",
				"기간 시작 전 같은 서비스 상세 방문 기록이 없는 순방문자"));
		rows.add(row("재방문자", fig(a.visitors().returningVisitors()), fig(b.visitors().returningVisitors()), cov, "",
				"기간 시작 전 같은 서비스 상세 방문 기록이 있는 순방문자"));
		rows.add(row("상세 방문 세션(동의 기반)", fig(da.detailVisitSessions()), fig(db.detailVisitSessions()), cov, "", "상세 방문이 있는 고유 세션 수"));
		rows.add(row("이용 세션(동의 기반)", fig(da.launchSessions()), fig(db.launchSessions()), cov, "", "이용하기 클릭이 연결된 고유 세션 수"));
		rows.add(row("카드 노출(동의 기반)", fig(a.impressions().impressionEvents()), fig(b.impressions().impressionEvents()), cov, "",
				"카드가 면적 50% 이상 1초 이상 표시된 이벤트 수"));
		rows.add(new SumRow("카드 노출 대비 상세 이동률(%)", rate(a.impressions().detailTransition()), rate(b.impressions().detailTransition()),
				null, cov, basis(a.impressions().detailTransition()),
				"분모: 카드 노출이 있던 (세션, 서비스). 분자: 그 중 노출 뒤 같은 세션에서 상세를 방문한 쌍"));
		rows.add(new SumRow("상세 방문 후 이용하기 전환율(%)", rate(da.viaDetailConversion()), rate(db.viaDetailConversion()), null, cov,
				basis(da.viaDetailConversion()), "분모: 상세 방문이 있는 (세션, 서비스). 분자: 그 중 상세 방문 뒤 최초 유효 이용하기 클릭한 쌍"));
		rows.add(new SumRow("카드 직접 이용 전환율(%)", rate(da.cardDirectConversion()), rate(db.cardDirectConversion()), null, cov,
				basis(da.cardDirectConversion()), "분모: 카드 노출이 있던 (세션, 서비스). 분자: 그 중 상세 방문 없이 카드에서 최초 유효 이용한 쌍"));
		rows.add(new SumRow("분석 포괄 비율(%)", rate(da.launchObservedShare()), rate(db.launchObservedShare()), null, cov,
				basis(da.launchObservedShare()), "분모: 공식 이용하기 클릭 수. 분자: 그 중 분석 세션이 연결된 클릭 수(동의 기반)"));
		for (String p : List.of("CARD_DIRECT", "VIA_DETAIL", "OTHER", "UNKNOWN")) {
			rows.add(row("최초 유효 이용 경로: " + pathLabel(p) + "(동의 기반)", fig(da.firstValidLaunchPairsByPath().get(p)),
					fig(db.firstValidLaunchPairsByPath().get(p)), cov, "",
					"같은 (세션, 서비스)의 최초 유효 이용하기 클릭을 경로별로 센 값(경로 비중은 네 경로 합이 분모)"));
		}
		return rows;
	}

	static String pathLabel(String p) {
		return switch (p) {
			case "CARD_DIRECT" -> "카드 직접";
			case "VIA_DETAIL" -> "상세 경유";
			case "OTHER" -> "기타";
			default -> "미확인";
		};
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
		out.add("모음터를 경유한 방문은 유입 경로 항목으로만 보여 주며 합계에 다시 더하지 않습니다.");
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

	byte[] csv(Dashboard d) {
		StringBuilder sb = new StringBuilder("﻿");
		line(sb, "WEBTER 제작자 분석 리포트");
		line(sb, "분석 대상", d.profile() != null ? "내 프로필" : d.collection() != null ? "모음터: " + d.collection().title()
				: d.targets().stream().map(t -> t.name()).collect(java.util.stream.Collectors.joining(" / ")));
		line(sb, "분석 기간(KST)", d.period().from() + " ~ " + d.period().to());
		line(sb, "비교 기간(직전 동일 길이)", d.previousPeriod().from() + " ~ " + d.previousPeriod().to());
		line(sb, "생성 시각", stamp(d.generatedAt()));
		line(sb, "마지막 집계 시각", stamp(d.lastAggregatedAt()));
		var coverage = d.current() != null ? d.current().metrics().coverage()
				: d.profile() != null ? d.profile().current().coverage() : null;
		if (coverage != null) {
			var cov = coverage;
			line(sb, "상세 분석 수집 범위", statusLabel(cov.status()) + " (" + cov.days() + "일 중 집계 완료 " + cov.readyDays() + "일, 집계 중 "
					+ cov.aggregatingDays() + "일, 미수집 " + cov.notCollectedDays() + "일)");
		}
		for (String def : definitions(d)) {
			line(sb, "유의", def);
		}
		sb.append("\r\n");
		line(sb, "[요약]");
		line(sb, "지표", "현재 기간", "직전 기간", "변화율(%)", "상태", "분자 / 분모", "정의");
		for (SumRow r : summary(d)) {
			line(sb, r.name(), r.cur(), r.prev(), r.changePct(), r.status(), r.basis(), r.definition());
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
			line(sb, "유입 경로", "프로필 조회", "순방문자");
			var src = d.profile().current().sources();
			if (src.rows().isEmpty()) {
				line(sb, statusLabel(src.status()));
			}
			src.rows().forEach(s -> line(sb, s.source(), s.events(), s.visitors()));
		}
		else if (d.collection() != null) {
			var c = d.collection();
			line(sb, "[일별 포함 서비스 상세 이동]");
			line(sb, "날짜", "이동 수");
			c.dailyClicks().forEach(x -> line(sb, x.day().toString(), x.clicks()));
			sb.append("\r\n");
			line(sb, "[포함 서비스별 이 모음터 경유 이동]");
			line(sb, "서비스", "내 서비스 여부", "현재 기간", "직전 기간");
			c.items().forEach(i -> line(sb, i.name(), i.mine() ? "예" : "아니오", i.viaClicks(), i.previousViaClicks()));
		}
		else {
			List<Long> ids = d.targets().stream().map(CreatorDashboardService.TargetService::id).toList();
			if ((long) ids.size() * d.period().days() > MAX_CSV_ROWS) {
				throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
			}
			line(sb, "[일별 합계(상세 지표는 동의 기반, 날짜별 순방문자는 서로 더할 수 없음)]");
			line(sb, "날짜", "상태", "공식 조회", "공식 이용하기 클릭", "신규 추천", "신규 비추천", "신규 저장", "신규 리뷰", "상세 방문(동의 기반)",
					"그날 순방문자(동의 기반)");
			for (var r : d.series().daily()) {
				line(sb, r.day().toString(), statusLabel(r.detailStatus()), r.views(), r.launches(), r.recommend(), r.notRecommend(),
						r.save(), r.review(), r.detailVisits() == null ? "미수집" : r.detailVisits(),
						r.detailVisitors() == null ? "미수집" : r.detailVisitors());
			}
			sb.append("\r\n");
			line(sb, "[유입 경로별 상세 방문(동의 기반, 경로별 방문자는 경로 간 합산 불가)]");
			line(sb, "유입 경로", "상세 방문", "순방문자");
			if (d.current().sources().rows().isEmpty()) {
				line(sb, statusLabel(d.current().sources().status()));
			}
			d.current().sources().rows().forEach(s -> line(sb, s.source(), s.events(), s.visitors()));
			sb.append("\r\n");
			var official = metrics.officialDaily(ids, d.period().from(), d.period().to());
			var reactions = metrics.reactionDaily(ids, d.period().from(), d.period().to());
			line(sb, "[일별 서비스별(공식 집계)]");
			line(sb, "날짜", "서비스 ID", "서비스", "공식 조회", "공식 이용하기 클릭", "신규 추천", "신규 비추천", "신규 저장", "신규 리뷰");
			for (var t : d.targets()) {
				for (LocalDate day = d.period().from(); !day.isAfter(d.period().to()); day = day.plusDays(1)) {
					long[] o = official.getOrDefault(t.id(), Map.of()).getOrDefault(day, new long[2]);
					long[] r = reactions.getOrDefault(t.id(), Map.of()).getOrDefault(day, new long[4]);
					line(sb, day.toString(), t.id(), t.name(), o[0], o[1], r[0], r[1], r[2], r[3]);
				}
			}
		}
		return sb.toString().getBytes(StandardCharsets.UTF_8);
	}

}
