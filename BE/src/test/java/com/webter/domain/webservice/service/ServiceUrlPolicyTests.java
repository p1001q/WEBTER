package com.webter.domain.webservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.webter.domain.webservice.exception.ServiceErrorCode;
import com.webter.global.exception.BusinessException;
import org.junit.jupiter.api.Test;

// 누구나 아는 대형 서비스의 대표 주소는 막고, 직접 만든 서비스 주소와 그 하위 주소는 허용한다.
class ServiceUrlPolicyTests {

	@Test
	void famousServiceHomepagesAreRejected() {
		for (String url : new String[] { "https://www.naver.com", "https://google.com/", "https://m.youtube.com",
				"https://www.instagram.com/x" }) {
			assertThatThrownBy(() -> ServiceUrlPolicy.validateServiceUrl(url)).isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ServiceErrorCode.FAMOUS_HOST_URL);
		}
	}

	@Test
	void ownServicesAndHostedSubdomainsAreAllowed() {
		assertThat(ServiceUrlPolicy.validateServiceUrl("https://my-app.example.com")).isEqualTo("https://my-app.example.com");
		assertThat(ServiceUrlPolicy.validateServiceUrl("https://myapp.web.app")).isEqualTo("https://myapp.web.app");
		assertThat(ServiceUrlPolicy.validateServiceUrl("https://naver-clone.example.com")).isNotBlank();
	}

}
