package com.webter.domain.campaign.service;

import com.webter.domain.campaign.dto.CampaignDtos.AdminView;
import com.webter.domain.campaign.dto.CampaignDtos.CampaignView;
import com.webter.domain.campaign.dto.CampaignDtos.Create;
import com.webter.domain.campaign.dto.CampaignDtos.LinkView;
import com.webter.domain.campaign.dto.CampaignDtos.QrView;
import com.webter.domain.campaign.exception.CampaignErrorCode;
import com.webter.global.exception.BusinessException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 캠페인 생성·관리(개인 소유 서비스·컬렉션만). 연결 자산은 만든 뒤 바꾸지 않고, 삭제 API가 없어 종료·비활성 캠페인의 과거 성과가 남는다.
 * 한도(자산당 20)는 종료되지 않은 캠페인(활성·비활성·운영 비활성 포함)을 센다. 운영 비활성화는 제작자가 되돌릴 수 없다.
 * 소유자가 아니면 캠페인의 존재를 알리지 않고 NOT_FOUND로 답한다(팀 소속원도 마찬가지).
 */
@Service
@RequiredArgsConstructor
public class CampaignService {

	public static final int LIMIT_PER_ASSET = 20;
	static final Set<String> CHANNELS = Set.of("SNS", "COMMUNITY", "MESSENGER", "OFFLINE", "OTHER");

	private final JdbcClient jdbc;
	private final ShortLinkService links;
	private final com.webter.domain.admin.service.AdminAudit audit;

	static boolean ended(Instant endedAt, Instant endsAt, Instant now) {
		return endedAt != null || (endsAt != null && !endsAt.isAfter(now));
	}

	private static final String SELECT = """
			SELECT c.campaign_id, c.owner_user_id, c.service_id, c.collection_id, c.name, c.channel, c.status, c.ends_at,
			       c.ended_at, c.created_at, c.admin_disabled_at,
			       l.code, q.code, q.status, q.expires_at, q.admin_disabled_at
			FROM campaigns c
			JOIN short_links l ON l.campaign_id = c.campaign_id AND l.kind = 'CAMPAIGN_LINK'
			JOIN short_links q ON q.campaign_id = c.campaign_id AND q.kind = 'CAMPAIGN_QR'""";

	private record Full(long id, UUID owner, Long serviceId, Long collectionId, String name, String channel,
			String status, Instant endsAt, Instant endedAt, Instant createdAt, Instant adminDisabledAt, String linkCode,
			String qrCode, String qrStatus, Instant qrExpiresAt, Instant qrAdminDisabledAt) {

		String targetType() {
			return serviceId != null ? "SERVICE" : "COLLECTION";
		}

		String targetId() {
			return Long.toString(serviceId != null ? serviceId : collectionId);
		}

		String effectiveStatus(Instant now) {
			if (adminDisabledAt != null) {
				return "ADMIN_DISABLED";
			}
			if (ended(endedAt, endsAt, now)) {
				return "ENDED";
			}
			return status;
		}

		String qrEffective(Instant now) {
			if (qrAdminDisabledAt != null) {
				return "ADMIN_DISABLED";
			}
			if (qrExpiresAt != null && !qrExpiresAt.isAfter(now)) {
				return "EXPIRED";
			}
			return qrStatus;
		}
	}

	private static Instant instant(Timestamp t) {
		return t == null ? null : t.toInstant();
	}

	private static Full map(java.sql.ResultSet rs) throws java.sql.SQLException {
		return new Full(rs.getLong(1), rs.getObject(2, UUID.class), (Long) rs.getObject(3), (Long) rs.getObject(4),
				rs.getString(5), rs.getString(6), rs.getString(7), instant(rs.getTimestamp(8)), instant(rs.getTimestamp(9)),
				instant(rs.getTimestamp(10)), instant(rs.getTimestamp(11)), rs.getString(12), rs.getString(13),
				rs.getString(14), instant(rs.getTimestamp(15)), instant(rs.getTimestamp(16)));
	}

	private static CampaignView view(Full f) {
		Instant now = Instant.now();
		String qrStatus = f.qrEffective(now);
		return new CampaignView(f.id(), f.targetType(), f.targetId(), f.name(), f.channel(), f.effectiveStatus(now),
				f.endsAt(), f.endedAt(), f.createdAt(), new LinkView(f.linkCode(), ShortLinkService.PATH_PREFIX + f.linkCode()),
				new QrView(f.qrCode(), ShortLinkService.PATH_PREFIX + f.qrCode(), qrStatus, qrStatus.equals("ACTIVE"),
						f.qrExpiresAt(), f.qrAdminDisabledAt() != null));
	}

