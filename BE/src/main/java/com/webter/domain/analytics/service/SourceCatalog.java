package com.webter.domain.analytics.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 분석 유입 출처(entry_source·previous_source)의 허용 값과 분류. 클라이언트(FE ownAnalytics.ts)가 보내는 값과 반드시 같은 목록을 쓴다.
 * 분류: INTERNAL(WEBTER 안의 화면), GENERAL_SEARCH(일반 검색), AI_SEARCH(AI 검색), SNS(SNS·메신저), DIRECT(직접 방문),
 * UNVERIFIED(출처 미확인). Referrer가 없거나 확인할 수 없는 출처, 일반 검색과 구분할 수 없는 유입(예: Google AI Overview)은 AI 검색으로 분류하지 않는다.
 */
public final class SourceCatalog {

	public static final String INTERNAL = "INTERNAL";
	public static final String GENERAL_SEARCH = "GENERAL_SEARCH";
	public static final String AI_SEARCH = "AI_SEARCH";
	public static final String SNS = "SNS";
	public static final String DIRECT = "DIRECT";
	public static final String UNVERIFIED = "UNVERIFIED";

	/** 출처 키 → 분류(삽입 순서 유지) */
	private static final Map<String, String> CATEGORY = new LinkedHashMap<>();

	static {
		CATEGORY.put("direct", DIRECT);
		for (String s : new String[] { "home", "trending", "popular", "latest", "category", "search", "collection", "profile", "team",
				"similar", "saved" }) {
			CATEGORY.put(s, INTERNAL);
		}
		for (String s : new String[] { "google", "naver", "bing", "daum", "duckduckgo" }) {
			CATEGORY.put(s, GENERAL_SEARCH);
		}
		for (String s : new String[] { "chatgpt", "perplexity", "gemini", "claude", "copilot" }) {
			CATEGORY.put(s, AI_SEARCH);
		}
		for (String s : new String[] { "instagram", "youtube", "x", "messenger" }) {
			CATEGORY.put(s, SNS);
		}
		CATEGORY.put("external", UNVERIFIED);
	}

	/** 수집 시 허용하는 출처 */
	public static final Set<String> ALL = Set.copyOf(CATEGORY.keySet());

	private SourceCatalog() {
	}

	/** 알 수 없는 값(과거의 'unknown' 등)은 출처 미확인이다. */
	public static String category(String source) {
		return CATEGORY.getOrDefault(source, UNVERIFIED);
	}

	/** SQL 열을 분류 문자열로 바꾸는 CASE 식. 허용 목록은 상수라 값을 직접 이어 붙여도 주입 위험이 없다. */
	static String categorySql(String column) {
		StringBuilder sb = new StringBuilder("CASE");
		for (String cat : new String[] { INTERNAL, GENERAL_SEARCH, AI_SEARCH, SNS, DIRECT }) {
			StringBuilder in = new StringBuilder();
			CATEGORY.forEach((k, v) -> {
				if (v.equals(cat)) {
					in.append(in.length() == 0 ? "" : ",").append('\'').append(k).append('\'');
				}
			});
			sb.append(" WHEN ").append(column).append(" IN (").append(in).append(") THEN '").append(cat).append('\'');
		}
		return sb.append(" ELSE '").append(UNVERIFIED).append("' END").toString();
	}

}
