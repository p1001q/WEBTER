package com.webter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

// 비회원이 반복 호출할 수 있는 탐색 조회(랜덤·인기 태그·컬렉션 탐색)의 IP별 분당 상한
@SpringBootTest(properties = "app.abuse.discovery-per-minute=2")
class DiscoveryAbuseLimitTests extends IntegrationTest {

	@Autowired
	MockMvc mvc;

	@Test
	void anonymousDiscoveryReadsAreRateLimitedPerIp() throws Exception {
		for (String path : new String[] { "/api/services/random", "/api/services/tags/popular", "/api/collections" }) {
			String ip = "203.0.113." + (50 + Math.abs(path.hashCode()) % 100);
			for (int i = 0; i < 2; i++) {
				int status = mvc.perform(get(path).with(r -> {
					r.setRemoteAddr(ip);
					return r;
				})).andReturn().getResponse().getStatus();
				assertThat(status).as(path).isNotEqualTo(429);
			}
			var response = mvc.perform(get(path).header("X-Forwarded-For", "8.8.8.8").with(r -> {
				r.setRemoteAddr(ip);
				return r;
			})).andExpect(status().isTooManyRequests()).andReturn().getResponse();
			assertThat(Long.parseLong(response.getHeader("Retry-After"))).isBetween(1L, 60L);
		}
	}

}