	/** 소유자가 아니면 없는 것과 같다. */
	private Full owned(long id, UUID owner) {
		return jdbc.sql(SELECT + " WHERE c.campaign_id = :id AND c.owner_user_id = :o")
			.param("id", id)
			.param("o", owner)
			.query((rs, i) -> map(rs))
			.optional()
			.orElseThrow(() -> new BusinessException(CampaignErrorCode.NOT_FOUND));
	}

	/** 지표 조회용: 소유자 확인 후 연결 자산을 돌려준다. */
	public record Target(String type, String id) {
	}

	public Target ownedTarget(long id, UUID owner) {
		Full f = owned(id, owner);
		return new Target(f.targetType(), f.targetId());
	}

	@Transactional
	public CampaignView create(UUID owner, Create req) {
		if (req == null || req.targetType() == null || req.targetId() == null || req.name() == null || req.channel() == null) {
			throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
		}
		String name = req.name().strip();
		if (name.isEmpty() || name.codePointCount(0, name.length()) > 50 || !CHANNELS.contains(req.channel())) {
			throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
		}
		Instant now = Instant.now();
		if (req.endsAt() != null && !req.endsAt().isAfter(now)) {
			throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
		}
		boolean service = switch (req.targetType().toUpperCase(java.util.Locale.ROOT)) {
			case "SERVICE" -> true;
			case "COLLECTION" -> false;
			default -> throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
		};
		if (!req.targetId().matches("^[0-9]{1,18}$")) {
			throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
		}
		long targetId = Long.parseLong(req.targetId());
		assertPersonallyOwned(owner, service, targetId);
		// 같은 자산의 동시 생성이 한도를 넘지 않도록 자산 단위로 직렬화한다
		jdbc.sql("SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:k, 0))) l")
			.param("k", "campaign:" + (service ? "S" : "C") + targetId)
			.query(Long.class)
			.single();
		long open = jdbc.sql("SELECT count(*) FROM campaigns WHERE " + (service ? "service_id" : "collection_id")
				+ " = :t AND ended_at IS NULL AND (ends_at IS NULL OR ends_at > now())")
			.param("t", targetId)
			.query(Long.class)
			.single();
		if (open >= LIMIT_PER_ASSET) {
			throw new BusinessException(CampaignErrorCode.LIMIT);
		}
		long id = jdbc.sql("INSERT INTO campaigns (owner_user_id, " + (service ? "service_id" : "collection_id")
				+ ", name, channel, ends_at) VALUES (:o, :t, :n, :c, :e) RETURNING campaign_id")
			.param("o", owner)
			.param("t", targetId)
			.param("n", name)
			.param("c", req.channel())
			.param("e", req.endsAt() == null ? null : Timestamp.from(req.endsAt()))
			.query(Long.class)
			.single();
		links.insertCampaignLink(id, "CAMPAIGN_LINK");
		links.insertCampaignLink(id, "CAMPAIGN_QR");
		return view(owned(id, owner));
	}

