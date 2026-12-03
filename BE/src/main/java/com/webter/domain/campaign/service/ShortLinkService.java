package com.webter.domain.campaign.service;

import com.webter.domain.analytics.service.AnalyticsTargets;
import com.webter.domain.analytics.service.AnalyticsTargets.Type;
import com.webter.domain.campaign.dto.CampaignDtos.Resolution;
import com.webter.domain.campaign.dto.CampaignDtos.ShortLinkView;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 단축 링크(WEBTER 내부 주소만). 코드는 불변 대상 ID에 묶인 무작위 값이고, 리다이렉트 경로는 저장하지 않고
 * 서버가 대상 종류·ID로 만든다(요청이 넘긴 주소·경로를 사용하지 않으므로 Open Redirect·SSRF가 생기지 않는다).
 * 비공개·삭제·제재 자산은 우회하지 않으며, 캠페인 링크·QR 코드는 캠페인·QR 코드 상태까지 서버가 매번 다시 확인한다.
 */
@Service
@RequiredArgsConstructor
public class ShortLinkService {

	public static final String PATH_PREFIX = "/c/";
	static final Pattern CODE = Pattern.compile("^[a-z0-9]{8,12}$");
	private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
	private static final int CODE_LENGTH = 10;
	private static final SecureRandom RANDOM = new SecureRandom();

	private final JdbcClient jdbc;
	private final AnalyticsTargets targets;

	static String newCode() {
		StringBuilder sb = new StringBuilder(CODE_LENGTH);
		for (int i = 0; i < CODE_LENGTH; i++) {
			sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		}
		return sb.toString();
	}

	/** 캠페인 링크·QR 코드 행을 만든다(캠페인 생성 트랜잭션 안에서 호출). 만든 코드를 돌려준다. */
	String insertCampaignLink(long campaignId, String kind) {
		for (int attempt = 0; attempt < 8; attempt++) {
			String code = newCode();
			int rows = jdbc.sql("INSERT INTO short_links (code, kind, campaign_id) VALUES (:c, :k, :cid) ON CONFLICT (code) DO NOTHING")
				.param("c", code)
				.param("k", kind)
				.param("cid", campaignId)
				.update();
			if (rows == 1) {
				return code;
			}
		}
		throw new BusinessException(CommonErrorCode.INTERNAL_SERVER_ERROR);
	}

	/** 공개 중인 서비스·컬렉션·개인·팀의 기본 단축 링크를 발급한다. 같은 대상은 항상 같은 코드(멱등). */
	@Transactional
	public ShortLinkView createDefault(String targetType, String targetId) {
		Type type = targets.parse(targetType).orElseThrow(() -> new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE));
		String id = targets.canonicalId(type, targetId).orElseThrow(() -> new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE));
		if (!targets.isPublic(type, id)) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		for (int attempt = 0; attempt < 8; attempt++) {
			Optional<String> existing = jdbc
				.sql("SELECT code FROM short_links WHERE kind = 'DEFAULT' AND target_type = :t AND target_id = :id")
				.param("t", type.name())
				.param("id", id)
				.query(String.class)
				.optional();
			if (existing.isPresent()) {
				return new ShortLinkView(existing.get(), PATH_PREFIX + existing.get());
			}
			jdbc.sql("""
					INSERT INTO short_links (code, kind, target_type, target_id) VALUES (:c, 'DEFAULT', :t, :id)
					ON CONFLICT DO NOTHING""")
				.param("c", newCode())
				.param("t", type.name())
				.param("id", id)
				.update();
		}
		throw new BusinessException(CommonErrorCode.INTERNAL_SERVER_ERROR);
	}

	private record Row(String kind, String targetType, String targetId, String status, Instant expiresAt,
			boolean linkAdminDisabled, Long campaignId, Long serviceId, Long collectionId, String campaignStatus,
			Instant endsAt, Instant endedAt, boolean campaignAdminDisabled) {
	}

	/**
	 * 코드를 해석한다. status: OK(path 있음), ENDED 종료된 캠페인, INACTIVE 비활성, EXPIRED 만료된 QR 코드,
	 * UNAVAILABLE 없음·비공개·삭제·제재·운영 비활성(원인을 구분해 알리지 않는다).
	 */
	@Transactional(readOnly = true)
	public Resolution resolve(String code) {
		if (code == null || !CODE.matcher(code).matches()) {
			return unavailable();
		}
		Optional<Row> found = jdbc.sql("""
				SELECT s.kind, s.target_type, s.target_id, s.status, s.expires_at, s.admin_disabled_at IS NOT NULL,
				       c.campaign_id, c.service_id, c.collection_id, c.status, c.ends_at, c.ended_at,
				       c.admin_disabled_at IS NOT NULL
				FROM short_links s LEFT JOIN campaigns c ON c.campaign_id = s.campaign_id WHERE s.code = :code""")
			.param("code", code)
			.query((rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
					instant(rs.getTimestamp(5)), rs.getBoolean(6), (Long) rs.getObject(7), (Long) rs.getObject(8),
					(Long) rs.getObject(9), rs.getString(10), instant(rs.getTimestamp(11)), instant(rs.getTimestamp(12)),
					rs.getBoolean(13)))
			.optional();
		if (found.isEmpty()) {
			return unavailable();
		}
		Row row = found.get();
		Type type;
		String id;
		if (row.kind().equals("DEFAULT")) {
			type = Type.valueOf(row.targetType());
			id = row.targetId();
		}
		else if (row.campaignId() == null) {
			return unavailable();
		}
		else {
			type = row.serviceId() != null ? Type.SERVICE : Type.COLLECTION;
			id = Long.toString(row.serviceId() != null ? row.serviceId() : row.collectionId());
		}
		// 비공개·삭제·제재 자산은 어떤 단축 링크로도 열리지 않는다
		if (!targets.isPublic(type, id)) {
			return unavailable();
		}
		boolean campaign = !row.kind().equals("DEFAULT");
		if (campaign) {
			if (row.campaignAdminDisabled() || row.linkAdminDisabled()) {
				return unavailable();
			}
			Instant now = Instant.now();
			if (CampaignService.ended(row.endedAt(), row.endsAt(), now)) {
				return new Resolution("ENDED", null);
			}
			if (!row.campaignStatus().equals("ACTIVE") || !row.status().equals("ACTIVE")) {
				return new Resolution("INACTIVE", null);
			}
			if (row.expiresAt() != null && !row.expiresAt().isAfter(now)) {
				return new Resolution("EXPIRED", null);
			}
		}
		return new Resolution("OK", path(type, id, row.kind(), row.campaignId()));
	}

	/** 서버가 정한 내부 경로만 만든다. 모든 값은 DB에 저장된 숫자·UUID 표준형이다. */
	static String path(Type type, String id, String kind, Long campaignId) {
		String base = switch (type) {
			case SERVICE -> "/services/";
			case COLLECTION -> "/collections/";
			case PROFILE -> "/users/";
			case TEAM -> "/teams/";
		} + id;
		return switch (kind) {
			case "CAMPAIGN_LINK" -> base + "?ref=share&cid=" + campaignId;
			case "CAMPAIGN_QR" -> base + "?ref=qr&cid=" + campaignId;
			default -> base + "?ref=share";
		};
	}

	private static Resolution unavailable() {
		return new Resolution("UNAVAILABLE", null);
	}

	private static Instant instant(Timestamp t) {
		return t == null ? null : t.toInstant();
	}

}
