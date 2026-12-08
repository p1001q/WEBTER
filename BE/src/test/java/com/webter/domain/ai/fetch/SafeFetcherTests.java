package com.webter.domain.ai.fetch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

// 내부·사설 주소 차단, 리디렉션 재검증, 크기·형식·시간 제한을 실제 소켓으로 확인한다. 외부 네트워크는 쓰지 않는다.
class SafeFetcherTests {

	static HttpServer server;
	static int port;
	static SafeFetcher strict = new SafeFetcher();
	// 로컬 서버(127.0.0.1)만 형식 검사를 면제한 시험용 구성. 리디렉션 대상(localhost 등)은 그대로 검사된다.
	static SafeFetcher local = new SafeFetcher(new SystemDefaultDnsResolver(), Set.of("127.0.0.1"));

	@BeforeAll
	static void start() throws Exception {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/html", ex -> send(ex, 200, "text/html; charset=utf-8", "<html>안녕</html>".getBytes(StandardCharsets.UTF_8)));
		server.createContext("/big", ex -> send(ex, 200, "text/html", "a".repeat(2000).getBytes()));
		server.createContext("/png", ex -> send(ex, 200, "image/png", new byte[6000]));
		server.createContext("/json", ex -> send(ex, 200, "application/json", "{}".getBytes()));
		server.createContext("/missing", ex -> send(ex, 404, "text/html", "x".getBytes()));
		server.createContext("/to-metadata", ex -> {
			ex.getResponseHeaders().add("Location", "https://169.254.169.254/latest/meta-data/");
			send(ex, 302, "text/html", new byte[0]);
		});
		server.createContext("/to-localhost", ex -> {
			ex.getResponseHeaders().add("Location", "https://localhost/admin");
			send(ex, 302, "text/html", new byte[0]);
		});
		server.createContext("/to-http", ex -> {
			ex.getResponseHeaders().add("Location", "http://example.com/");
			send(ex, 301, "text/html", new byte[0]);
		});
		server.createContext("/loop", ex -> {
			ex.getResponseHeaders().add("Location", "http://127.0.0.1:" + port + "/loop");
			send(ex, 302, "text/html", new byte[0]);
		});
		server.createContext("/slow", ex -> {
			ex.getResponseHeaders().add("Content-Type", "text/html");
			ex.sendResponseHeaders(200, 0);
			try (var out = ex.getResponseBody()) {
				for (int i = 0; i < 40; i++) {
					out.write('a');
					out.flush();
					Thread.sleep(100);
				}
			}
			catch (Exception ignored) {
			}
		});
		server.start();
		port = server.getAddress().getPort();
	}

	@AfterAll
	static void stop() {
		server.stop(0);
	}

	static void send(com.sun.net.httpserver.HttpExchange ex, int status, String type, byte[] body) throws java.io.IOException {
		ex.getResponseHeaders().add("Content-Type", type);
		ex.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
		if (body.length > 0) ex.getResponseBody().write(body);
		ex.close();
	}

	static String url(String path) {
		return "http://127.0.0.1:" + port + path;
	}

	static FetchException.Reason reason(SafeFetcher fetcher, String url, FetchLimits limits) {
		try {
			fetcher.fetch(url, limits);
		}
		catch (FetchException ex) {
			return ex.reason();
		}
		return null;
	}

	@Test
	void internalAndPrivateAddressesAreRejectedBeforeAnyConnection() {
		for (String blocked : new String[] { "https://localhost/", "https://127.0.0.1/", "https://[::1]/",
				"https://169.254.169.254/latest/meta-data/", "https://10.0.0.5/", "https://192.168.1.1/",
				"https://172.16.0.1/", "https://2130706433/", "https://0.0.0.0/",
				"https://intranet/", "https://printer.local/", "https://metadata.google.internal/" }) {
			assertThat(reason(strict, blocked, FetchLimits.html())).as(blocked).isEqualTo(FetchException.Reason.BLOCKED_ADDRESS);
		}
	}

	@Test
	void onlyHttpsOnDefaultPortWithoutCredentialsIsAllowed() {
		for (String invalid : new String[] { "http://example.com/", "ftp://example.com/", "file:///etc/passwd",
				"https://user:pw@example.com/", "https://example.com:8443/", "javascript:alert(1)", "not a url", "https://0x7f.0.0.1/" }) {
			assertThat(reason(strict, invalid, FetchLimits.html())).as(invalid).isEqualTo(FetchException.Reason.INVALID_URL);
		}
	}

	@Test
	void hostAllowListIsEnforced() {
		assertThat(reason(strict, "https://example.com/readme", FetchLimits.text(Set.of("raw.githubusercontent.com"))))
			.isEqualTo(FetchException.Reason.BLOCKED_HOST);
	}

	@Test
	void fetchesAllowedHtmlWithCharset() throws Exception {
		var page = local.fetch(url("/html"), FetchLimits.html());
		assertThat(page.text()).contains("안녕");
		assertThat(page.truncated()).isFalse();
	}

	@Test
	void redirectsAreRevalidatedAtEveryHop() {
		assertThat(reason(local, url("/to-metadata"), FetchLimits.html())).isEqualTo(FetchException.Reason.BLOCKED_ADDRESS);
		assertThat(reason(local, url("/to-localhost"), FetchLimits.html())).isEqualTo(FetchException.Reason.BLOCKED_ADDRESS);
		assertThat(reason(local, url("/to-http"), FetchLimits.html())).isEqualTo(FetchException.Reason.INVALID_URL);
	}

	@Test
	void redirectLoopStops() {
		assertThat(reason(local, url("/loop"), FetchLimits.html())).isEqualTo(FetchException.Reason.TOO_MANY_REDIRECTS);
	}

	@Test
	void unsupportedTypeAndBadStatusAreRejected() {
		assertThat(reason(local, url("/json"), FetchLimits.html())).isEqualTo(FetchException.Reason.UNSUPPORTED_TYPE);
		assertThat(reason(local, url("/missing"), FetchLimits.html())).isEqualTo(FetchException.Reason.BAD_STATUS);
	}

	@Test
	void sizeLimitTruncatesTextAndRejectsImages() throws Exception {
		var small = new FetchLimits(100, Set.of("text/html"), Duration.ofSeconds(5), 3, Set.of());
		var page = local.fetch(url("/big"), small);
		assertThat(page.body()).hasSize(100);
		assertThat(page.truncated()).isTrue();
		var tinyImage = new FetchLimits(1000, Set.of("image/png"), Duration.ofSeconds(5), 3, Set.of());
		assertThat(reason(local, url("/png"), tinyImage)).isEqualTo(FetchException.Reason.TOO_LARGE);
	}

	@Test
	void totalTimeLimitStopsSlowResponses() {
		var quick = new FetchLimits(1024 * 1024, Set.of("text/html"), Duration.ofMillis(700), 3, Set.of());
		assertThatThrownBy(() -> local.fetch(url("/slow"), quick)).isInstanceOf(FetchException.class)
			.extracting(e -> ((FetchException) e).reason()).isEqualTo(FetchException.Reason.TIMEOUT);
	}

}
