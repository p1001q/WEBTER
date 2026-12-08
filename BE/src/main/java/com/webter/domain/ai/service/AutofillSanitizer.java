package com.webter.domain.ai.service;

import com.webter.global.validation.ProfanityFilter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * AI가 만든 구조화 응답을 기존 등록 필드 규칙으로 걸러낸다. 규칙을 넘거나 허용값이 아니면 그 항목만 빈칸으로 둔다
 * (등록 양식에 틀린 값이 들어가지 않게 하고, 불확실하면 비운다는 정책에 맞춘다).
 */
@org.springframework.stereotype.Component
public final class AutofillSanitizer {

	public static final int NAME_MAX = 30;
	public static final int TAGLINE_MAX = 60;
	/** 등록 화면의 상세 설명 입력 한도와 같다 */
	public static final int DESCRIPTION_MAX = 2000;
	public static final int TAG_MAX = 10;
	public static final int TAG_LENGTH = 30;
	public static final int CATEGORY_MAX = 3;

	private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]");
	// 실행·삽입될 수 있는 태그와 주석만 지운다(마크다운 코드 조각의 <a> 같은 표기는 그대로 둔다)
	private static final Pattern HTML_TAG = Pattern.compile(
			"(?is)</?(?:script|style|iframe|object|embed|link|meta|base|form|input|button|svg|math|template|frame|frameset|applet)\\b[^>]*>|<!--.*?-->");
	// 마크다운 이미지는 지운다(AI가 외부 이미지를 끼워 넣지 못하게 한다)
	private static final Pattern IMAGE = Pattern.compile("!\\[[^\\]\\n]*\\]\\([^)\\n]*\\)");
	private static final Pattern UNSAFE_LINK = Pattern
		.compile("(?i)\\]\\(\\s*(?:javascript|data|vbscript|file):(?:[^()\\n]|\\([^()\\n]*\\))*\\)");

	public record Fields(String name, String tagline, String description, List<String> categories, List<String> tags) {
	}

	private final ProfanityFilter profanity;

	public AutofillSanitizer(ProfanityFilter profanity) {
		this.profanity = profanity;
	}

	public Fields sanitize(JsonNode json, Set<String> allowedCategories) {
		return new Fields(oneLine(json.path("name").asString(""), NAME_MAX),
				oneLine(json.path("tagline").asString(""), TAGLINE_MAX), description(json.path("description").asString("")),
				categories(json.path("categories"), allowedCategories), tags(json.path("tags")));
	}

	String oneLine(String raw, int max) {
		String s = CONTROL.matcher(raw == null ? "" : raw).replaceAll(" ").replaceAll("\\s+", " ").trim();
		s = HTML_TAG.matcher(s).replaceAll("").trim();
		if (s.isEmpty() || s.codePointCount(0, s.length()) > max || profanity.contains(s)) return "";
		return s;
	}

	String description(String raw) {
		String s = CONTROL.matcher(raw == null ? "" : raw).replaceAll(" ");
		s = HTML_TAG.matcher(s).replaceAll("");
		s = IMAGE.matcher(s).replaceAll("");
		s = UNSAFE_LINK.matcher(s).replaceAll("](#)");
		s = s.replace("\r\n", "\n").replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n").trim();
		if (s.length() > DESCRIPTION_MAX) s = cutAtBoundary(s, DESCRIPTION_MAX);
		return profanity.contains(s) ? "" : s;
	}

	/** 한도를 넘으면 문단·문장 경계에서 자른다. 경계가 너무 앞이면(절반 이전) 빈칸으로 둔다. */
	static String cutAtBoundary(String s, int max) {
		String head = s.substring(0, max);
		int cut = Math.max(head.lastIndexOf("\n\n"), Math.max(head.lastIndexOf(". "), head.lastIndexOf("다. ")));
		return cut >= max / 2 ? head.substring(0, cut + 1).trim() : "";
	}

	List<String> categories(JsonNode node, Set<String> allowed) {
		List<String> out = new ArrayList<>();
		for (JsonNode n : node) {
			String code = n.asString("").trim().toUpperCase(Locale.ROOT);
			if (allowed.contains(code) && !out.contains(code) && out.size() < CATEGORY_MAX) out.add(code);
		}
		return out;
	}

	List<String> tags(JsonNode node) {
		Map<String, String> unique = new LinkedHashMap<>();
		for (JsonNode n : node) {
			String tag = n.asString("").trim().replaceFirst("^#+", "").trim().replaceAll("\\s+", " ");
			if (tag.isEmpty() || tag.codePointCount(0, tag.length()) > TAG_LENGTH || HTML_TAG.matcher(tag).find()
					|| profanity.contains(tag)) {
				continue;
			}
			unique.putIfAbsent(tag.toLowerCase(Locale.ROOT), tag);
			if (unique.size() >= TAG_MAX) break;
		}
		return List.copyOf(unique.values());
	}

}
