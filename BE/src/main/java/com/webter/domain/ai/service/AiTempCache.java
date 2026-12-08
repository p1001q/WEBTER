package com.webter.domain.ai.service;

import com.webter.domain.ai.config.AiProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * 동일 회원·동일 입력의 결과를 일정 시간(기본 24시간) 재사용하는 임시 캐시. 영구 이력이 아니며 만료 시 지운다.
 * 키는 회원·기능·입력 조각의 SHA-256이라 입력 원문은 저장하지 않는다. 캐시 조회는 횟수·예산을 쓰지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AiTempCache {

	private final JdbcClient jdbc;
	private final AiProperties properties;

	public static String key(UUID userId, AiFeature feature, String... parts) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			digest.update((userId + "\u0000" + feature.key()).getBytes(StandardCharsets.UTF_8));
			for (String part : parts) {
				digest.update((byte) 0);
				digest.update((part == null ? "" : part).getBytes(StandardCharsets.UTF_8));
			}
			return HexFormat.of().formatHex(digest.digest());
		}
		catch (java.security.NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** 유효한 캐시 결과(JSON 문자열)와 저장 시각을 돌려준다. */
	public record Hit(String json, java.time.OffsetDateTime createdAt) {
	}

	public Optional<Hit> find(String key) {
		return jdbc.sql("SELECT result, created_at FROM ai_temp_cache WHERE cache_key = :k AND expires_at > now()")
			.param("k", key)
			.query((rs, i) -> new Hit(rs.getString(1), rs.getObject(2, java.time.OffsetDateTime.class)))
			.optional();
	}

	public void put(String key, AiFeature feature, String json) {
		jdbc.sql("DELETE FROM ai_temp_cache WHERE expires_at <= now()").update();
		jdbc.sql("""
				INSERT INTO ai_temp_cache (cache_key, feature, result, created_at, expires_at)
				VALUES (:k, :f, :r, now(), now() + make_interval(hours => :h))
				ON CONFLICT (cache_key) DO UPDATE SET result = excluded.result, created_at = excluded.created_at,
				expires_at = excluded.expires_at""")
			.param("k", key)
			.param("f", feature.key())
			.param("r", json)
			.param("h", properties.cacheHours())
			.update();
	}

}