	/** 개인이 소유한 자산만 허용한다. 팀 소유 자산(소속원 포함)은 차단하고, 그 밖의 비소유자는 없는 자산과 같이 답한다. */
	private void assertPersonallyOwned(UUID owner, boolean service, long id) {
		if (service) {
			var row = jdbc.sql("SELECT owner_id, team_id FROM services WHERE service_id = :id")
				.param("id", id)
				.query((rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2) })
				.optional();
			if (row.isEmpty()) {
				throw new BusinessException(CampaignErrorCode.NOT_FOUND);
			}
			Object team = row.get()[1];
			if (team != null) {
				if (row.get()[0].equals(owner) || isMember(((Number) team).longValue(), owner)) {
					throw new BusinessException(CampaignErrorCode.TEAM_NOT_SUPPORTED);
				}
				throw new BusinessException(CampaignErrorCode.NOT_FOUND);
			}
			if (!row.get()[0].equals(owner)) {
				throw new BusinessException(CampaignErrorCode.NOT_FOUND);
			}
			return;
		}
		var row = jdbc.sql("SELECT owner_user_id, owner_team_id FROM collections WHERE collection_id = :id")
			.param("id", id)
			.query((rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2) })
			.optional();
		if (row.isEmpty()) {
			throw new BusinessException(CampaignErrorCode.NOT_FOUND);
		}
		if (row.get()[1] != null) {
			if (isMember(((Number) row.get()[1]).longValue(), owner)) {
				throw new BusinessException(CampaignErrorCode.TEAM_NOT_SUPPORTED);
			}
			throw new BusinessException(CampaignErrorCode.NOT_FOUND);
		}
		if (!owner.equals(row.get()[0])) {
			throw new BusinessException(CampaignErrorCode.NOT_FOUND);
		}
	}

	private boolean isMember(long teamId, UUID user) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM team_members WHERE team_id = :t AND user_id = :u)")
			.param("t", teamId)
			.param("u", user)
			.query(Boolean.class)
			.single();
	}

	@Transactional(readOnly = true)
	public List<CampaignView> list(UUID owner, String targetType, String targetId) {
		StringBuilder sql = new StringBuilder(SELECT + " WHERE c.owner_user_id = :o");
		Long id = null;
		if (targetType != null || targetId != null) {
			if (targetType == null || targetId == null || !targetId.matches("^[0-9]{1,18}$")) {
				throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
			}
			String column = switch (targetType.toUpperCase(java.util.Locale.ROOT)) {
				case "SERVICE" -> "c.service_id";
				case "COLLECTION" -> "c.collection_id";
				default -> throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
			};
			id = Long.parseLong(targetId);
			sql.append(" AND ").append(column).append(" = :t");
		}
		sql.append(" ORDER BY c.campaign_id DESC LIMIT 200");
		var statement = jdbc.sql(sql.toString()).param("o", owner);
		if (id != null) {
			statement = statement.param("t", id);
		}
		return statement.query((rs, i) -> view(map(rs))).list();
	}

	@Transactional(readOnly = true)
	public CampaignView get(UUID owner, long id) {
		return view(owned(id, owner));
	}

	/** 이름·홍보 채널만 바꾼다(종료된 캠페인도 이름 정리는 허용). */
	@Transactional
	public CampaignView update(UUID owner, long id, String name, String channel) {
		owned(id, owner);
		String trimmed = name == null ? "" : name.strip();
		if (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > 50 || channel == null || !CHANNELS.contains(channel)) {
			throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
		}
		jdbc.sql("UPDATE campaigns SET name = :n, channel = :c, updated_at = now() WHERE campaign_id = :id AND owner_user_id = :o")
			.param("n", trimmed)
			.param("c", channel)
			.param("id", id)
			.param("o", owner)
			.update();
		return view(owned(id, owner));
	}

	/** 활성/비활성 전환. 종료된 캠페인과 운영 비활성 캠페인은 켤 수 없다(끄는 것도 의미가 없어 같은 규칙으로 거절). */
	@Transactional
	public CampaignView setActive(UUID owner, long id, boolean active) {
		Full f = owned(id, owner);
		if (f.adminDisabledAt() != null) {
			throw new BusinessException(CampaignErrorCode.ADMIN_DISABLED);
		}
		if (ended(f.endedAt(), f.endsAt(), Instant.now())) {
			throw new BusinessException(CampaignErrorCode.ENDED);
		}
		jdbc.sql("UPDATE campaigns SET status = :s, updated_at = now() WHERE campaign_id = :id")
			.param("s", active ? "ACTIVE" : "INACTIVE")
			.param("id", id)
			.update();
		return view(owned(id, owner));
	}

	/** 종료. 이후 신규 귀속은 멈추고 저장된 성과는 그대로 남는다. 이미 종료됐으면 그대로 돌려준다. */
	@Transactional
	public CampaignView end(UUID owner, long id) {
		Full f = owned(id, owner);
		if (f.endedAt() == null) {
			jdbc.sql("UPDATE campaigns SET ended_at = now(), updated_at = now() WHERE campaign_id = :id")
				.param("id", id)
				.update();
		}
		return view(owned(id, owner));
	}

	/** 관리형 QR 코드 설정. 이 QR 코드 주소만 켜고 끄며 주소(코드)는 바뀌지 않는다. expiresAt이 null이면 무기한. */
	@Transactional
	public CampaignView setQr(UUID owner, long id, Boolean active, Instant expiresAt) {
		Full f = owned(id, owner);
		if (active == null) {
			throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
		}
		if (f.qrAdminDisabledAt() != null || f.adminDisabledAt() != null) {
			throw new BusinessException(CampaignErrorCode.ADMIN_DISABLED);
		}
		// 켜면서 이미 지난 만료일을 주면 곧바로 막히는 설정이라 거절한다
		if (active && expiresAt != null && !expiresAt.isAfter(Instant.now())) {
			throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
		}
		jdbc.sql("""
				UPDATE short_links SET status = :s, expires_at = :e, updated_at = now()
				WHERE campaign_id = :id AND kind = 'CAMPAIGN_QR'""")
			.param("s", active ? "ACTIVE" : "INACTIVE")
			.param("e", expiresAt == null ? null : Timestamp.from(expiresAt))
			.param("id", id)
			.update();
		return view(owned(id, owner));
	}

	// ---- 운영진 ----

	@Transactional(readOnly = true)
	public List<AdminView> adminList(Long campaignId, String ownerId, int limit) {
		StringBuilder sql = new StringBuilder(SELECT + " WHERE 1 = 1");
		if (campaignId != null) {
			sql.append(" AND c.campaign_id = :cid");
		}
		UUID owner = null;
		if (ownerId != null) {
			try {
				owner = UUID.fromString(ownerId);
			}
			catch (IllegalArgumentException e) {
				throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
			}
			sql.append(" AND c.owner_user_id = :o");
		}
		sql.append(" ORDER BY c.campaign_id DESC LIMIT :n");
		var statement = jdbc.sql(sql.toString()).param("n", Math.max(1, Math.min(limit, 200)));
		if (campaignId != null) {
			statement = statement.param("cid", campaignId);
		}
		if (owner != null) {
			statement = statement.param("o", owner);
		}
		Instant now = Instant.now();
		return statement.query((rs, i) -> {
			Full f = map(rs);
			return new AdminView(f.id(), f.owner().toString(), f.targetType(), f.targetId(), f.name(), f.channel(),
					f.effectiveStatus(now), f.qrAdminDisabledAt() != null, f.qrEffective(now), f.createdAt(), f.adminDisabledAt());
		}).list();
	}

	/**
	 * 운영진 강제 비활성화/해제. scope CAMPAIGN은 캠페인 전체(링크·QR 코드·신규 귀속), QR 코드는 QR 코드 주소 하나다.
	 * 해제는 운영진만 할 수 있으며, 해제해도 제작자가 끈 상태(INACTIVE)는 그대로 남는다. 기본 공유 주소·기본 QR 코드·연결 자산에는 영향이 없다.
	 */
	@Transactional
	public AdminView adminSet(UUID admin, long id, String scope, boolean disable, String reason) {
		if (reason != null && reason.length() > 200) {
			throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
		}
		boolean qr = switch (scope) {
			case "CAMPAIGN" -> false;
			case "QR" -> true;
			default -> throw new BusinessException(CampaignErrorCode.INVALID_INPUT);
		};
		Boolean wasDisabled = jdbc.sql(qr
				? "SELECT admin_disabled_at IS NOT NULL FROM short_links WHERE campaign_id = :id AND kind = 'CAMPAIGN_QR'"
				: "SELECT admin_disabled_at IS NOT NULL FROM campaigns WHERE campaign_id = :id")
			.param("id", id)
			.query(Boolean.class)
			.optional()
			.orElse(null);
		String table = qr ? "short_links" : "campaigns";
		String where = qr ? "campaign_id = :id AND kind = 'CAMPAIGN_QR'" : "campaign_id = :id";
		int rows = disable
				? jdbc.sql("UPDATE " + table + " SET admin_disabled_at = coalesce(admin_disabled_at, now()), admin_disabled_by = :a,"
						+ " admin_disabled_reason = :r, updated_at = now() WHERE " + where)
					.param("a", admin)
					.param("r", reason)
					.param("id", id)
					.update()
				: jdbc.sql("UPDATE " + table + " SET admin_disabled_at = NULL, admin_disabled_by = NULL,"
						+ " admin_disabled_reason = NULL, updated_at = now() WHERE " + where).param("id", id).update();
		if (rows == 0) {
			throw new BusinessException(CampaignErrorCode.NOT_FOUND);
		}
		jdbc.sql("INSERT INTO campaign_admin_actions (admin_user_id, campaign_id, scope, action, reason) VALUES (:a, :id, :s, :act, :r)")
			.param("a", admin)
			.param("id", id)
			.param("s", scope)
			.param("act", disable ? "DISABLE" : "ENABLE")
			.param("r", reason)
			.update();
		// 운영진 조치 이력(전후 상태 포함). 사유를 안 넣은 경우에도 조치 사실은 남긴다.
		audit.record(admin, "CAMPAIGN", String.valueOf(id), (qr ? "QR_" : "CAMPAIGN_") + (disable ? "DISABLE" : "ENABLE"),
				reason == null || reason.isBlank() ? "(사유 미입력)" : reason.strip(),
				com.webter.domain.admin.service.AdminAudit.state("scope", scope, "adminDisabled", wasDisabled),
				com.webter.domain.admin.service.AdminAudit.state("scope", scope, "adminDisabled", disable));
		return adminList(id, null, 1).get(0);
	}

}
