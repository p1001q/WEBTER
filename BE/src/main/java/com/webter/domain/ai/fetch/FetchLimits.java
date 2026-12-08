package com.webter.domain.ai.fetch;

import java.time.Duration;
import java.util.Set;

/** 가져오기 제한. allowedHosts가 비어 있으면 호스트 제한은 없다(공개 주소 검사는 항상 한다). */
public record FetchLimits(int maxBytes, Set<String> contentTypePrefixes, Duration timeout, int maxRedirects,
		Set<String> allowedHosts) {

	public static FetchLimits html() {
		return new FetchLimits(512 * 1024, Set.of("text/html", "application/xhtml+xml"), Duration.ofSeconds(8), 3, Set.of());
	}

	public static FetchLimits text(Set<String> hosts) {
		return new FetchLimits(256 * 1024, Set.of("text/plain", "text/markdown", "text/x-markdown"),
				Duration.ofSeconds(8), 3, hosts);
	}

	public static FetchLimits image() {
		return new FetchLimits(5 * 1024 * 1024, Set.of("image/jpeg", "image/png", "image/webp"), Duration.ofSeconds(8), 3,
				Set.of());
	}

}
