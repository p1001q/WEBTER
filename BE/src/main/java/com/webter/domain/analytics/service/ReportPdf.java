package com.webter.domain.analytics.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfWriter;
import com.webter.domain.analytics.service.CreatorDashboardService.Dashboard;
import com.webter.domain.analytics.service.CreatorReportService.SumRow;
import com.webter.domain.analytics.service.PeriodComparisonService.Extras;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 고정 템플릿 PDF(A4). 한글은 Pretendard(OFL) 서브셋을 문서에 포함해 그린다. 그래프는 벡터로 직접 그리며 외부 이미지·URL을 읽지 않는다.
 * 구성: 대상·기간·수집 범위, 요약 지표(직전 기간 비교), 일별 추이, 유입 경로, 이용 경로, 요일·시간대, 서비스별 비교, 지표 정의.
 */
final class ReportPdf {

	private static final float W = 595;
	private static final float H = 842;
	private static final float M = 40;
	private static final Color INK = new Color(0x1f, 0x23, 0x28);
	private static final Color MUTE = new Color(0x6b, 0x72, 0x80);
	private static final Color LINE = new Color(0xe5, 0xe7, 0xeb);
	private static final Color BLUE = new Color(0x25, 0x63, 0xeb);
	private static final Color ORANGE = new Color(0xea, 0x58, 0x0c);
	private static final Color BG = new Color(0xf3, 0xf4, 0xf6);

	private final PdfContentByte cb;
	private final PdfWriter writer;
	private final Document doc;
	private final BaseFont font;
	private float y;
	private int page;
	private Extras x;

	private ReportPdf(Document doc, PdfWriter writer, BaseFont font) {
		this.doc = doc;
		this.writer = writer;
		this.cb = writer.getDirectContent();
		this.font = font;
	}

	static byte[] render(Dashboard d, List<SumRow> summary, List<String> definitions, Extras extras) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		Document doc = new Document(new Rectangle(W, H), M, M, M, M);
		try (InputStream in = ReportPdf.class.getResourceAsStream("/fonts/Pretendard-Regular.ttf")) {
			if (in == null) {
				throw new IllegalStateException("report font missing");
			}
			byte[] bytes = in.readAllBytes();
			BaseFont font = BaseFont.createFont("Pretendard-Regular.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, bytes, null);
			PdfWriter writer = PdfWriter.getInstance(doc, out);
			doc.addTitle("WEBTER 성과 분석 리포트");
			doc.addCreator("WEBTER");
			doc.open();
			ReportPdf p = new ReportPdf(doc, writer, font);
			p.x = extras;
			p.newPage();
			if (d.profile() != null) {
				p.profile(d, summary);
			}
			else if (d.collection() != null) {
				p.collection(d, summary);
			}
			else {
				p.services(d, summary);
			}
			p.definitions(definitions);
			doc.close();
		}
		catch (DocumentException | IOException e) {
			throw new IllegalStateException("report render failed", e);
		}
		return out.toByteArray();
	}

	// ---------------------------------------------------------------------------------------------------------------

