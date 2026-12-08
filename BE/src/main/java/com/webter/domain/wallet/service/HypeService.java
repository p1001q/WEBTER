package com.webter.domain.wallet.service;

import com.webter.domain.admin.service.AdminAudit;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.domain.wallet.service.WalletLedger.Kind;
import com.webter.domain.webservice.dto.ServiceResponse;
import com.webter.domain.webservice.service.ServiceQueryService;
import com.webter.global.exception.BusinessException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 하입(홈 메인 캐러셀 "간절한 공간" 탭 노출). 공개·운영 중인 본인 관리 서비스(팀은 소유자·관리자)를 운영 지갑 웹전으로 24시간 신청한다.
 * 서비스당 활성 하입은 1개이며 활성 중 재구매는 같은 하입의 종료 시각에서 24시간을 늘린다(최초 신청 시각과 순서는 유지). 같은 서비스 행을
 * 잠그고 처리하므로 같은 요청 재시도는 한 번만 차감·연장되고 서로 다른 구매의 동시 연장은 모두 합산된다.
 * 노출은 적격 활성 하입을 최대 10개의 서로 다른 서비스 묶음으로 시간 창마다 돌려 가며 보여 주고, 일반 목록·점수와 섞지 않는다.
 * 판매 중지는 신규·연장만 막고 기존 구매는 만료까지 노출하며, 비공개·운영 중지·제재·삭제는 즉시 노출을 멈춘다(자발적 변경·정책 위반 미반환,
 * WEBTER 귀책 오류는 운영진이 확인해 복원).
 */
@Service
@RequiredArgsConstructor
public class HypeService {

	/** 하입 한 번 구매로 늘어나는 시간 */
	public static final String DURATION = "24 hours";

	/** 캐러셀에 담는 서로 다른 서비스 묶음의 최대 수 */
	public static final int BUNDLE_SIZE = 10;

	/** 묶음이 바뀌는 시간 창(초) */
	public static final long ROTATION_SECONDS = 600;

	public record Bought(long hypeId, long serviceId, Instant firstStartedAt, Instant endsAt, boolean extended, boolean duplicate, long balanceAfter) {
	}

	public record Carousel(List<ServiceResponse> items, Map<Long, Long> hypeIds, int active, Instant rotatesAt) {
	}

	public record Mine(long hypeId, long serviceId, String serviceName, String status, String endReason, Instant firstStartedAt, Instant endsAt,
			int impressions, int detailMoves, int launches) {
	}

	private final JdbcClient jdbc;

	private final WalletLedger ledger;

	private final WalletSettingsService settings;

	private final ServiceQueryService services;

	private final AdminAudit audit;

