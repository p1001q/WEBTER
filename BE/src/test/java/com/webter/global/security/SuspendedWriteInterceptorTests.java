package com.webter.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SuspendedWriteInterceptorTests {

	@Test
	void onlyExplicitExceptionsAreAllowed() {
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/me/sanction/appeals")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/inquiries/12")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("DELETE", "/api/inquiries/12")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("DELETE", "/api/users/me")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/analytics/events")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/collections/3/service-clicks")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/notifications/7/read")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/notifications/read-all")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("DELETE", "/api/notifications/7")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("DELETE", "/api/notifications")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/notifications/settings/FOLLOW")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/inquiries")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/inquiries/attachments")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/users/me")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/users/me/analytics-consent")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/me/sanctionx")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("DELETE", "/api/services/5/events/VIEW")).isFalse();
	}

}
