package com.webter.domain.webservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import java.net.SocketException;
import java.time.Instant;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.message.BasicClassicHttpResponse;
import org.apache.hc.core5.http.message.BasicHeader;
import org.junit.jupiter.api.Test;

class HttpUrlProbeTests {
	@Test
	void successfulAndAuthenticationRequiredResponsesPassBut404DoesNot() throws Exception {
		CloseableHttpClient client = mock(CloseableHttpClient.class);
		when(client.executeOpen(any(), any(), any())).thenReturn(new BasicClassicHttpResponse(200), new BasicClassicHttpResponse(404), new BasicClassicHttpResponse(403));
		HttpUrlProbe probe = new HttpUrlProbe(client, mock(WebRiskClient.class));
		try {
			assertThat(probe.isReachable("https://example.test/")).isTrue();
			assertThatThrownBy(() -> probe.isReachable("https://example.test/missing"))
				.isInstanceOf(com.webter.global.exception.BusinessException.class).hasMessageContaining("404");
			assertThat(probe.isReachable("https://example.test/private")).isTrue();
		} finally { probe.close(); }
	}

	@Test
	void responseThatFailsWhileClosingAfterCancelIsJudgedByItsStatus() throws Exception {
		// 본문을 나눠 보내는 응답은 연결을 끊은 뒤 닫을 때 소켓 오류가 난다. 이미 읽은 상태 코드로 판정해야 한다.
		var ok = closingFails(200, null);
		var redirect = closingFails(302, "https://example.test/next");
		var redirectedOk = closingFails(200, null);
		var missing = closingFails(404, null);
		CloseableHttpClient client = mock(CloseableHttpClient.class);
		when(client.executeOpen(any(), any(), any())).thenReturn(ok, redirect, redirectedOk, missing);
		WebRiskClient risk = mock(WebRiskClient.class);
		when(risk.check(any())).thenReturn(new WebRiskClient.Result(false, Instant.now().plusSeconds(600)));
		HttpUrlProbe probe = new HttpUrlProbe(client, risk);
		try {
			assertThat(probe.isReachable("https://example.test/")).isTrue();
			assertThat(probe.isReachable("https://example.test/moved")).isTrue();
			assertThatThrownBy(() -> probe.isReachable("https://example.test/missing"))
				.isInstanceOf(com.webter.global.exception.BusinessException.class).hasMessageContaining("404");
		} finally { probe.close(); }
	}

	@Test
	void rateLimitedSiteIsReachableButServerFailureHasSpecificMessage() throws Exception {
		var client = mock(CloseableHttpClient.class);
		when(client.executeOpen(any(), any(), any())).thenReturn(new BasicClassicHttpResponse(429), new BasicClassicHttpResponse(503));
		var probe = new HttpUrlProbe(client, mock(WebRiskClient.class));
		try {
			assertThat(probe.isReachable("https://example.test/")).isTrue();
			assertThatThrownBy(() -> probe.isReachable("https://example.test/"))
				.isInstanceOf(com.webter.global.exception.BusinessException.class).hasMessageContaining("5xx");
		} finally { probe.close(); }
	}

	@Test
	void connectionFailuresHaveSpecificMessages() throws Exception {
		for (var failure : java.util.List.of(new java.net.UnknownHostException(), new javax.net.ssl.SSLHandshakeException("private detail"), new java.net.SocketTimeoutException())) {
			var client = mock(CloseableHttpClient.class);
			when(client.executeOpen(any(), any(), any())).thenThrow(failure);
			var probe = new HttpUrlProbe(client, mock(WebRiskClient.class));
			try {
				assertThatThrownBy(() -> probe.isReachable("https://example.test/"))
					.isInstanceOf(com.webter.global.exception.BusinessException.class)
					.hasMessageContaining(failure instanceof java.net.UnknownHostException ? "도메인" : failure instanceof javax.net.ssl.SSLException ? "인증서" : "응답이 늦어")
					.hasMessageNotContaining("private detail");
			} finally { probe.close(); }
		}
	}