	private void services(Dashboard d, List<SumRow> summary) {
		meta(d);
		eventSection();
		summaryTable(summary);
		section("일별 추이 (공식 조회·이용하기 클릭)", 190);
		var daily = d.series().daily();
		List<float[]> series = new ArrayList<>();
		float[] views = new float[daily.size()];
		float[] launches = new float[daily.size()];
		List<String> labels = new ArrayList<>();
		for (int i = 0; i < daily.size(); i++) {
			views[i] = daily.get(i).views();
			launches[i] = daily.get(i).launches();
			labels.add(daily.get(i).day().toString().substring(5));
		}
		series.add(views);
		series.add(launches);
		lineChart(series, labels, new Color[] { BLUE, ORANGE }, new String[] { "상세 조회", "이용하기 클릭 수" }, 150,
				d.versionMarkers().stream().map(m -> daysBetween(d.period().from(), m.date())).toList());
		if (!d.versionMarkers().isEmpty()) {
			note("세로 점선은 WEBTER에 기록된 버전 변경 시점입니다. 외부 서비스의 실제 배포 시각이 아니며, 변화가 변경 때문이라고 단정할 수 없습니다.");
		}
		section("유입 경로 (상세 방문, 동의 기반)", 150);
		var src = d.current().sources();
		if (src.rows().isEmpty()) {
			note(CreatorReportService.statusLabel(src.status()) + " — 수집 기록이 없어 표시하지 않습니다(0건이 아닙니다).");
		}
		else {
			List<String> names = new ArrayList<>();
			List<Float> vals = new ArrayList<>();
			src.rows().stream().limit(8).forEach(r -> {
				names.add(CreatorReportService.sourceLabel(r.source()));
				vals.add((float) r.events());
			});
			hBars(names, vals, BLUE);
			note("경로별 방문자 수는 경로 안에서 중복을 제거한 값이라 경로 간 합이 전체 순방문자와 다릅니다. 컬렉션 경유는 유입 경로로만 표시하며 합계에 다시 더하지 않습니다.");
			section("유입 분류 (일반 검색·AI 검색·SNS 등, 상세 방문)", 110);
			List<String> gn = new ArrayList<>();
			List<Float> gv = new ArrayList<>();
			src.groups().forEach(g -> {
				gn.add(CreatorReportService.categoryLabel(g.category()));
				gv.add((float) g.events());
			});
			hBars(gn, gv, ORANGE);
			note("Referrer와 허용된 파라미터로 확인된 출처만 분류합니다. 확인할 수 없는 유입은 직접 방문 또는 출처 미확인이며 AI 검색으로 추정하지 않습니다. Google 검색 결과의 AI 요약 유입은 일반 검색과 구분되지 않습니다.");
		}
		section("카드 직접 이용 vs 상세 경유 (최초 유효 이용, 동의 기반)", 110);
		var paths = d.current().metrics().detail().firstValidLaunchPairsByPath();
		long sum = 0;
		for (var f : paths.values()) {
			sum += f.value() == null ? 0 : f.value();
		}
		if (d.current().metrics().coverage().status().equals("NOT_COLLECTED") || paths.isEmpty()) {
			note("미수집 — 수집 기록이 없어 표시하지 않습니다.");
		}
		else if (sum == 0) {
			note("기간 안에 분석 세션과 연결된 이용하기 클릭이 없습니다(실제 0건).");
		}
		else {
			List<String> names = new ArrayList<>();
			List<Float> vals = new ArrayList<>();
			for (String key : List.of("CARD_DIRECT", "VIA_DETAIL", "OTHER", "UNKNOWN")) {
				var f = paths.get(key);
				names.add(CreatorReportService.pathLabel(key));
				vals.add(f == null || f.value() == null ? 0f : (float) f.value());
			}
			hBars(names, vals, ORANGE);
			note("경로 비중의 분모는 최초 유효 이용 쌍의 합이며, 경로별 전환율의 분모(카드 노출·상세 방문)와 다릅니다. 기타·미확인은 두 유형에 넣지 않습니다.");
		}
		section("요일별 (공식 조회·이용하기 클릭, KST)", 120);
		String[] dow = { "월", "화", "수", "목", "금", "토", "일" };
		List<String> wn = new ArrayList<>();
		List<Float> wv = new ArrayList<>();
		for (var b : d.series().distribution().weekday()) {
			wn.add(dow[b.key() - 1]);
			wv.add((float) (b.views() + b.launches()));
		}
		columnBars(wn, wv, BLUE, 80);
		section("시간대별 (공식 조회·이용하기 클릭, KST)", 120);
		List<String> hn = new ArrayList<>();
		List<Float> hv = new ArrayList<>();
		for (var b : d.series().distribution().hourly()) {
			hn.add(b.key() % 3 == 0 ? Integer.toString(b.key()) : "");
			hv.add((float) (b.views() + b.launches()));
		}
		columnBars(hn, hv, BLUE, 80);
		if (d.series().distribution().hourlyPartial()) {
			note("원본이 파기된 기간이 있어 시간대별 합이 전체보다 작을 수 있습니다.");
		}
		if (d.perService().size() > 1) {
			section("서비스별 비교 (더할 수 있는 지표만)", 40 + 16 * Math.min(d.perService().size(), 15));
			String[] cols = { "서비스", "조회", "이용하기 클릭 수", "신규 반응", "상세 방문(동의 기반)" };
			float[] xs = { M, 260, 330, 410, 470 };
			headerRow(cols, xs);
			int n = 0;
			for (var r : d.perService()) {
				if (n++ >= 15) {
					break;
				}
				dataRow(new String[] { clip(r.name(), 200), fmt(r.views()), fmt(r.launches()), fmt(r.reactionsAdded()),
						r.detailVisits() == null ? "미수집" : fmt(r.detailVisits()) }, xs);
			}
		}
		comparisonSections();
	}