	@Transactional
	public Bought purchase(UUID userId, long serviceId, String requestKey) {
		if (requestKey == null || requestKey.isBlank() || requestKey.length() > 64) {
			throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
		// 같은 서비스의 구매를 한 줄로 세운다(활성 1개·동시 연장 합산)
		record S(UUID owner, Long teamId, String visibility, String availability, String ownerStatus) {
		}
		S s = jdbc.sql("""
				SELECT sv.owner_id, sv.team_id, sv.visibility_status, sv.availability_status, o.account_status
				FROM services sv JOIN users o ON o.user_id = sv.owner_id WHERE sv.service_id = :s FOR UPDATE OF sv""")
			.param("s", serviceId)
			.query((rs, i) -> new S(rs.getObject(1, UUID.class), (Long) rs.getObject(2), rs.getString(3), rs.getString(4), rs.getString(5)))
			.optional()
			.orElseThrow(() -> new BusinessException(WalletErrorCode.NOT_FOUND));
		if (!manages(userId, serviceId, s.owner(), s.teamId())) {
			throw new BusinessException(WalletErrorCode.NOT_OWNER);
		}
		// 같은 요청의 재시도는 처음 결과를 돌려준다(판매 중지·서비스 상태가 바뀐 뒤에도 차감·연장은 한 번)
		var prior = jdbc.sql("""
				SELECT h.hype_id, h.first_started_at, h.ends_at FROM webjeon_purchases p JOIN hype_purchases hp ON hp.purchase_id = p.purchase_id
				JOIN hypes h ON h.hype_id = hp.hype_id WHERE p.user_id = :u AND p.request_key = :k""")
			.param("u", userId)
			.param("k", requestKey)
			.query((rs, i) -> new Bought(rs.getLong(1), serviceId, rs.getTimestamp(2).toInstant(), rs.getTimestamp(3).toInstant(), false, true,
					ledger.balance(userId, Kind.OPERATING)))
			.optional();
		if (prior.isPresent()) {
			return prior.get();
		}
		if (!settings.get().hypeOnSale()) {
			throw new BusinessException(WalletErrorCode.NOT_ON_SALE);
		}
		if (!"PUBLIC".equals(s.visibility()) || !"AVAILABLE".equals(s.availability())) {
			throw new BusinessException(WalletErrorCode.HYPE_NOT_ELIGIBLE);
		}
		if (s.teamId() == null && !"ACTIVE".equals(s.ownerStatus())) {
			throw new BusinessException(WalletErrorCode.HYPE_SUSPENDED_OWNER);
		}
		reconcile(serviceId);
		int price = settings.get().hypePrice();
		long wallet = ledger.walletId(userId, Kind.OPERATING);
		var spent = ledger.spend(wallet, "HYPE_PURCHASE", price, PassService.idem(userId, requestKey), "SERVICE", String.valueOf(serviceId), null);
		if (spent.duplicate()) {
			// 다른 상품 구매에 쓴 요청 키를 재사용했다
			throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
		long purchase = jdbc.sql("""
				INSERT INTO webjeon_purchases (user_id, product_code, price, request_key, tx_id) VALUES (:u, 'HYPE', :p, :k, :t) RETURNING purchase_id""")
			.param("u", userId)
			.param("p", price)
			.param("k", requestKey)
			.param("t", spent.txId())
			.query(Long.class)
			.single();
		var active = jdbc.sql("SELECT hype_id, first_started_at, ends_at FROM hypes WHERE service_id = :s AND status = 'ACTIVE' FOR UPDATE")
			.param("s", serviceId)
			.query((rs, i) -> new Object[] {rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getTimestamp(3).toInstant()})
			.optional();
		long hypeId;
		Instant first;
		Instant from;
		Instant to;
		boolean extended;
		if (active.isPresent()) {
			hypeId = (Long) active.get()[0];
			first = (Instant) active.get()[1];
			from = (Instant) active.get()[2];
			to = jdbc.sql("UPDATE hypes SET ends_at = ends_at + :d::interval WHERE hype_id = :h RETURNING ends_at")
				.param("d", DURATION)
				.param("h", hypeId)
				.query((rs, i) -> rs.getTimestamp(1).toInstant())
				.single();
			extended = true;
		}
		else {
			var created = jdbc.sql("""
					INSERT INTO hypes (service_id, buyer_id, ends_at) VALUES (:s, :u, now() + :d::interval)
					RETURNING hype_id, first_started_at, ends_at""")
				.param("s", serviceId)
				.param("u", userId)
				.param("d", DURATION)
				.query((rs, i) -> new Object[] {rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getTimestamp(3).toInstant()})
				.single();
			hypeId = (Long) created[0];
			first = (Instant) created[1];
			from = first;
			to = (Instant) created[2];
			extended = false;
		}
		jdbc.sql("INSERT INTO hype_purchases (purchase_id, hype_id, extended_from, extended_to) VALUES (:p, :h, :f, :t)")
			.param("p", purchase)
			.param("h", hypeId)
			.param("f", java.sql.Timestamp.from(from))
			.param("t", java.sql.Timestamp.from(to))
			.update();
		return new Bought(hypeId, serviceId, first, to, extended, false, spent.balanceAfter());
	}

	private boolean manages(UUID userId, long serviceId, UUID owner, Long teamId) {
		if (teamId == null) {
			return owner.equals(userId);
		}
		return Boolean.TRUE.equals(jdbc.sql("SELECT EXISTS (SELECT 1 FROM team_members WHERE team_id = :t AND user_id = :u AND role IN ('OWNER', 'ADMIN'))")
			.param("t", teamId)
			.param("u", userId)
			.query(Boolean.class)
			.single());
	}

	/** 만료되었거나 서비스가 더 이상 적격이 아닌 활성 하입을 종료로 표시한다(serviceId가 null이면 전체). */
	public int reconcile(Long serviceId) {
		return jdbc.sql("""
				UPDATE hypes h SET status = 'ENDED', ended_at = now(), end_reason = CASE
				    WHEN h.ends_at <= now() THEN 'EXPIRED'
				    WHEN s.visibility_status <> 'PUBLIC' THEN 'VISIBILITY'
				    WHEN s.availability_status <> 'AVAILABLE' THEN 'UNAVAILABLE'
				    ELSE 'SANCTION' END
				FROM services s JOIN users o ON o.user_id = s.owner_id
				WHERE s.service_id = h.service_id AND h.status = 'ACTIVE' AND (CAST(:s AS BIGINT) IS NULL OR h.service_id = :s)
				  AND (h.ends_at <= now() OR s.visibility_status <> 'PUBLIC' OR s.availability_status <> 'AVAILABLE'
				       OR (s.team_id IS NULL AND o.account_status <> 'ACTIVE'))""")
			.param("s", serviceId)
			.update();
	}

	/**
	 * 간절한 공간 탭의 서비스. 선택한 카테고리(코드, 비우면 전체)에 맞는 적격 활성 하입 전체를 최초 신청 순서로 놓고,
	 * 10개를 넘으면 시간 창마다 10개씩 이어서 돌려 모든 하입이 고르게 노출되게 한다. 10개 이하이면 있는 만큼만 보이며 중복으로 채우지 않는다.
	 */
	public Carousel carousel(List<String> categories, Instant now) {
		reconcile(null);
		List<String> cats = categories == null ? List.of() : categories.stream().filter(c -> c != null && !c.isBlank()).toList();
		List<long[]> eligible = jdbc.sql("""
				SELECT h.hype_id, h.service_id FROM hypes h JOIN services s ON s.service_id = h.service_id
				JOIN users o ON o.user_id = s.owner_id
				WHERE h.status = 'ACTIVE' AND h.ends_at > now() AND s.visibility_status = 'PUBLIC' AND s.availability_status = 'AVAILABLE'
				  AND (s.team_id IS NOT NULL OR o.account_status = 'ACTIVE')
				  AND (:none OR EXISTS (SELECT 1 FROM service_categories sc JOIN categories c ON c.category_id = sc.category_id
				        WHERE sc.service_id = s.service_id AND c.code IN (:cats)))
				ORDER BY h.first_started_at, h.hype_id""")
			.param("none", cats.isEmpty())
			.param("cats", cats.isEmpty() ? List.of("") : cats)
			.query((rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)})
			.list();
		long window = Math.floorDiv(now.getEpochSecond(), ROTATION_SECONDS);
		Instant rotatesAt = Instant.ofEpochSecond((window + 1) * ROTATION_SECONDS);
		List<long[]> bundle = pick(eligible, window);
		List<Long> ids = bundle.stream().map(b -> b[1]).toList();
		Map<Long, Long> hypeIds = new LinkedHashMap<>();
		bundle.forEach(b -> hypeIds.put(b[1], b[0]));
		List<ServiceResponse> items = ids.isEmpty() ? List.of() : services.publicServices(ids);
		return new Carousel(items, hypeIds, eligible.size(), rotatesAt);
	}

	/** 시간 창 번호로 N개 중 10개를 이어서 고른다. N이 10 이하이면 전부, 아니면 창마다 10칸씩 앞으로 이동한다. */
	static <T> List<T> pick(List<T> all, long window) {
		int n = all.size();
		if (n <= BUNDLE_SIZE) {
			return all;
		}
		int start = (int) Math.floorMod(window * BUNDLE_SIZE, (long) n);
		List<T> out = new ArrayList<>(BUNDLE_SIZE);
		for (int i = 0; i < BUNDLE_SIZE; i++) {
			out.add(all.get((start + i) % n));
		}
		return out;
	}

	/** 노출(IMPRESSION)·상세 이동(DETAIL)·이용하기 클릭(LAUNCH)을 활성 하입에 한해 일별로 집계한다. 구매 자체는 어떤 점수에도 반영하지 않는다. */
	public void record(String type, List<Long> hypeIds) {
		String column = switch (type == null ? "" : type) {
			case "IMPRESSION" -> "impressions";
			case "DETAIL" -> "detail_moves";
			case "LAUNCH" -> "launches";
			default -> throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		};
		if (hypeIds == null || hypeIds.isEmpty() || hypeIds.size() > BUNDLE_SIZE) {
			throw new BusinessException(WalletErrorCode.INVALID_INPUT);
		}
		for (long id : hypeIds.stream().distinct().toList()) {
			jdbc.sql("""
					INSERT INTO hype_daily_stats (hype_id, day, %s) SELECT h.hype_id, (now() AT TIME ZONE 'Asia/Seoul')::date, 1 FROM hypes h
					WHERE h.hype_id = :h AND h.status = 'ACTIVE' AND h.ends_at > now()
					ON CONFLICT (hype_id, day) DO UPDATE SET %s = hype_daily_stats.%s + 1""".formatted(column, column, column))
				.param("h", id)
				.update();
		}
	}

	/** 내가 관리하는 서비스의 하입 현황과 누적 성과. */
	public List<Mine> mine(UUID userId) {
		reconcile(null);
		return jdbc.sql("""
				SELECT h.hype_id, h.service_id, s.name, h.status, h.end_reason, h.first_started_at, h.ends_at,
				  COALESCE((SELECT sum(impressions) FROM hype_daily_stats d WHERE d.hype_id = h.hype_id), 0),
				  COALESCE((SELECT sum(detail_moves) FROM hype_daily_stats d WHERE d.hype_id = h.hype_id), 0),
				  COALESCE((SELECT sum(launches) FROM hype_daily_stats d WHERE d.hype_id = h.hype_id), 0)
				FROM hypes h JOIN services s ON s.service_id = h.service_id
				WHERE (s.team_id IS NULL AND s.owner_id = :u)
				   OR (s.team_id IS NOT NULL AND EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = s.team_id AND m.user_id = :u AND m.role IN ('OWNER','ADMIN')))
				ORDER BY h.hype_id DESC LIMIT 50""")
			.param("u", userId)
			.query((rs, i) -> new Mine(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant(),
					rs.getTimestamp(7).toInstant(), rs.getInt(8), rs.getInt(9), rs.getInt(10)))
			.list();
	}

	/** 운영진 목록: 활성·최근 하입과 성과. */
	public List<Mine> adminList() {
		reconcile(null);
		return jdbc.sql("""
				SELECT h.hype_id, h.service_id, s.name, h.status, h.end_reason, h.first_started_at, h.ends_at,
				  COALESCE((SELECT sum(impressions) FROM hype_daily_stats d WHERE d.hype_id = h.hype_id), 0),
				  COALESCE((SELECT sum(detail_moves) FROM hype_daily_stats d WHERE d.hype_id = h.hype_id), 0),
				  COALESCE((SELECT sum(launches) FROM hype_daily_stats d WHERE d.hype_id = h.hype_id), 0)
				FROM hypes h JOIN services s ON s.service_id = h.service_id ORDER BY (h.status = 'ACTIVE') DESC, h.hype_id DESC LIMIT 100""")
			.query((rs, i) -> new Mine(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant(),
					rs.getTimestamp(7).toInstant(), rs.getInt(8), rs.getInt(9), rs.getInt(10)))
			.list();
	}

	/** 악성 홍보·정책 위반으로 강제 중단. 웹전은 반환하지 않는다. */
	@Transactional
	public void adminStop(UUID admin, long hypeId, String reason) {
		WalletSettingsService.requireReason(reason);
		int n = jdbc.sql("UPDATE hypes SET status = 'STOPPED', end_reason = 'POLICY', ended_at = now() WHERE hype_id = :h AND status = 'ACTIVE'")
			.param("h", hypeId)
			.update();
		if (n == 0) {
			throw new BusinessException(WalletErrorCode.NOT_FOUND);
		}
		audit.record(admin, "HYPE", String.valueOf(hypeId), "HYPE_STOP", reason.strip(), AdminAudit.state("status", "ACTIVE"), AdminAudit.state("status", "STOPPED"));
	}

	/**
	 * WEBTER 귀책 오류로 운영진이 확인한 하입 복원: 이 하입의 구매 웹전을 모두 되돌리고 하입을 종료(REFUNDED)한다.
	 * 이미 복원했다면 아무것도 바꾸지 않는다.
	 */
	@Transactional
	public int adminRestore(UUID admin, long hypeId, String reason) {
		WalletSettingsService.requireReason(reason);
		String status = jdbc.sql("SELECT status FROM hypes WHERE hype_id = :h FOR UPDATE")
			.param("h", hypeId)
			.query(String.class)
			.optional()
			.orElseThrow(() -> new BusinessException(WalletErrorCode.NOT_FOUND));
		if (status.equals("REFUNDED")) {
			return 0;
		}
		record P(long id, UUID user, String key, int price) {
		}
		List<P> purchases = jdbc.sql("""
				SELECT p.purchase_id, p.user_id, p.request_key, p.price FROM hype_purchases hp JOIN webjeon_purchases p ON p.purchase_id = hp.purchase_id
				WHERE hp.hype_id = :h AND p.status = 'COMPLETED' ORDER BY p.purchase_id""")
			.param("h", hypeId)
			.query((rs, i) -> new P(rs.getLong(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4)))
			.list();
		int total = 0;
		for (P p : purchases) {
			long wallet = ledger.walletId(p.user(), Kind.OPERATING);
			ledger.restore(wallet, PassService.idem(p.user(), p.key()), "purchase-restore:" + p.id(), "HYPE_RESTORE", admin);
			jdbc.sql("UPDATE webjeon_purchases SET status = 'RESTORED', restored_at = now() WHERE purchase_id = :p").param("p", p.id()).update();
			total += p.price();
		}
		jdbc.sql("UPDATE hypes SET status = 'REFUNDED', end_reason = 'WEBTER_FAULT', ended_at = now() WHERE hype_id = :h").param("h", hypeId).update();
		audit.record(admin, "HYPE", String.valueOf(hypeId), "HYPE_RESTORE", reason.strip(), AdminAudit.state("status", status),
				AdminAudit.state("status", "REFUNDED", "refunded", total));
		return total;
	}

}