	@Test
	void followsFourRedirectsButRejectsALoop() throws Exception {
		var client = mock(CloseableHttpClient.class);
		var redirect = new BasicClassicHttpResponse(302);
		redirect.addHeader("Location", "/next");
		when(client.executeOpen(any(), any(), any())).thenReturn(redirect, redirect, redirect, redirect, new BasicClassicHttpResponse(200), redirect);
		var risk = mock(WebRiskClient.class);
		when(risk.check(any())).thenReturn(new WebRiskClient.Result(false, Instant.now().plusSeconds(600)));
		var probe = new HttpUrlProbe(client, risk);
		try {
			assertThat(probe.isReachable("https://example.test/")).isTrue();
			assertThatThrownBy(() -> probe.isReachable("https://example.test/"))
				.isInstanceOf(com.webter.global.exception.BusinessException.class).hasMessageContaining("이동 경로");
		} finally { probe.close(); }
	}

	@Test
	void defaultClientAcceptsHeadersSlowerThanThePreviousTwoSecondLimit() throws Exception {
		var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", exchange -> {
			try { Thread.sleep(2_200); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
			exchange.sendResponseHeaders(200, -1); exchange.close();
		});
		server.start();
		try (var client = HttpUrlProbe.defaultClient(org.apache.hc.client5.http.SystemDefaultDnsResolver.INSTANCE)) {
			try (var response = client.executeOpen(null, new org.apache.hc.client5.http.classic.methods.HttpGet("http://127.0.0.1:" + server.getAddress().getPort()), null)) {
				assertThat(response.getCode()).isEqualTo(200);
			}
		} finally { server.stop(0); }
	}

	private static ClassicHttpResponse closingFails(int status, String location) throws Exception {
		ClassicHttpResponse response = mock(ClassicHttpResponse.class);
		when(response.getCode()).thenReturn(status);
		when(response.getFirstHeader("Location")).thenReturn(location == null ? null : new BasicHeader("Location", location));
		doThrow(new SocketException("Socket closed")).when(response).close();
		return response;
	}

	@Test
	void defaultClientReadsLongSecurityHeadersButKeepsAnUpperBound() throws Exception {
		// 실제 Notion 페이지는 약 8.9KiB의 CSP 한 줄을 보낸다. 상한을 넘는 줄은 계속 거절한다.
		var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/notion-like", exchange -> {
			exchange.getResponseHeaders().add("Content-Security-Policy", "default-src " + "a".repeat(9_000));
			exchange.sendResponseHeaders(200, -1); exchange.close();
		});
		server.createContext("/oversized", exchange -> {
			exchange.getResponseHeaders().add("X-Large", "a".repeat(HttpUrlProbe.MAX_HEADER_LINE + 1));
			exchange.sendResponseHeaders(200, -1); exchange.close();
		});
		server.start();
		String base = "http://127.0.0.1:" + server.getAddress().getPort();
		try (var client = HttpUrlProbe.defaultClient(org.apache.hc.client5.http.SystemDefaultDnsResolver.INSTANCE)) {
			try (var response = client.executeOpen(null, new org.apache.hc.client5.http.classic.methods.HttpGet(base + "/notion-like"), null)) {
				assertThat(response.getCode()).isEqualTo(200);
			}
			assertThatThrownBy(() -> client.executeOpen(null, new org.apache.hc.client5.http.classic.methods.HttpGet(base + "/oversized"), null).close())
				.isInstanceOf(java.io.IOException.class);
		} finally { server.stop(0); }
	}

	@Test
	void redirectedMaliciousDestinationIsRejectedEvenIfInitialUrlIsClear() throws Exception {
		CloseableHttpClient client = mock(CloseableHttpClient.class);
		var redirect = new BasicClassicHttpResponse(302);
		redirect.addHeader("Location", "https://malicious.example.test/");
		when(client.executeOpen(any(), any(), any())).thenReturn(redirect);
		WebRiskClient risk = mock(WebRiskClient.class);
		when(risk.check("https://malicious.example.test/")).thenReturn(new WebRiskClient.Result(true, Instant.now().plusSeconds(600)));
		HttpUrlProbe probe = new HttpUrlProbe(client, risk);
		try {
			assertThatThrownBy(() -> probe.isReachable("https://initial.example.test/")).isInstanceOf(com.webter.global.exception.BusinessException.class);
		} finally { probe.close(); }
	}
}
