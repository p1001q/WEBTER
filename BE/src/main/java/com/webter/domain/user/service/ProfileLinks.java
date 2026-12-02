package com.webter.domain.user.service;

import com.webter.domain.user.dto.LinkRequest;
import com.webter.domain.user.exception.UserErrorCode;
import com.webter.global.exception.BusinessException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 프로필 외부 링크 검증·정리. 주소는 http(s)만 허용하고 스킴이 없으면 https를 붙인다.
 * 앞뒤에서는 ASCII 공백(스페이스·탭·개행)만 지우고, 그 밖의 공백·제어문자(NBSP 등 유니코드 공백 포함)와
 * 점 구간(`.`·`..`, 퍼센트 인코딩·이중 인코딩 포함)이 든 주소는 거절한다.
 */
public final class ProfileLinks {

	private static final Pattern HAS_SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*://.*");

	private static final String SITE_NAME = "[a-z0-9](?:[a-z0-9-]*[a-z0-9])?";
	private static final Map<String, Rule> RULES = Map.of(
		"github", rule("(www\\.)?github\\.com", "/[A-Za-z0-9-]+(?:/.*)?"),
		"instagram", rule("(www\\.)?instagram\\.com", "/[\\w.]+(?:/.*)?"),
		"velog", rule("(www\\.)?velog\\.io", "/@[\\w.-]+(?:/.*)?"),
		"notion", rule(SITE_NAME + "\\.notion\\.site", ".*"),
		"naver_blog", rule("blog\\.naver\\.com", "/[A-Za-z0-9_-]+/?"),
		"tistory", rule(SITE_NAME + "\\.tistory\\.com", ".*"));

	private record Rule(Pattern host, Pattern path) {
	}

	private static Rule rule(String host, String path) {
		return new Rule(Pattern.compile(host), Pattern.compile(path));
	}

	private ProfileLinks() {
	}

	public static Map<String, String> toMap(List<LinkRequest> links) {
		Map<String, String> result = new LinkedHashMap<>();
		if (links == null) {
			return result;
		}
		for (LinkRequest link : links) {
			if (result.put(link.kind(), normalize(link.kind(), link.url())) != null) {
				throw new BusinessException(UserErrorCode.INVALID_LINK);
			}
		}
		return result;
	}

	private static String stripAsciiSpace(String s) {
		int start = 0;
		int end = s.length();
		while (start < end && isAsciiSpace(s.charAt(start))) {
			start++;
		}
		while (end > start && isAsciiSpace(s.charAt(end - 1))) {
			end--;
		}
		return s.substring(start, end);
	}

	private static boolean isAsciiSpace(char c) {
		return c == ' ' || c == '\t' || c == '\n' || c == '\r';
	}

	private static boolean isBlockedChar(int c) {
		return c <= 32 || c == 127 || Character.isISOControl(c) || Character.isWhitespace(c)
				|| Character.isSpaceChar(c);
	}

	/** 경로를 퍼센트 인코딩(여러 번 포함)까지 풀었을 때 구간이 `.`·`..`이 되는 주소 */
	private static boolean hasDotSegment(String rawPath) {
		String decoded = rawPath;
		for (int i = 0; i < 5; i++) {
			String next = decodePercent(decoded);
			if (next.equals(decoded)) {
				break;
			}
			decoded = next;
		}
		for (String segment : decoded.split("[/\\\\]", -1)) {
			if (segment.equals(".") || segment.equals("..")) {
				return true;
			}
		}
		return false;
	}

	/** 유효한 %HH(ASCII 범위)만 문자로 바꾼다. 잘못된 %는 그대로 두어 이중 인코딩된 점 구간 검사가 중단되지 않게 한다. */
	private static String decodePercent(String s) {
		StringBuilder out = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '%' && i + 2 < s.length() && isHex(s.charAt(i + 1)) && isHex(s.charAt(i + 2))) {
				int value = Integer.parseInt(s.substring(i + 1, i + 3), 16);
				if (value < 128) {
					out.append((char) value);
					i += 2;
					continue;
				}
			}
			out.append(c);
		}
		return out.toString();
	}

	private static boolean isHex(char c) {
		return Character.digit(c, 16) >= 0 && c < 128;
	}

	private static String normalize(String kind, String raw) {
		String url = stripAsciiSpace(raw);
		if (url.isEmpty() || url.chars().anyMatch(ProfileLinks::isBlockedChar)) {
			throw new BusinessException(UserErrorCode.INVALID_LINK);
		}
		if (!HAS_SCHEME.matcher(url).matches()) {
			url = "https://" + url;
		}
		if (url.length() > 300) {
			throw new BusinessException(UserErrorCode.INVALID_LINK);
		}
		try {
			URI uri = URI.create(url);
			boolean secure = "https".equalsIgnoreCase(uri.getScheme());
			boolean web = secure || "http".equalsIgnoreCase(uri.getScheme());
			Rule rule = RULES.get(kind);
			if (!web || uri.getHost() == null || uri.getRawUserInfo() != null || rule == null
					|| uri.getRawAuthority().endsWith(":")
					|| (uri.getPort() != -1 && uri.getPort() != (secure ? 443 : 80))
					|| !rule.host().matcher(uri.getHost().toLowerCase(Locale.ROOT)).matches()
					|| !rule.path().matcher(uri.getRawPath()).matches() || hasDotSegment(uri.getRawPath())) {
				throw new BusinessException(UserErrorCode.INVALID_LINK);
			}
		}
		catch (IllegalArgumentException e) {
			throw new BusinessException(UserErrorCode.INVALID_LINK);
		}
		return url;
	}

}
