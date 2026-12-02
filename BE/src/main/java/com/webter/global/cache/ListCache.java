package com.webter.global.cache;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 공개 목록의 정렬 결과(대상 ID 순서와 전체 수)만 잠깐 보관하는 Cache-Aside 캐시.
 * - 로그인 세션 Redis와 별개의 캐시 전용 Redis(메모리 한도·LRU 제거)에만 연결한다. 설정이 없으면 아무것도 하지 않는다.
 * - 값에는 이름·소개·회원 정보가 없다. 호출하는 쪽이 읽은 뒤 현재 공개 상태를 DB에서 다시 확인한다(제재·비공개는 즉시 반영).
 * - 캐시 장애·지연은 요청을 실패시키지 않고 DB 조회로 넘어가며, 실패하면 30초간 캐시를 건너뛰어 폭주를 막는다.
 * - 세션용 RedisConnectionFactory 자동 설정을 대체하지 않도록 이 클래스 안에서만 연결을 만든다.
 */
@Slf4j
@Component
public class ListCache implements DisposableBean {

	/** 보관 시간(정책 Q87의 초기 권장값 5분) */
	public static final Duration TTL = Duration.ofMinutes(5);

	static final long BREAKER_MS = 30_000;

	public record Ids(List<Long> ids, long total) {
	}

	/** 저장소 추상화. 운영은 Redis, 시험은 메모리 구현을 쓴다. */
	public interface Store {

		String get(String key);

		void put(String key, String value, Duration ttl);

	}

	private final Store store;
	private final LettuceConnectionFactory factory;
	private volatile long openUntil;

	@Autowired
	public ListCache(Environment env) {
		String host = env.getProperty("app.cache.redis.host");
		if (host == null || host.isBlank()) {
			store = null;
			factory = null;
			return;
		}
		var config = new RedisStandaloneConfiguration(host.trim(), env.getProperty("app.cache.redis.port", Integer.class, 6379));
		String password = env.getProperty("app.cache.redis.password");
		if (password != null && !password.isBlank()) {
			config.setPassword(password);
		}
		var client = LettuceClientConfiguration.builder().commandTimeout(Duration.ofMillis(300)).build();
		factory = new LettuceConnectionFactory(config, client);
		factory.afterPropertiesSet();
		var template = new StringRedisTemplate(factory);
		template.afterPropertiesSet();
		store = new Store() {
			@Override
			public String get(String key) {
				return template.opsForValue().get(key);
			}

			@Override
			public void put(String key, String value, Duration ttl) {
				template.opsForValue().set(key, value, ttl);
			}
		};
	}

	/** 시험·확장용. 주어진 저장소를 그대로 쓴다. */
	public ListCache(Store store) {
		this.store = store;
		this.factory = null;
	}

	public boolean enabled() {
		return store != null;
	}

	public Optional<Ids> get(String key) {
		if (store == null || System.currentTimeMillis() < openUntil) {
			return Optional.empty();
		}
		try {
			String raw = store.get("cache:" + key);
			return raw == null ? Optional.empty() : Optional.ofNullable(decode(raw));
		}
		catch (RuntimeException e) {
			trip(e);
			return Optional.empty();
		}
	}

	public void put(String key, Ids value) {
		if (store == null || System.currentTimeMillis() < openUntil) {
			return;
		}
		try {
			store.put("cache:" + key, encode(value), TTL);
		}
		catch (RuntimeException e) {
			trip(e);
		}
	}

	private void trip(RuntimeException e) {
		openUntil = System.currentTimeMillis() + BREAKER_MS;
		log.warn("list cache unavailable; falling back to the database for {}s: {}", BREAKER_MS / 1000,
				e.getClass().getSimpleName());
	}

	static String encode(Ids value) {
		var sb = new StringBuilder().append(value.total()).append('|');
		for (int i = 0; i < value.ids().size(); i++) {
			sb.append(i == 0 ? "" : ",").append(value.ids().get(i));
		}
		return sb.toString();
	}

	static Ids decode(String raw) {
		try {
			int bar = raw.indexOf('|');
			long total = Long.parseLong(raw.substring(0, bar));
			String rest = raw.substring(bar + 1);
			List<Long> ids = new ArrayList<>();
			if (!rest.isEmpty()) {
				for (String part : rest.split(",")) {
					ids.add(Long.parseLong(part));
				}
			}
			return new Ids(ids, total);
		}
		catch (RuntimeException e) {
			// 형식이 깨진 값은 없는 것으로 본다
			return null;
		}
	}

	@Override
	public void destroy() {
		if (factory != null) {
			factory.destroy();
		}
	}

}
