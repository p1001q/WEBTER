package com.webter.domain.webservice.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 검색어에 들어 있는 표현을 서비스 카테고리로 연결한다. 외부 호출·오타 보정 없이 정해 둔 목록과만 비교한다.
 * 검색어와 표현은 소문자로 바꾸고 공백을 지워 비교하며, 표현이 검색어 안에 들어 있으면 연결한다(예: "엑셀 같은 것" → 엑셀).
 * 영문·숫자로만 된 짧은 표현(ai, pdf 등)은 다른 단어의 일부에 걸리지 않도록 단어 단위로만 비교한다.
 */
public final class SearchExpressions {

	/** 단어 단위로만 비교하는 영문·숫자 표현의 최대 길이 */
	static final int SHORT_ASCII_MAX = 3;

	private static final Pattern ASCII_WORD = Pattern.compile("[a-z0-9]+");

	/** 카테고리 코드(노출 순서) → 표현 */
	private static final Map<String, List<String>> EXPRESSIONS = new LinkedHashMap<>();

	static {
		EXPRESSIONS.put("PLAY", List.of("심심", "심심풀이", "킬링타임", "시간때우기", "놀거리", "놀만한", "게임", "퍼즐", "퀴즈",
				"심리테스트", "밸런스게임", "운세", "타로", "오락"));
		EXPRESSIONS.put("CREATIVE", List.of("디자인", "그림", "드로잉", "일러스트", "이미지", "사진", "영상", "음악", "작곡", "폰트",
				"색상", "로고", "글쓰기", "포토샵"));
		EXPRESSIONS.put("LIFE", List.of("일상", "가계부", "금융", "재테크", "요리", "레시피", "맛집", "건강", "운동", "다이어트",
				"여행", "쇼핑", "취미", "모임", "커뮤니티", "채팅", "매칭", "sns"));
		EXPRESSIONS.put("LEARNING", List.of("공부", "학습", "시험", "수능", "토익", "영어", "외국어", "자격증", "암기", "강의",
				"교육", "뉴스", "지식"));
		EXPRESSIONS.put("TOOLS", List.of("도구", "엑셀", "excel", "스프레드시트", "표계산", "업무", "일정", "할일", "투두", "todo",
				"메모", "협업", "캘린더", "계산기", "변환", "pdf", "번역", "타이머", "qr", "ai", "자동화"));
		EXPRESSIONS.put("ETC", List.of("개발", "코딩", "프로그래밍", "api", "json", "정규식", "github", "디버깅"));
	}

	private SearchExpressions() {
	}

	/** 검색어의 표현과 연결된 카테고리 코드(노출 순서, 중복 없음). 연결된 표현이 없으면 빈 목록이다. */
	public static List<String> categoriesFor(String query) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		String lower = query.toLowerCase(Locale.ROOT);
		String compact = normalize(lower);
		List<String> asciiWords = ASCII_WORD.matcher(lower).results().map(r -> r.group()).toList();
		List<String> result = new ArrayList<>();
		EXPRESSIONS.forEach((category, expressions) -> {
			for (String expression : expressions) {
				if (matches(expression, compact, asciiWords)) {
					result.add(category);
					return;
				}
			}
		});
		return List.copyOf(result);
	}

	/** 표현 목록(테스트·점검용). 카테고리 코드 → 표현 */
	static Map<String, List<String>> expressions() {
		return EXPRESSIONS;
	}

	private static boolean matches(String expression, String compact, List<String> asciiWords) {
		String e = normalize(expression.toLowerCase(Locale.ROOT));
		if (e.length() <= SHORT_ASCII_MAX && ASCII_WORD.matcher(e).matches()) {
			return asciiWords.contains(e);
		}
		return compact.contains(e);
	}

	private static String normalize(String s) {
		return s.replaceAll("\\s+", "");
	}

}
