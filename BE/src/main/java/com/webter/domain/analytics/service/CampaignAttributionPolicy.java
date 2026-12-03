package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsTargets.Type;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 분석 이벤트를 캠페인 유입으로 기록해도 되는지 판단하는 계약. 캠페인 도메인(활성 상태·종료일·연결 자산)이 구현하며,
 * 종료·비활성·다른 자산에 연결된 캠페인은 false를 돌려 신규 귀속을 막는다(과거 성과는 이미 저장된 값으로 보존).
 * 캠페인 도메인이 생기기 전 기본 구현은 항상 false라 캠페인 필드는 저장되지 않는다.
 */
public interface CampaignAttributionPolicy {

	boolean attributable(long campaignId, Type targetType, String targetId, Instant at);

	/**
	 * 유입 경로(link|qr)까지 보는 판정. 기본은 경로를 무시하는 위 판정과 같고, 캠페인 도메인은 QR 코드 경로의
	 * 개별 비활성·만료·운영 비활성까지 반영해 재정의한다.
	 */
	default boolean attributable(long campaignId, String path, Type targetType, String targetId, Instant at) {
		return attributable(campaignId, targetType, targetId, at);
	}

	@Configuration
	class Defaults {

		@Bean
		@ConditionalOnMissingBean(CampaignAttributionPolicy.class)
		CampaignAttributionPolicy disabledCampaignAttributionPolicy() {
			return (campaignId, targetType, targetId, at) -> false;
		}

	}

}
