package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.AnalyticsTargets.Type;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자체 상세 분석 이벤트 수집(선택 동의 후). 동의 없는 요청은 거부하고 기능이 꺼져 있으면 저장 없이 성공으로 응답한다.
 * 대상 공개 여부·제작자 제외·봇 제외·이벤트 ID 멱등성을 서버에서 검증한다. 이메일·URL·검색어 같은 원문은 받지 않는다.
 */
@Service
public class AnalyticsIngestService {

	public static final int MAX_BATCH = 50;
	static final int MAX_DURATION_MS = 30 * 60 * 1000;
	static final Pattern UUID_FORMAT = Pattern
		.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
	static final Pattern BOT = Pattern
		.compile("bot|crawl|spider|slurp|headless|preview|facebookexternalhit|bingpreview", Pattern.CASE_INSENSITIVE);

	static final Set<String> SOURCES = Set.of("direct", "home", "trending", "popular", "latest", "category", "search",
			"collection", "profile", "team", "similar", "saved", "google", "naver", "instagram", "youtube", "x",
			"messenger", "external");
	static final Set<String> SHARE_METHODS = Set.of("link", "qr", "native_share");

	private static final Set<Type> ALL = Set.of(Type.SERVICE, Type.COLLECTION, Type.PROFILE, Type.TEAM);
	/** 이벤트 종류별로 허용하는 대상 종류 */
	static final Map<String, Set<Type>> RULES = Map.ofEntries(Map.entry("service_impression", Set.of(Type.SERVICE)),
			Map.entry("collection_viewed", Set.of(Type.COLLECTION)),
			Map.entry("profile_viewed", Set.of(Type.PROFILE, Type.TEAM)),
			Map.entry("shared_content_viewed", ALL), Map.entry("share_link_copied", ALL),
			Map.entry("qr_downloaded", ALL), Map.entry("native_share_completed", ALL),
			Map.entry("profile_external_link_clicked", Set.of(Type.PROFILE, Type.TEAM)),
			Map.entry("profile_email_copied", Set.of(Type.PROFILE, Type.TEAM)),
			Map.entry("preview_image_impression", Set.of(Type.SERVICE)),
			Map.entry("active_display_time_recorded", ALL), Map.entry("github_link_clicked", Set.of(Type.SERVICE)));

	public record Item(String eventId, String type, String targetType, String targetId, Instant occurredAt,
			String entrySource, String previousSource, String shareMethod, Integer durationMs, Integer imagePosition) {
	}

	public record Batch(boolean consent, String visitorKey, String sessionId, List<Item> events) {
	}

	private final JdbcClient jdbc;
	private final AnalyticsTargets targets;
	private final boolean enabled;

	public AnalyticsIngestService(JdbcClient jdbc, AnalyticsTargets targets,
			@Value("${app.analytics.enabled:false}") boolean enabled) {
		this.jdbc = jdbc;
		this.targets = targets;
		this.enabled = enabled;
	}

	public boolean enabled() {
		return enabled;
	}

