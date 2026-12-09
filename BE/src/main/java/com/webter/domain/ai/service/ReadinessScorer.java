package com.webter.domain.ai.service;

import com.webter.domain.ai.dto.AutofillDtos.Readiness;
import com.webter.domain.ai.fetch.HtmlExtractor;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 배포 페이지의 소개 정보 준비도 점수. 배포 링크에서 읽은 페이지만 보고 매기며 다른 자료(설명 글·README)는 반영하지 않는다.
 * 항목: 제목 15 · 소개(meta description) 20 · 공유용 제목·설명(OG) 15 · 대표 이미지 15 · 본문 제목 10 · 읽을 수 있는 본문 20 ·
 * 사이트 이름 5. 점수가 높을수록 AI 자동 채우기가 더 정확해진다는 뜻일 뿐 서비스의 품질을 보증하지 않는다.
 */
public final class ReadinessScorer {

	private static final Set<String> GENERIC_TITLES = Set.of("vite app", "react app", "document", "untitled", "next.js",
			"create next app", "index", "home", "localhost", "my app", "vue app", "angular");

	private ReadinessScorer() {
	}

	/** 페이지를 읽지 못했으면 null */
	public static Readiness score(HtmlExtractor.Page page) {
		if (page == null) {
			return null;
		}
		int score = 0;
		List<String> missing = new ArrayList<>();
		String title = trim(page.title());
		if (title.length() >= 2 && !GENERIC_TITLES.contains(title.toLowerCase(Locale.ROOT))) {
			score += 15;
		}
		else {
			missing.add("페이지 제목");
		}
		int desc = trim(page.description()).length();
		if (desc >= 40) {
			score += 20;
		}
		else if (desc >= 15) {
			score += 12;
			missing.add("더 구체적인 소개 문구");
		}
		else {
			missing.add("소개 문구(meta description)");
		}
		boolean ogTitle = !trim(page.ogTitle()).isEmpty();
		boolean ogDesc = !trim(page.ogDescription()).isEmpty();
		score += (ogTitle ? 7 : 0) + (ogDesc ? 8 : 0);
		if (!ogTitle || !ogDesc) {
			missing.add("공유용 제목·설명(OG)");
		}
		if (page.imageUrls() != null && !page.imageUrls().isEmpty()) {
			score += 15;
		}
		else {
			missing.add("대표 이미지(og:image)");
		}
		if (page.headings() != null && !page.headings().isEmpty()) {
			score += 10;
		}
		else {
			missing.add("본문 제목(h1)");
		}
		int text = trim(page.text()).length();
		if (text >= 300) {
			score += 20;
		}
		else if (text >= 80) {
			score += 10;
			missing.add("더 많은 본문 글");
		}
		else {
			missing.add("읽을 수 있는 본문 글");
		}
		if (!trim(page.siteName()).isEmpty()) {
			score += 5;
		}
		return new Readiness(score, List.copyOf(missing));
	}

	private static String trim(String s) {
		return s == null ? "" : s.trim();
	}

}
