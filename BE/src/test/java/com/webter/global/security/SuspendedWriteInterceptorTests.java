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
		assertThat(SuspendedWriteInterceptor.allowed("DELETE", "/api/notifications/7")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("DELETE", "/api/notifications")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/notifications/settings/FOLLOW")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/services/5/events/VIEW")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/services/5/events/LAUNCH")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/services/5/reactions/SAVE")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("DELETE", "/api/services/5/reactions/SAVE")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/collections/3/like")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/collections/3/save")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/users/me/folders")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/users/me/folders/4/items")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/users/me/folders/4/copy-to-collection")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/users/me/reflections")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/inquiries")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/inquiries/attachments")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/users/me")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/users/me/analytics-consent")).isTrue();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/services/5/reviews")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/services")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/collections")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("PUT", "/api/services/5/rating")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/me/sanctionx")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("DELETE", "/api/services/5/events/VIEW")).isFalse();
		assertThat(SuspendedWriteInterceptor.allowed("POST", "/api/services/5/events/OTHER")).isFalse();
	}

}
