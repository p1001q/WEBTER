package com.webter.domain.campaign.dto;

import com.webter.global.validation.Clean;
import java.time.Instant;

/** 캠페인 요청·응답. 제작자 응답에는 운영 조치 사유를 싣지 않는다. */
public final class CampaignDtos {

	private CampaignDtos() {
	}

	public record Create(String targetType, String targetId, @Clean String name, String channel, Instant endsAt) {
	}

	public record Update(@Clean String name, String channel) {
	}

	public record Active(Boolean active) {
	}

	/** 관리형 QR 코드 설정: 기본은 무기한(expiresAt = null). */
	public record Qr(Boolean active, Instant expiresAt) {
	}

	public record Reason(String reason) {
	}

	/** 링크: 캠페인 전용 추적 링크 하나. path는 WEBTER 도메인 기준 상대 경로이며 화면이 자기 origin을 붙인다. */
	public record LinkView(String code, String path) {
	}

	public record QrView(String code, String path, String status, boolean active, Instant expiresAt,
			boolean adminDisabled) {
	}

	/**
	 * status: ACTIVE 신규 귀속 중, INACTIVE 제작자가 끈 상태, ENDED 종료(되돌릴 수 없음, 과거 성과만 보존),
	 * ADMIN_DISABLED 운영 정책으로 비활성화(제작자가 켤 수 없음).
	 */
	public record CampaignView(long id, String targetType, String targetId, String name, String channel, String status,
			Instant endsAt, Instant endedAt, Instant createdAt, LinkView link, QrView qr) {
	}

	/** 단축 링크 해석 결과. 비정상 상태에서는 path가 없다. */
	public record Resolution(String status, String path) {
	}

	public record ShortLinkView(String code, String path) {
	}

	public record ShortLinkCreate(String targetType, String targetId) {
	}

	/** 운영진 조회용: 소유자·연결 자산·발급일·상태. */
	public record AdminView(long id, String ownerId, String targetType, String targetId, String name, String channel,
			String status, boolean qrAdminDisabled, String qrStatus, Instant createdAt, Instant adminDisabledAt) {
	}

}