	private void profile(Dashboard d, List<SumRow> summary) {
		meta(d);
		summaryTable(summary);
		var p = d.profile();
		section("일별 프로필 조회 (동의 기반)", 150);
		var daily = p.daily();
		float[] v = new float[daily.size()];
		List<String> labels = new ArrayList<>();
		for (int i = 0; i < v.length; i++) {
			v[i] = daily.get(i).views() == null ? 0f : daily.get(i).views();
			labels.add(daily.get(i).day().toString().substring(5));
		}
		lineChart(List.<float[]>of(v), labels, new Color[] { BLUE }, new String[] { "프로필 조회" }, 120, List.of());
		if (daily.stream().anyMatch(r -> r.views() == null)) {
			note("수집하지 않은 날은 0건이 아니라 미수집이며 그래프에는 0으로 그려집니다. 정확한 값은 CSV의 상태 열을 확인하세요.");
		}
		section("유입 경로 (프로필 조회, 동의 기반)", 150);
		var src = p.current().sources();
		if (src.rows().isEmpty()) {
			note(CreatorReportService.statusLabel(src.status()) + " — 수집 기록이 없어 표시하지 않습니다(0건이 아닙니다).");
		}
		else {
			List<String> names = new ArrayList<>();
			List<Float> vals = new ArrayList<>();
			src.rows().stream().limit(8).forEach(r -> {
				names.add(CreatorReportService.sourceLabel(r.source()));
				vals.add((float) r.events());
			});
			hBars(names, vals, BLUE);
			note("경로별 방문자 수는 경로 안에서 중복을 제거한 값이라 경로 간 합이 전체 순방문자와 다릅니다.");
		}
	}

	private void collection(Dashboard d, List<SumRow> summary) {
		meta(d);
		summaryTable(summary);
		var c = d.collection();
		section("일별 포함 서비스 상세 이동", 150);
		float[] v = new float[c.dailyClicks().size()];
		List<String> labels = new ArrayList<>();
		for (int i = 0; i < v.length; i++) {
			v[i] = c.dailyClicks().get(i).clicks();
			labels.add(c.dailyClicks().get(i).day().toString().substring(5));
		}
		lineChart(List.<float[]>of(v), labels, new Color[] { BLUE }, new String[] { "상세 이동" }, 120, List.of());
		section("포함 서비스별 이 컬렉션 경유 이동", 40 + 16 * Math.min(Math.max(c.items().size(), 1), 20));
		float[] xs = { M, 330, 420, 490 };
		headerRow(new String[] { "서비스", "내 서비스", "현재 기간", "직전 기간" }, xs);
		int n = 0;
		for (var i : c.items()) {
			if (n++ >= 20) {
				break;
			}
			dataRow(new String[] { clip(i.name(), 280), i.mine() ? "예" : "아니오", fmt(i.viaClicks()), fmt(i.previousViaClicks()) }, xs);
		}
		note("타인 서비스가 포함된 컬렉션은 이 컬렉션을 경유한 이동만 표시하며 포함 서비스의 전체 성과는 제공하지 않습니다.");
		comparisonSections();
	}

