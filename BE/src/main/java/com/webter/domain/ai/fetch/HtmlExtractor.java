package com.webter.domain.ai.fetch;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 가져온 HTML에서 AI 분석에 쓸 공개 정보(제목·설명·OG 이미지·본문 일부)만 뽑는다. 스크립트·스타일은 실행하거나 읽지 않고 버린다.
 * 외부 파서 없이 정규식으로 필요한 만큼만 읽는다. 결과는 신뢰할 수 없는 자료이므로 호출한 쪽이 지시가 아닌 자료로만 다룬다.
 */
public final class HtmlExtractor {

	public record Page(String title, String description, String ogTitle, String ogDescription, String siteName,
			List<String> imageUrls, List<String> headings, String text) {
	}

	private static final Pattern REMOVE = Pattern.compile(
			"(?is)<!--.*?-->|<script\\b.*?</script\\s*>|<style\\b.*?</style\\s*>|<noscript\\b.*?</noscript\\s*>|<svg\\b.*?</svg\\s*>|<template\\b.*?</template\\s*>");
	private static final Pattern TITLE = Pattern.compile("(?is)<title\\b[^>]*>(.*?)</title\\s*>");
	private static final Pattern META = Pattern.compile("(?is)<meta\\b[^>]*>");
	private static final Pattern ATTR = Pattern
		.compile("(?is)([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");
	private static final Pattern HEADING = Pattern.compile("(?is)<h([1-3])\\b[^>]*>(.*?)</h\\1\\s*>");
	private static final Pattern TAGS = Pattern.compile("(?s)<[^>]*>");
	private static final Pattern SPACES = Pattern.compile("[\\s\\u00A0]+");

	private HtmlExtractor() {
	}

	public static Page extract(String html, URI base, int maxTextChars) {
		String cleaned = REMOVE.matcher(html).replaceAll(" ");
		String title = first(TITLE, cleaned);
		String description = null;
		String ogTitle = null;
		String ogDescription = null;
		String siteName = null;
		Set<String> images = new LinkedHashSet<>();
		Matcher metas = META.matcher(cleaned);
		while (metas.find()) {
			String key = null;
			String content = null;
			Matcher attrs = ATTR.matcher(metas.group());
			while (attrs.find()) {
				String name = attrs.group(1).toLowerCase(Locale.ROOT);
				String value = attrs.group(2) != null ? attrs.group(2) : attrs.group(3) != null ? attrs.group(3) : attrs.group(4);
				if (name.equals("name") || name.equals("property")) key = value.trim().toLowerCase(Locale.ROOT);
				else if (name.equals("content")) content = value;
			}
			if (key == null || content == null || content.isBlank()) continue;
			content = clean(content);
			switch (key) {
				case "description" -> description = content;
				case "og:title" -> ogTitle = content;
				case "og:description" -> ogDescription = content;
				case "og:site_name" -> siteName = content;
				case "og:image", "og:image:url", "og:image:secure_url", "twitter:image", "twitter:image:src" -> {
					String resolved = resolve(base, content);
					if (resolved != null) images.add(resolved);
				}
				default -> {
				}
			}
		}
		List<String> headings = new ArrayList<>();
		Matcher h = HEADING.matcher(cleaned);
		while (h.find() && headings.size() < 15) {
			String text = clean(TAGS.matcher(h.group(2)).replaceAll(" "));
			if (!text.isBlank() && text.length() <= 120) headings.add(text);
		}
		String body = clean(TAGS.matcher(cleaned).replaceAll(" "));
		if (body.length() > maxTextChars) body = body.substring(0, maxTextChars);
		return new Page(title == null ? null : clean(title), description, ogTitle, ogDescription, siteName,
				List.copyOf(images), List.copyOf(headings), body);
	}

	private static String first(Pattern p, String s) {
		Matcher m = p.matcher(s);
		return m.find() ? m.group(1) : null;
	}

	/** 상대 주소를 페이지 기준으로 풀고 https 절대 주소만 돌려준다(그 밖은 null). */
	static String resolve(URI base, String value) {
		try {
			URI uri = base.resolve(value.trim());
			return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getRawUserInfo() == null
					&& uri.toString().length() <= 2000 ? uri.toString() : null;
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

	static String clean(String raw) {
		return SPACES.matcher(decode(raw)).replaceAll(" ").trim();
	}

	static String decode(String s) {
		String out = s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
			.replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&");
		Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]{1,6});").matcher(out);
		StringBuilder sb = new StringBuilder();
		while (m.find()) {
			int cp;
			try {
				cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
			}
			catch (NumberFormatException ex) {
				cp = 32;
			}
			m.appendReplacement(sb, Matcher.quoteReplacement(Character.isValidCodePoint(cp) ? new String(Character.toChars(cp)) : " "));
		}
		m.appendTail(sb);
		return sb.toString();
	}

}
