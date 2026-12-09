package com.webter.domain.webservice.service;

import com.webter.domain.webservice.exception.ServiceErrorCode;
import com.webter.global.exception.BusinessException;
import java.net.URI;
import java.util.List;
import java.util.regex.Pattern;

/** 서비스·GitHub·이미지 주소의 형식 규칙(정책서 1장, 4.4). 접속 가능 여부는 여기서 검사하지 않는다. */
public final class ServiceUrlPolicy {

	// 소스 보관 사이트는 서비스 주소로 받지 않는다(github.io는 허용)
	private static final List<String> SOURCE_HOSTS = List.of("github.com", "gitlab.com", "bitbucket.org");

	// 누구나 아는 대형 서비스의 대표 주소는 다른 사람의 서비스로 등록할 수 없다(www·m 표기 포함, 그 밖의 하위 주소는 제외)
	private static final List<String> FAMOUS_HOSTS = List.of("naver.com", "google.com", "youtube.com", "youtu.be",
			"kakao.com", "daum.net", "facebook.com", "instagram.com", "twitter.com", "x.com", "tiktok.com", "apple.com",
			"microsoft.com", "amazon.com", "netflix.com", "wikipedia.org", "namu.wiki", "coupang.com", "openai.com",
			"chatgpt.com", "linkedin.com", "reddit.com", "discord.com", "twitch.tv", "baidu.com", "yahoo.com", "bing.com",
			"naver.me", "tistory.com", "danawa.com", "11st.co.kr", "gmarket.co.kr", "auction.co.kr");

	private static final Pattern GITHUB_REPOSITORY = Pattern.compile("^https://github\\.com/[\\w.-]+/[\\w.-]+/?$");

	private static final int MAX_LENGTH = 2000;

	private ServiceUrlPolicy() {
	}

	/** 중복 판정에 쓰는 주소: 앞뒤 공백과 끝의 슬래시를 없애고 소문자로 바꾼다(화면의 중복 검사와 같은 규칙). */
	public static String canonical(String url) {
		return url.trim().replaceAll("/+$", "").toLowerCase();
	}

	/** 서비스 주소가 https이고 소스 보관 사이트가 아닌지 확인하고, 공백을 정리한 주소를 돌려준다. */
	public static String validateServiceUrl(String raw) {
		String url = raw == null ? "" : raw.trim();
		URI uri = parse(url);
		if (uri != null && "https".equals(uri.getScheme()) && uri.getHost() == null) {
			url = asciiHost(url, uri);
			uri = parse(url);
		}
		if (uri == null || !"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
				|| (uri.getPort() != -1 && uri.getPort() != 443) || uri.getRawAuthority().endsWith(":")
				|| url.length() > MAX_LENGTH) {
			throw new BusinessException(ServiceErrorCode.INVALID_SERVICE_URL);
		}
		String host = uri.getHost().toLowerCase().replaceFirst("^www\\.", "");
		if (SOURCE_HOSTS.contains(host)) {
			throw new BusinessException(ServiceErrorCode.SOURCE_HOST_URL);
		}
		if (FAMOUS_HOSTS.contains(host.replaceFirst("^m\\.", ""))) {
			throw new BusinessException(ServiceErrorCode.FAMOUS_HOST_URL);
		}
		return url;
	}

	/** GitHub 링크는 비어 있거나 저장소 주소여야 한다. 비면 null을 돌려준다. */
	public static String validateGithubUrl(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String url = raw.trim();
		if (!GITHUB_REPOSITORY.matcher(url).matches()) {
			throw new BusinessException(ServiceErrorCode.INVALID_GITHUB_URL);
		}
		return url;
	}

	/**
	 * 이미지 주소의 기본 형식(http·https 절대 주소)을 확인하고 공백을 정리해 돌려준다. 비면 null이다.
	 * 이 서버가 올린 이미지인지는 {@code ImageVerifier}가 따로 확인한다.
	 */
	static String validateImageUrl(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String url = raw.trim();
		URI uri = parse(url);
		boolean absolute = uri != null && ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
				&& uri.getHost() != null && uri.getRawUserInfo() == null;
		if (url.length() > MAX_LENGTH || !absolute) {
			throw new BusinessException(ServiceErrorCode.INVALID_IMAGE_URL);
		}
		return url;
	}

	/** 한글 호스트만 퓨니코드로 바꾸고 경로·쿼리·포트 검증은 유지한다. */
	private static String asciiHost(String url, URI uri) {
		String authority = uri.getRawAuthority();
		if (authority == null || authority.contains("@") || authority.contains("%") || authority.contains("\\")) return url;
		int portAt = authority.indexOf(':');
		String host = portAt < 0 ? authority : authority.substring(0, portAt);
		String port = portAt < 0 ? "" : authority.substring(portAt);
		try {
			String ascii = java.net.IDN.toASCII(host, java.net.IDN.USE_STD3_ASCII_RULES);
			int start = url.indexOf("//") + 2;
			return url.substring(0, start) + ascii + port + url.substring(start + authority.length());
		} catch (IllegalArgumentException ex) { return url; }
	}

	private static URI parse(String url) {
		try {
			return URI.create(url);
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

}