	/** 저장한 이벤트 수를 돌려준다. */
	@Transactional
	public int ingest(Batch batch, UUID viewer, String userAgent) {
		if (batch == null || !batch.consent() || batch.events() == null || batch.events().isEmpty()
				|| batch.events().size() > MAX_BATCH || !uuid(batch.sessionId())
				|| (batch.visitorKey() != null && !uuid(batch.visitorKey()))) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (!enabled || (userAgent != null && BOT.matcher(userAgent).find())) {
			return 0;
		}
		Instant now = Instant.now();
		Map<String, Boolean> publicCache = new HashMap<>();
		Map<String, Boolean> makerCache = new HashMap<>();
		int stored = 0;
		for (Item item : batch.events()) {
			if (item == null) {
				throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
			}
			var type = targets.parse(item.targetType());
			if (type.isEmpty() || item.type() == null || !RULES.containsKey(item.type())
					|| !RULES.get(item.type()).contains(type.get()) || !uuid(item.eventId()) || item.targetId() == null
					|| item.entrySource() == null || item.previousSource() == null || !SOURCES.contains(item.entrySource())
					|| !SOURCES.contains(item.previousSource())) {
				throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
			}
			// 같은 대상이 다른 문자열(05, +5 등)로 쪼개져 저장되지 않도록 표준 형태로 바꾼다
			String targetId = targets.canonicalId(type.get(), item.targetId())
				.orElseThrow(() -> new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE));
			if (!validExtras(item)) {
				throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
			}
			String key = type.get() + ":" + targetId;
			if (!publicCache.computeIfAbsent(key, k -> targets.isPublic(type.get(), targetId))) {
				continue;
			}
			boolean maker = makerCache.computeIfAbsent(key, k -> targets.isMaker(type.get(), targetId, viewer));
			Instant at = item.occurredAt() == null || item.occurredAt().isBefore(now.minus(Duration.ofDays(1)))
					|| item.occurredAt().isAfter(now.plus(Duration.ofMinutes(5))) ? now : item.occurredAt();
			stored += jdbc.sql("""
					INSERT INTO analytics_events (event_id, event_type, target_type, target_id, occurred_at, visitor_key,
					  user_id, session_id, entry_source, previous_source, share_method, duration_ms, image_position,
					  excluded, exclusion_reason)
					VALUES (:id, :type, :tt, :tid, :at, :visitor, :user, :session, :entry, :prev, :method, :dur, :pos,
					  :excluded, :reason)
					ON CONFLICT (event_id) DO NOTHING""")
				.param("id", UUID.fromString(item.eventId()))
				.param("type", item.type())
				.param("tt", type.get().name())
				.param("tid", targetId)
				.param("at", Timestamp.from(at))
				.param("visitor", batch.visitorKey())
				.param("user", viewer)
				.param("session", batch.sessionId())
				.param("entry", item.entrySource())
				.param("prev", item.previousSource())
				.param("method", item.shareMethod())
				.param("dur", item.durationMs())
				.param("pos", item.imagePosition())
				.param("excluded", maker)
				.param("reason", maker ? "MAKER" : null)
				.update();
		}
		if (viewer != null) {
			// 로그인한 현재 분석 세션의 이전 비회원 기록만 회원과 연결한다(다른 세션 소급 연결 금지)
			int linked = jdbc.sql("UPDATE analytics_events SET user_id = :u WHERE session_id = :s AND user_id IS NULL")
				.param("u", viewer)
				.param("s", batch.sessionId())
				.update();
			if (linked > 0) {
				excludeMakerEvents(batch.sessionId(), viewer);
			}
		}
		return stored;
	}

	/** 로그인 전에 쌓인 기록이 본인 자산에 대한 것이면 제작자 제외로 다시 표시한다. */
	private void excludeMakerEvents(String sessionId, UUID viewer) {
		var pairs = jdbc.sql("""
				SELECT DISTINCT target_type, target_id FROM analytics_events
				WHERE session_id = :s AND user_id = :u AND NOT excluded""")
			.param("s", sessionId)
			.param("u", viewer)
			.query((rs, i) -> new String[] { rs.getString(1), rs.getString(2) })
			.list();
		for (String[] pair : pairs) {
			if (targets.isMaker(Type.valueOf(pair[0]), pair[1], viewer)) {
				jdbc.sql("""
						UPDATE analytics_events SET excluded = TRUE, exclusion_reason = 'MAKER'
						WHERE session_id = :s AND user_id = :u AND target_type = :t AND target_id = :id AND NOT excluded""")
					.param("s", sessionId)
					.param("u", viewer)
					.param("t", pair[0])
					.param("id", pair[1])
					.update();
			}
		}
	}

	private static boolean validExtras(Item item) {
		boolean share = item.type().startsWith("share_") || item.type().equals("qr_downloaded")
				|| item.type().equals("native_share_completed") || item.type().equals("shared_content_viewed");
		if (share ? item.shareMethod() == null || !SHARE_METHODS.contains(item.shareMethod()) : item.shareMethod() != null) {
			return false;
		}
		if (item.type().equals("active_display_time_recorded")) {
			if (item.durationMs() == null || item.durationMs() < 1 || item.durationMs() > MAX_DURATION_MS) {
				return false;
			}
		}
		else if (item.durationMs() != null) {
			return false;
		}
		if (item.type().equals("preview_image_impression")) {
			return item.imagePosition() != null && item.imagePosition() >= 1 && item.imagePosition() <= 20;
		}
		return item.imagePosition() == null;
	}

	private static boolean uuid(String value) {
		return value != null && UUID_FORMAT.matcher(value).matches();
	}

}
