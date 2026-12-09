package com.webter.domain.webservice.service;

import jakarta.annotation.PreDestroy;
import com.webter.domain.webservice.exception.ServiceErrorCode;
import com.webter.global.exception.BusinessException;
import java.net.URI;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.util.Timeout;
import org.springframework.stereotype.Component;

/** DNS 결과를 실제 연결에 사용하며 각 리디렉션도 다시 검증한다. TLS 호스트 검증은 기본값을 유지한다. */
@Component
public class HttpUrlProbe implements UrlProbe {

	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(HttpUrlProbe.class);
	private final CloseableHttpClient client;
	private final WebRiskClient webRisk;

	@org.springframework.beans.factory.annotation.Autowired
	public HttpUrlProbe(WebRiskClient webRisk) { this(defaultClient(new PublicDnsResolver()), webRisk); }

	HttpUrlProbe(CloseableHttpClient client, WebRiskClient webRisk) { this.client = client; this.webRisk = webRisk; }

	/**
	 * 응답 헤더 상한. 정상 사이트도 CSP 한 줄이 8KiB를 넘는 경우가 있어(예: Notion 약 8.9KiB) 여유를 둔다.
	 * 최악의 경우에도 검사 1건의 헤더는 수 MiB로 제한되고, 동시 검사 수와 시간 제한이 함께 적용된다.
	 */
	static final int MAX_HEADER_LINE = 32 * 1024;
	static final int MAX_HEADER_COUNT = 100;

	static CloseableHttpClient defaultClient(org.apache.hc.client5.http.DnsResolver resolver) { return HttpClients.custom()
		.setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
			.setConnectionFactory(org.apache.hc.client5.http.impl.io.ManagedHttpClientConnectionFactory.builder()
				.http1Config(org.apache.hc.core5.http.config.Http1Config.custom().setMaxHeaderCount(MAX_HEADER_COUNT)
					.setMaxLineLength(MAX_HEADER_LINE).build()).build())
			.setDnsResolver(resolver)
			.setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(Timeout.ofSeconds(5))
				.setSocketTimeout(Timeout.ofSeconds(8)).build())
			.setMaxConnTotal(8).setMaxConnPerRoute(4).build())
		.setDefaultRequestConfig(RequestConfig.custom().setConnectionRequestTimeout(Timeout.ofSeconds(1))
			.setResponseTimeout(Timeout.ofSeconds(8)).build())
		.disableRedirectHandling().disableAutomaticRetries().disableCookieManagement().build(); }

	private final ThreadPoolExecutor workers = new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS,
		new ArrayBlockingQueue<>(4), Thread.ofPlatform().daemon().name("url-probe-", 0).factory(),
		new ThreadPoolExecutor.AbortPolicy());

	@Override
	public boolean isReachable(String url) {
		java.util.concurrent.Future<Boolean> task = null;
		var active = new java.util.concurrent.atomic.AtomicReference<HttpGet>();
		try {
			task = workers.submit(() -> probe(url, active));
			return task.get(15, TimeUnit.SECONDS);
		}
		catch (InterruptedException ex) { Thread.currentThread().interrupt(); return false; }
		catch (java.util.concurrent.ExecutionException ex) {
			if (ex.getCause() instanceof com.webter.global.exception.BusinessException failure) throw failure;
			throw failure(url, ex.getCause());
		}
		catch (java.util.concurrent.RejectedExecutionException ex) { throw new BusinessException(ServiceErrorCode.URL_CHECK_BUSY); }
		catch (Exception ex) { throw failure(url, ex); }
		finally {
			if (task != null && !task.isDone()) {
				task.cancel(true);
				HttpGet request = active.get();
				if (request != null) request.cancel();
			}
		}
	}

	private boolean probe(String url, java.util.concurrent.atomic.AtomicReference<HttpGet> active) throws Exception {
		URI target = URI.create(ServiceUrlPolicy.validateServiceUrl(url));
		for (int hop = 0; hop <= 5; hop++) {
			if (hop > 0 && webRisk.check(target.toString()).unsafe())
				throw new com.webter.global.exception.BusinessException(com.webter.domain.webservice.exception.ServiceErrorCode.UNSAFE_URL);
			HttpGet request = new HttpGet(target);
			active.set(request);
			if (Thread.currentThread().isInterrupted()) { request.cancel(); return false; }
			request.setHeader(HttpHeaders.USER_AGENT, "WEBTER-url-check");
			request.setHeader(HttpHeaders.CONNECTION, "close");
			int status;
			org.apache.hc.core5.http.Header location;
			try {
				var response = client.executeOpen(null, request, null);
				status = response.getCode();
				location = response.getFirstHeader(HttpHeaders.LOCATION);
				// 헤더만 읽고 연결을 끊는다. 큰 본문을 내려받거나 연결 재사용을 위해 소진하지 않는다.
				request.cancel();
				closeAfterCancel(response);
			}
			finally { request.cancel(); }
			// 429도 사이트의 응답으로 인정한다. Web Risk 검사는 별도로 반드시 통과해야 한다.
			if ((status >= 200 && status < 300) || status == 401 || status == 403 || status == 429) return true;
			if (status == 404 || status == 410) throw new BusinessException(ServiceErrorCode.URL_NOT_FOUND);
			if (status >= 500) throw new BusinessException(ServiceErrorCode.URL_SERVER_ERROR);
			if (hop == 5 || !isRedirect(status) || location == null) {
				log.warn("URL probe rejected host={} status={} hop={}", target.getHost(), status, hop);
				throw new BusinessException(ServiceErrorCode.URL_REDIRECT_FAILED);
			}
			target = URI.create(ServiceUrlPolicy.validateServiceUrl(target.resolve(location.getValue()).toString()));
		}
		return false;
	}

	private static BusinessException failure(String url, Throwable cause) {
		ServiceErrorCode code = ServiceErrorCode.URL_UNREACHABLE;
		for (Throwable current = cause; current != null; current = current.getCause()) {
			if (current instanceof javax.net.ssl.SSLException) { code = ServiceErrorCode.URL_TLS_FAILED; break; }
			if (current instanceof java.net.UnknownHostException) { code = ServiceErrorCode.URL_DNS_FAILED; break; }
			if (current instanceof java.util.concurrent.TimeoutException || current instanceof java.io.InterruptedIOException)
				code = ServiceErrorCode.URL_CHECK_TIMEOUT;
		}
		// 쿼리·경로·외부 예외 메시지는 기록하지 않는다.
		String host;
		try { host = URI.create(url).getHost(); } catch (Exception ignored) { host = "invalid"; }
		log.warn("URL probe failed host={} reason={} exception={}", host, code.name(), cause.getClass().getSimpleName());
		return new BusinessException(code);
	}

	/**
	 * 끊긴 연결의 응답을 닫는다. 본문을 나눠 보내는(chunked) 응답은 닫을 때 남은 본문을 읽으려다 소켓 오류가 나므로
	 * 이미 읽은 상태 코드로 판정하고 그 오류는 무시한다.
	 */
	private static void closeAfterCancel(java.io.Closeable response) {
		try { response.close(); }
		catch (java.io.IOException ignored) { }
	}

	static boolean isRedirect(int status) { return status == 301 || status == 302 || status == 303 || status == 307 || status == 308; }

	@PreDestroy
	void close() throws java.io.IOException { workers.shutdownNow(); client.close(); }
}
