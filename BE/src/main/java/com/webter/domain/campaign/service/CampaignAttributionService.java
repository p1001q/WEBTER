package com.webter.domain.campaign.service;

import com.webter.domain.analytics.service.AnalyticsTargets.Type;
import com.webter.domain.analytics.service.CampaignAttributionPolicy;
import java.sql.Timestamp;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 분석 계약의 캠페인 귀속 판정 구현. 신규 귀속은 캠페인이 존재하고, 활성이며, 운영 비활성이 아니고, 종료(직접 종료·종료 시각)되지 않았고,
 * 요청이 알린 대상(서비스·컬렉션)이 캠페인의 연결 자산과 같을 때만 허용한다. QR 코드 경로는 해당 QR 코드 주소가 켜져 있고 만료·운영 비활성이
 * 아닐 때만 허용한다. 거절되면 일반 공유 유입으로만 남고, 이미 저장된 과거 성과는 그대로다.
 * app.campaign.enabled=false이면 등록하지 않는다(시험에서 다른 정책으로 교체할 때만 사용).
 */
@Primary
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.campaign.enabled", havingValue = "true", matchIfMissing = true)
public class CampaignAttributionService implements CampaignAttributionPolicy {

	private final JdbcClient jdbc;

	@Override
	public boolean attributable(long campaignId, Type targetType, String targetId, Instant at) {
		return attributable(campaignId, null, targetType, targetId, at);
	}

	@Override
	public boolean attributable(long campaignId, String path, Type targetType, String targetId, Instant at) {
		if (campaignId <= 0 || targetType == null || targetId == null || at == null
				|| (targetType != Type.SERVICE && targetType != Type.COLLECTION) || !targetId.matches("^[0-9]{1,18}$")) {
			return false;
		}
		if (path != null && !path.equals("link") && !path.equals("qr")) {
			return false;
		}
		Timestamp now = Timestamp.from(at);
		return jdbc.sql("""
				SELECT EXISTS (
				  SELECT 1 FROM campaigns c
				  WHERE c.campaign_id = :id AND c.status = 'ACTIVE' AND c.admin_disabled_at IS NULL AND c.ended_at IS NULL
				    AND (c.ends_at IS NULL OR c.ends_at > :at)
				    AND (CASE WHEN :service THEN c.service_id ELSE c.collection_id END) = :target
				    AND (CAST(:path AS text) IS DISTINCT FROM 'qr' OR EXISTS (
				      SELECT 1 FROM short_links q WHERE q.campaign_id = c.campaign_id AND q.kind = 'CAMPAIGN_QR'
				        AND q.status = 'ACTIVE' AND q.admin_disabled_at IS NULL AND (q.expires_at IS NULL OR q.expires_at > :at))))""")
			.param("id", campaignId)
			.param("at", now)
			.param("service", targetType == Type.SERVICE)
			.param("target", Long.parseLong(targetId))
			.param("path", path)
			.query(Boolean.class)
			.single();
	}

}