	/** 월별 전체 성과 추이와 규칙 기반 인사이트(기간 비교 확장). */
	private void comparisonSections() {
		if (x == null) {
			return;
		}
		boolean services = !x.monthly().isEmpty() && x.monthly().get(0).values().containsKey("views");
		section("월별 전체 성과 추이 (KST, 진행 중인 달은 오늘까지)", 190);
		if (x.monthly().isEmpty()) {
			note("표시할 월별 데이터가 없습니다.");
		}
		else {
			List<float[]> series = new ArrayList<>();
			int n = x.monthly().size();
			float[] a = new float[n];
			float[] b = new float[n];
			List<String> labels = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				var v = x.monthly().get(i).values();
				a[i] = value(v.get(services ? "views" : "serviceClicks"));
				b[i] = value(v.get(services ? "launches" : "newLikes"));
				labels.add(x.monthly().get(i).month().substring(2));
			}
			series.add(a);
			series.add(b);
			lineChart(series, labels, new Color[] { BLUE, ORANGE },
					services ? new String[] { "공식 조회", "공식 이용하기 클릭" } : new String[] { "상세 이동", "신규 좋아요" }, 130, List.of());
			note("값이 없는 달(미수집·보관 범위 밖)은 0건이 아니며 그래프에는 0으로 그려집니다. 정확한 값과 상태는 CSV의 월별 표를 확인하세요. 순방문자는 월 전체에서 중복을 제거한 값입니다.");
		}
		var ins = x.insights();
		section("성과 인사이트 (규칙 기반)", 80);
		note("관측 사실과 개선 제안을 구분해 보여 줍니다. 원인이나 인과관계를 단정하지 않으며 표본이 최소 기준(" + ins.thresholds().minSample()
				+ "건) 미만이면 제공하지 않습니다.");
		if (ins.items().isEmpty()) {
			note("표본·변화 기준을 충족한 인사이트가 없습니다.");
		}
		for (var i : ins.items()) {
			ensure(30);
			text(M, y, clip("· " + i.title(), 515), 9, INK);
			y -= 13;
			for (String l : wrap("관측: " + i.observation(), 500, 9)) {
				ensure(13);
				text(M + 10, y, l, 9, INK);
				y -= 12;
			}
			if (i.suggestion() != null) {
				for (String l : wrap("제안: " + i.suggestion(), 500, 9)) {
					ensure(13);
					text(M + 10, y, l, 9, BLUE);
					y -= 12;
				}
			}
			y -= 3;
		}
		if (!ins.limited().isEmpty()) {
			section("인사이트 제공 제한 (표본 부족·미수집 등)", 40);
			for (var l : ins.limited()) {
				String need = l.need() == null ? "" : " (" + (l.have() == null ? 0 : l.have()) + " / 필요 " + l.need() + ")";
				for (String line : wrap("· " + l.title() + ": " + CreatorReportService.limitedReasonLabel(l.reason()) + need, 515, 9)) {
					ensure(13);
					text(M, y, line, 9, MUTE);
					y -= 12;
				}
			}
		}
	}

	private static float value(com.webter.domain.analytics.service.AnalyticsMetricsService.Figure f) {
		return f == null || f.value() == null ? 0f : (float) f.value();
	}

	private void meta(Dashboard d) {
		text(M, y, "WEBTER 성과 분석 리포트", 18, INK);
		y -= 24;
		String target = d.profile() != null ? "내 프로필" : d.collection() != null ? "컬렉션: " + d.collection().title()
				: d.targets().stream().map(t -> t.name()).collect(java.util.stream.Collectors.joining(", "));
		for (String l : wrap("분석 대상  " + target, 515, 10)) {
			text(M, y, l, 10, INK);
			y -= 14;
		}
		if (CreatorReportService.custom(x)) {
			for (String l : wrap("기간 B(현재) 집계 범위(KST)  " + CreatorReportService.periodText(x.current()), 515, 10)) {
				text(M, y, l, 10, INK);
				y -= 14;
			}
			for (String l : wrap("기간 A(기준) 집계 범위(KST)  " + CreatorReportService.periodText(x.base())
					+ (x.equalDays() ? " · 동일 일수 비교" : ""), 515, 10)) {
				text(M, y, l, 10, INK);
				y -= 14;
			}
			if (x.overlapping()) {
				text(M, y, "두 기간이 겹칩니다. 겹친 날짜는 양쪽에 모두 포함됩니다.", 10, ORANGE);
				y -= 14;
			}
		}
		else {
			text(M, y, "분석 기간(KST)  " + d.period().from() + " ~ " + d.period().to() + " (" + d.period().days() + "일)", 10, INK);
			y -= 14;
			text(M, y, "비교 기간(직전 동일 길이)  " + d.previousPeriod().from() + " ~ " + d.previousPeriod().to(), 10, INK);
			y -= 14;
			if (x != null && x.current().inProgress()) {
				text(M, y, "진행 중인 기간은 오늘까지만 집계합니다(요청 " + x.current().requestedFrom() + " ~ " + x.current().requestedTo() + ").", 10, INK);
				y -= 14;
			}
		}
		text(M, y, "생성 시각  " + CreatorReportService.stamp(d.generatedAt()) + "    마지막 집계 시각  "
				+ (d.lastAggregatedAt() == null ? "집계 기록 없음" : CreatorReportService.stamp(d.lastAggregatedAt())), 10, INK);
		y -= 14;
		var coverage = d.current() != null ? d.current().metrics().coverage()
				: d.profile() != null ? d.profile().current().coverage() : null;
		if (coverage != null) {
			var cov = coverage;
			text(M, y, "상세 분석 수집 범위  " + CreatorReportService.statusLabel(cov.status()) + " (" + cov.days() + "일 중 집계 완료 " + cov.readyDays()
					+ ", 집계 중 " + cov.aggregatingDays() + ", 미수집 " + cov.notCollectedDays() + ")", 10, INK);
			y -= 14;
		}
		note("이용하기 클릭은 외부 서비스에 실제 접속하거나 가입에 성공했다는 뜻이 아닙니다. 미수집·집계 중은 0건이 아닙니다.");
		y -= 4;
	}

	private void summaryTable(List<SumRow> rows) {
		boolean custom = CreatorReportService.custom(x);
		boolean byEvent = CreatorReportService.eventBased(x);
		section(byEvent ? "요약 지표와 이벤트 기준 비교" : custom ? "요약 지표와 두 기간 비교" : "요약 지표와 직전 기간 비교", 40 + 15 * Math.min(rows.size(), 8));
		float[] xs = { M, 235, 285, 335, 395, 480 };
		headerRow(new String[] { "지표", byEvent ? shortLabel(CreatorReportService.curLabel(x)) : custom ? "기간 B" : "현재 기간",
				byEvent ? shortLabel(CreatorReportService.prevLabel(x)) : custom ? "기간 A" : "직전 기간", "변화", "일평균(현재/비교)", "상태" }, xs);
		for (SumRow r : rows) {
			ensure(16);
			dataRow(new String[] { clip(r.name(), 190), show(r.cur()), show(r.prev()), change(r),
					r.curAvg() == null && r.prevAvg() == null ? "-" : avgText(r.curAvg()) + " / " + avgText(r.prevAvg()), clip(r.status(), 70) }, xs);
		}
		note("변화율은 기준값이 0이거나 값이 없으면 계산하지 않고(기준 0·비교 불가로 표시) 비율 지표는 %p 차이로 표시합니다. 미수집·보관 범위 밖·계산 불가·분모 0은 실제 0건과 다른 상태이며 해당 칸에 문구로 표시합니다. 관찰된 차이이며 원인을 단정하지 않습니다.");
	}

	/** 표 머리글 폭에 맞춰 "이벤트 " 접두어를 줄인다. */
	private static String shortLabel(String s) {
		return s.replace("이벤트 ", "");
	}

	/** 선택한 분석 이벤트와 비교 구간(이벤트 기준 비교일 때만). */
	private void eventSection() {
		if (!CreatorReportService.eventBased(x)) {
			return;
		}
		var ev = x.event();
		section("분석 이벤트", 120);
		String one = ev.event().date() + "  " + ev.event().title() + "  [" + CreatorReportService.eventKindLabel(ev.event()) + "]";
		for (String l : wrap((ev.other() != null ? "이벤트 A  " : "이벤트  ") + one, 515, 10)) {
			ensure(14);
			text(M, y, l, 10, INK);
			y -= 14;
		}
		if (ev.event().description() != null) {
			for (String l : wrap("설명  " + ev.event().description().replace('\n', ' '), 500, 9)) {
				ensure(13);
				text(M + 10, y, l, 9, MUTE);
				y -= 12;
			}
		}
		if (ev.other() != null) {
			String two = ev.other().date() + "  " + ev.other().title() + "  [" + CreatorReportService.eventKindLabel(ev.other()) + "]";
			for (String l : wrap("이벤트 B  " + two, 515, 10)) {
				ensure(14);
				text(M, y, l, 10, INK);
				y -= 14;
			}
			if (ev.other().description() != null) {
				for (String l : wrap("설명  " + ev.other().description().replace('\n', ' '), 500, 9)) {
					ensure(13);
					text(M + 10, y, l, 9, MUTE);
					y -= 12;
				}
			}
		}
		ensure(28);
		text(M, y, clip(CreatorReportService.prevLabel(x) + "  " + ev.base().from() + " ~ " + ev.base().to(), 515), 9, INK);
		y -= 13;
		text(M, y, clip(CreatorReportService.curLabel(x) + "  " + ev.current().from() + " ~ " + ev.current().to(), 515), 9, INK);
		y -= 13;
		note("PAIR".equals(ev.mode()) ? "두 이벤트 각각의 다음 날부터 " + ev.windowDays() + "일을 같은 길이로 비교합니다. 날짜는 회원이 기록한 값이며 외부 서비스의 실제 변경 시각을 보증하지 않습니다. 관찰된 차이이며 이벤트 때문이라고 단정할 수 없습니다."
				: "이벤트 당일을 제외한 이전 " + ev.windowDays() + "일과 이후 " + ev.windowDays() + "일을 비교합니다. 날짜는 회원이 기록한 값이며 외부 서비스의 실제 변경 시각을 보증하지 않습니다. 관찰된 차이이며 이벤트 때문이라고 단정할 수 없습니다.");
	}

	private static String avgText(Double v) {
		return v == null ? "-" : String.valueOf(v);
	}

	private static String change(SumRow r) {
		return switch (r.changeKind() == null ? "" : r.changeKind()) {
			case "COMPUTED" -> (r.changePct() > 0 ? "+" : "") + r.changePct() + "%";
			case "POINTS" -> (r.changePoints() > 0 ? "+" : "") + r.changePoints() + "%p";
			case "BASE_ZERO" -> "기준 0";
			case "BOTH_ZERO" -> "변화 없음";
			default -> "비교 불가";
		};
	}

	private void definitions(List<String> definitions) {
		section("지표 정의와 유의사항", 60);
		for (String d : definitions) {
			for (String l : wrap("· " + d, 515, 9)) {
				ensure(13);
				text(M, y, l, 9, INK);
				y -= 13;
			}
		}
		y -= 4;
		ensure(14);
		text(M, y, "각 지표의 분자·분모·원천은 요약 표의 정의(CSV 파일의 정의 열)를 따릅니다.", 9, MUTE);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// 그리기 도구
	// ---------------------------------------------------------------------------------------------------------------

	private void newPage() {
		if (page > 0) {
			doc.newPage();
		}
		page++;
		y = H - M - 10;
		text(W - M - 60, 24, "WEBTER · " + page + "쪽", 8, MUTE);
	}

	private void ensure(float need) {
		if (y - need < M + 20) {
			newPage();
		}
	}

	private void section(String title, float need) {
		ensure(Math.min(need, 300) + 22);
		y -= 8;
		text(M, y, title, 12, INK);
		y -= 6;
		cb.setColorStroke(LINE);
		cb.setLineWidth(0.8f);
		cb.moveTo(M, y);
		cb.lineTo(W - M, y);
		cb.stroke();
		y -= 14;
	}

	private void note(String s) {
		for (String l : wrap(s, 515, 8)) {
			ensure(12);
			text(M, y, l, 8, MUTE);
			y -= 11;
		}
		y -= 2;
	}

	private void headerRow(String[] cols, float[] xs) {
		ensure(20);
		cb.setColorFill(BG);
		cb.rectangle(M - 2, y - 4, W - 2 * M + 4, 15);
		cb.fill();
		for (int i = 0; i < cols.length; i++) {
			text(xs[i], y, cols[i], 9, INK);
		}
		y -= 17;
	}

	private void dataRow(String[] cols, float[] xs) {
		ensure(15);
		for (int i = 0; i < cols.length; i++) {
			text(xs[i], y, cols[i], 9, INK);
		}
		cb.setColorStroke(LINE);
		cb.setLineWidth(0.4f);
		cb.moveTo(M, y - 4);
		cb.lineTo(W - M, y - 4);
		cb.stroke();
		y -= 15;
	}

	private void text(float x, float yy, String s, float size, Color color) {
		cb.beginText();
		cb.setFontAndSize(font, size);
		cb.setColorFill(color);
		cb.setTextMatrix(x, yy);
		cb.showText(clean(s));
		cb.endText();
	}

	private void textRight(float x, float yy, String s, float size, Color color) {
		float w = font.getWidthPoint(clean(s), size);
		text(x - w, yy, s, size, color);
	}

	private void textCenter(float x, float yy, String s, float size, Color color) {
		float w = font.getWidthPoint(clean(s), size);
		text(x - w / 2, yy, s, size, color);
	}

	/** 제어 문자는 공백으로 바꾼다(글꼴에 없는 문자는 건너뛴다). */
	private static String clean(String s) {
		StringBuilder sb = new StringBuilder(s.length());
		s.codePoints().forEach(cp -> sb.appendCodePoint(Character.isISOControl(cp) ? ' ' : cp));
		return sb.toString();
	}

	private String clip(String s, float width) {
		String t = clean(s);
		if (font.getWidthPoint(t, 9) <= width) {
			return t;
		}
		while (t.length() > 1 && font.getWidthPoint(t + "…", 9) > width) {
			t = t.substring(0, t.length() - 1);
		}
		return t + "…";
	}

	private List<String> wrap(String s, float width, float size) {
		List<String> lines = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			String next = cur.toString() + new String(Character.toChars(cp));
			if (font.getWidthPoint(clean(next), size) > width && cur.length() > 0) {
				lines.add(cur.toString());
				cur = new StringBuilder(new String(Character.toChars(cp)).stripLeading());
			}
			else {
				cur = new StringBuilder(next);
			}
		}
		if (cur.length() > 0) {
			lines.add(cur.toString());
		}
		return lines;
	}

	private static String fmt(long v) {
		return NumberFormat.getIntegerInstance(Locale.KOREA).format(v);
	}

	private static String show(Object o) {
		if (o instanceof Long l) {
			return fmt(l);
		}
		if (o instanceof Double dd) {
			return dd + "%";
		}
		return String.valueOf(o);
	}

	private static int daysBetween(LocalDate from, LocalDate to) {
		return (int) (to.toEpochDay() - from.toEpochDay());
	}

	private void lineChart(List<float[]> series, List<String> labels, Color[] colors, String[] names, float h, List<Integer> markers) {
		ensure(h + 40);
		float left = M + 34;
		float right = W - M;
		float top = y;
		float bottom = y - h;
		float max = 1;
		for (float[] s : series) {
			for (float v : s) {
				max = Math.max(max, v);
			}
		}
		max = niceMax(max);
		cb.setLineWidth(0.4f);
		cb.setColorStroke(LINE);
		for (int g = 0; g <= 4; g++) {
			float gy = bottom + (top - bottom) * g / 4;
			cb.moveTo(left, gy);
			cb.lineTo(right, gy);
			cb.stroke();
			textRight(left - 4, gy - 3, fmt(Math.round(max * g / 4)), 7, MUTE);
		}
		int n = labels.size();
		float step = n > 1 ? (right - left) / (n - 1) : 0;
		for (int s = 0; s < series.size(); s++) {
			cb.setColorStroke(colors[s]);
			cb.setLineWidth(1.4f);
			float[] v = series.get(s);
			for (int i = 0; i < n; i++) {
				float px = n > 1 ? left + step * i : (left + right) / 2;
				float py = bottom + (top - bottom) * v[i] / max;
				if (i == 0) {
					cb.moveTo(px, py);
				}
				else {
					cb.lineTo(px, py);
				}
			}
			cb.stroke();
		}
		cb.setColorStroke(MUTE);
		cb.setLineWidth(0.6f);
		cb.setLineDash(3, 3);
		for (int m : markers) {
			if (m >= 0 && m < n) {
				float px = n > 1 ? left + step * m : (left + right) / 2;
				cb.moveTo(px, bottom);
				cb.lineTo(px, top);
				cb.stroke();
			}
		}
		cb.setLineDash(0);
		int every = Math.max(1, (int) Math.ceil(n / 8.0));
		for (int i = 0; i < n; i += every) {
			float px = n > 1 ? left + step * i : (left + right) / 2;
			textCenter(px, bottom - 11, labels.get(i), 7, MUTE);
		}
		float lx = left;
		for (int s = 0; s < names.length; s++) {
			cb.setColorFill(colors[s]);
			cb.rectangle(lx, bottom - 28, 8, 8);
			cb.fill();
			text(lx + 11, bottom - 27, names[s], 8, INK);
			lx += 90;
		}
		y = bottom - 40;
	}

	private static float niceMax(float v) {
		double p = Math.pow(10, Math.floor(Math.log10(v)));
		double f = v / p;
		double nice = f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10;
		return (float) (nice * p);
	}

	private void hBars(List<String> names, List<Float> vals, Color color) {
		float max = 1;
		for (float v : vals) {
			max = Math.max(max, v);
		}
		for (int i = 0; i < names.size(); i++) {
			ensure(16);
			text(M, y, clip(names.get(i), 90), 9, INK);
			float bw = 300 * vals.get(i) / max;
			cb.setColorFill(color);
			cb.rectangle(M + 100, y - 2, Math.max(bw, vals.get(i) > 0 ? 1 : 0), 9);
			cb.fill();
			text(M + 106 + bw, y, fmt(Math.round(vals.get(i))), 9, INK);
			y -= 15;
		}
	}

	private void columnBars(List<String> names, List<Float> vals, Color color, float h) {
		ensure(h + 30);
		float max = 1;
		for (float v : vals) {
			max = Math.max(max, v);
		}
		float width = W - 2 * M;
		float slot = width / names.size();
		float bottom = y - h;
		for (int i = 0; i < names.size(); i++) {
			float bh = h * vals.get(i) / max;
			cb.setColorFill(color);
			cb.rectangle(M + slot * i + slot * 0.15f, bottom, slot * 0.7f, bh);
			cb.fill();
			textCenter(M + slot * i + slot / 2, bottom - 11, names.get(i), 8, MUTE);
		}
		y = bottom - 22;
	}

}
