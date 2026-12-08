package com.webter.domain.ai.fetch;

import com.webter.domain.webservice.service.PublicDnsResolver;
import jakarta.annotation.PreDestroy;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.util.Timeout;
import org.springframework.stereotype.Component;

/**
 * 외부 공개 자료를 안전하게 가져오는 재사용 컴포넌트(SSRF 방어).
 * <ul>
 * <li>https·443만, 사용자 정보가 있는 주소와 사설·루프백·링크 로컬·메타데이터 주소는 거절한다.</li>
 * <li>DNS 결과를 실제 접속에 그대로 쓰고(재조회 없음) 리디렉션마다 같은 검사를 다시 한다.</li>
 * <li>응답 크기·형식·전체 시간을 제한하고, 쿠키·자격 증명을 보내지 않으며, 응답 안의 코드는 해석·실행하지 않는다.</li>
 * </ul>
 */
@Component
public class SafeFetcher {

	private static final int MAX_CONCURRENT = 6;

	private final CloseableHttpClient client;
	private final java.util.Set<String> exemptHosts;
	private final Semaphore slots = new Semaphore(MAX_CONCURRENT);

	public SafeFetcher() {
		this(new PublicDnsResolver(), java.util.Set.of());
	}

	/** 시험에서 로컬 서버를 쓰기 위해 해석기를 바꾸고 일부 호스트의 형식 검사를 면제한다. 운영 구성은 면제가 없다. */
	SafeFetcher(DnsResolver resolver, java.util.Set<String> exemptHosts) {
		this.exemptHosts = exemptHosts;
		this.client = HttpClients.custom()
			.setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
				.setDnsResolver(resolver)
				.setDefaultConnectionConfig(ConnectionConfig.custom()
					.setConnectTimeout(Timeout.ofSeconds(3))
					.setSocketTimeout(Timeout.ofSeconds(5))
					.build())
				.setMaxConnTotal(MAX_CONCURRENT)
				.setMaxConnPerRoute(MAX_CONCURRENT)
				.build())
			.setDefaultRequestConfig(RequestConfig.custom().setConnectionRequestTimeout(Timeout.ofSeconds(1)).build())
			.disableRedirectHandling()
			.disableAutomaticRetries()
			.disableCookieManagement()
			.disableAuthCaching()
			.build();
	}

	public FetchedResource fetch(String url, FetchLimits limits) throws FetchException {
		if (!slots.tryAcquire()) throw new FetchException(FetchException.Reason.BUSY);
		try {
			return follow(url, limits);
		}
		finally {
			slots.release();
		}
	}

	private FetchedResource follow(String url, FetchLimits limits) throws FetchException {
		long deadline = System.nanoTime() + limits.timeout().toNanos();
		URI target = validate(url, limits);
		for (int hop = 0; hop <= limits.maxRedirects(); hop++) {
			HttpGet request = new HttpGet(target);
			request.setHeader(HttpHeaders.USER_AGENT, "WEBTER-autofill/1.0");
			request.setHeader(HttpHeaders.ACCEPT_ENCODING, "gzip");
			try (ClassicHttpResponse response = client.executeOpen(null, request, null)) {
				int status = response.getCode();
				if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
					var location = response.getFirstHeader(HttpHeaders.LOCATION);
					request.cancel();
					if (location == null) throw new FetchException(FetchException.Reason.BAD_STATUS);
					if (hop == limits.maxRedirects()) throw new FetchException(FetchException.Reason.TOO_MANY_REDIRECTS);
					target = validate(target.resolve(location.getValue()).toString(), limits);
					continue;
				}
				if (status < 200 || status >= 300) {
					request.cancel();
					throw new FetchException(FetchException.Reason.BAD_STATUS);
				}
				var typeHeader = response.getFirstHeader(HttpHeaders.CONTENT_TYPE);
				String contentType = typeHeader == null ? "" : typeHeader.getValue();
				String mime = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
				if (limits.contentTypePrefixes().stream().noneMatch(mime::equals)) {
					request.cancel();
					throw new FetchException(FetchException.Reason.UNSUPPORTED_TYPE);
				}
				if (response.getEntity() == null) throw new FetchException(FetchException.Reason.BAD_STATUS);
				boolean image = mime.startsWith("image/");
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				boolean truncated = false;
				try (InputStream in = response.getEntity().getContent()) {
					byte[] buffer = new byte[8192];
					int n;
					while ((n = in.read(buffer)) != -1) {
						if (System.nanoTime() > deadline) {
							request.cancel();
							throw new FetchException(FetchException.Reason.TIMEOUT);
						}
						int room = limits.maxBytes() - out.size();
						if (n > room) {
							out.write(buffer, 0, room);
							truncated = true;
							break;
						}
						out.write(buffer, 0, n);
					}
				}
				finally {
					request.cancel();
				}
				// 이미지는 잘린 파일을 쓸 수 없으므로 크기 초과로 거절한다
				if (truncated && image) throw new FetchException(FetchException.Reason.TOO_LARGE);
				return new FetchedResource(target, contentType, out.toByteArray(), truncated);
			}
			catch (IOException ex) {
				if (ex instanceof java.net.SocketTimeoutException || ex instanceof org.apache.hc.core5.http.ConnectionRequestTimeoutException) {
					throw new FetchException(FetchException.Reason.TIMEOUT);
				}
				// 해석기가 비공개 주소를 거절하면 UnknownHostException으로 올라온다
				if (ex instanceof java.net.UnknownHostException && String.valueOf(ex.getMessage()).contains("Non-public")) {
					throw new FetchException(FetchException.Reason.BLOCKED_ADDRESS);
				}
				throw new FetchException(FetchException.Reason.NETWORK);
			}
		}
		throw new FetchException(FetchException.Reason.TOO_MANY_REDIRECTS);
	}

	/** 주소 형식과 호스트를 검사한다. IP 리터럴은 여기서도 공개 주소인지 확인한다(DNS를 거치지 않는 경로 방어). */
	URI validate(String url, FetchLimits limits) throws FetchException {
		URI uri;
		try {
			uri = URI.create(url.trim());
		}
		catch (IllegalArgumentException ex) {
			throw new FetchException(FetchException.Reason.INVALID_URL);
		}
		String host = uri.getHost();
		if (host == null || url.length() > 2000) throw new FetchException(FetchException.Reason.INVALID_URL);
		if (!exemptHosts.contains(host.toLowerCase(Locale.ROOT))) {
			if (!"https".equals(uri.getScheme()) || uri.getRawUserInfo() != null
					|| (uri.getPort() != -1 && uri.getPort() != 443)) {
				throw new FetchException(FetchException.Reason.INVALID_URL);
			}
			String lower = host.toLowerCase(Locale.ROOT);
			if (lower.equals("localhost") || lower.endsWith(".localhost") || lower.endsWith(".local")
					|| lower.endsWith(".internal") || !lower.contains(".") && !lower.contains(":")) {
				throw new FetchException(FetchException.Reason.BLOCKED_ADDRESS);
			}
			if (looksLikeIp(lower)) {
				try {
					if (!PublicDnsResolver.isPublic(InetAddress.getByName(lower.replaceAll("^\\[|]$", "")))) {
						throw new FetchException(FetchException.Reason.BLOCKED_ADDRESS);
					}
				}
				catch (java.net.UnknownHostException ex) {
					throw new FetchException(FetchException.Reason.INVALID_URL);
				}
			}
		}
		if (!limits.allowedHosts().isEmpty() && !limits.allowedHosts().contains(host.toLowerCase(Locale.ROOT))) {
			throw new FetchException(FetchException.Reason.BLOCKED_HOST);
		}
		return uri;
	}

	// 점으로 나뉜 숫자·16진수 형태, 10진수 정수 형태, IPv6 표기
	private static boolean looksLikeIp(String host) {
		return host.contains(":") || host.matches("[0-9a-fx.]+") && host.matches(".*[0-9].*") && !host.matches(".*[g-wyz].*");
	}

	@PreDestroy
	void close() throws IOException {
		client.close();
	}

}
