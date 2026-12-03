package com.webter.global.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

// 공개 목록 캐시: 정렬 결과만 보관하고 읽을 때 공개 상태를 다시 확인하며, 캐시 장애는 DB 조회로 넘어간다.
@Import(ListCacheTests.Config.class)
class ListCacheTests extends DomainFixtureTest {

	static final Map<String, String> MEMORY = new HashMap<>();
	static volatile boolean broken;

	@TestConfiguration
	static class Config {

		@Bean
		@Primary
		ListCache testListCache() {
			return new ListCache(new ListCache.Store() {
				@Override
				public String get(String key) {
					if (broken) {
						throw new IllegalStateException("redis down");
					}
					return MEMORY.get(key);
				}

				@Override
				public void put(String key, String value, Duration ttl) {
					if (broken) {
						throw new IllegalStateException("redis down");
					}
					MEMORY.put(key, value);
				}
			});
		}

	}

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	long collection(com.webter.domain.user.entity.User owner, String visibility) {
		em.flush();
		Number id = (Number) em.createNativeQuery("""
				insert into collections (owner_user_id, title, summary, visibility, moderation_status, created_by)
				values (:u, '모음', '요약', :v, 'NORMAL', :u) returning collection_id""")
			.setParameter("u", owner.getId())
			.setParameter("v", visibility)
			.getSingleResult();
		return id.longValue();
	}

	@Test
	void encodeAndDecodeRoundTrip() {
		var value = new ListCache.Ids(List.of(3L, 1L, 2L), 42);
		assertThat(ListCache.decode(ListCache.encode(value))).isEqualTo(value);
		assertThat(ListCache.decode(ListCache.encode(new ListCache.Ids(List.of(), 0)))).isEqualTo(new ListCache.Ids(List.of(), 0));
		assertThat(ListCache.decode("garbage")).isNull();
	}

	@Test
	void collectionExploreCachesOrderButRevalidatesPublicStateOnEveryRead() throws Exception {
		MEMORY.clear();
		broken = false;
		var owner = createUser("lc_owner1");
		long a = collection(owner, "PUBLIC");
		long b = collection(owner, "PUBLIC");
		flushAndClear();
		mvc.perform(get("/api/collections?sort=LATEST")).andExpect(status().isOk()).andExpect(jsonPath("$.data.items.length()").value(2));
		assertThat(MEMORY).isNotEmpty();
		// 비공개로 바꾸면 캐시에 ID가 남아 있어도 바로 목록에서 빠진다
		jdbc.update("update collections set visibility = 'PRIVATE' where collection_id = ?", a);
		mvc.perform(get("/api/collections?sort=LATEST")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].id").value("" + b));
		// 검색어가 있으면 캐시를 쓰지 않는다
		MEMORY.clear();
		mvc.perform(get("/api/collections?sort=LATEST&q=모음")).andExpect(status().isOk());
		assertThat(MEMORY).isEmpty();
	}

	@Test
	void cacheFailureFallsBackToDatabase() throws Exception {
		MEMORY.clear();
		var owner = createUser("lc_owner2");
		collection(owner, "PUBLIC");
		flushAndClear();
		broken = true;
		try {
			mvc.perform(get("/api/collections?sort=POPULAR")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items.length()").value(1));
			mvc.perform(get("/api/services?sort=POPULAR")).andExpect(status().isOk());
		}
		finally {
			broken = false;
		}
	}

	void tag(long serviceId, String name) {
		jdbc.update("INSERT INTO tags (name, normalized_name) VALUES (?, lower(?)) ON CONFLICT DO NOTHING", name, name);
		jdbc.update("INSERT INTO service_tags (service_id, tag_id, sort_order) SELECT ?, tag_id, 1 FROM tags WHERE normalized_name = lower(?)",
				serviceId, name);
	}

	void category(long serviceId, String code) {
		jdbc.update("INSERT INTO service_categories (service_id, category_id, sort_order) SELECT ?, category_id, 1 FROM categories WHERE code = ?",
				serviceId, code);
	}

	@Test
	void serviceListCacheKeySeparatesTagAndCategoryAndStillRevalidates() throws Exception {
		MEMORY.clear();
		broken = false;
		var owner = createUser("lc_owner4");
		long a = createService(owner, "https://example.com/lc-tag-a").getId();
		long b = createService(owner, "https://example.com/lc-tag-b").getId();
		tag(a, "퍼즐");
		tag(b, "음악");
		category(a, "PLAY");
		category(b, "CREATIVE");
		flushAndClear();
		mvc.perform(get("/api/services?tag=퍼즐")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].id").value("" + a));
		// 같은 조건에 다른 태그·카테고리를 주면 다른 키로 따로 보관되어 서로의 결과가 섞이지 않는다
		mvc.perform(get("/api/services?tag=음악")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[0].id").value("" + b));
		mvc.perform(get("/api/services?category=PLAY&tag=음악")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items.length()").value(0));
		mvc.perform(get("/api/services?category=PLAY")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items.length()").value(1));
		assertThat(MEMORY.keySet().stream().filter(k -> k.startsWith("cache:services:list:")).count()).isEqualTo(4);
		// 대소문자와 앞의 #만 다른 태그는 같은 키를 쓴다
		mvc.perform(get("/api/services").param("tag", "#퍼즐")).andExpect(status().isOk());
		assertThat(MEMORY.keySet().stream().filter(k -> k.startsWith("cache:services:list:")).count()).isEqualTo(4);
		// 캐시된 태그 목록도 비공개로 바뀌면 바로 빠진다
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", a);
		mvc.perform(get("/api/services?tag=퍼즐")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items.length()").value(0));
	}

	@Test
	void serviceListCachesOrderAndDropsServicesThatTurnedPrivate() throws Exception {
		MEMORY.clear();
		broken = false;
		var owner = createUser("lc_owner3");
		long keep = createService(owner, "https://example.com/lc-keep").getId();
		long drop = createService(owner, "https://example.com/lc-drop").getId();
		flushAndClear();
		mvc.perform(get("/api/services?sort=LATEST")).andExpect(status().isOk());
		assertThat(MEMORY.keySet()).anyMatch(k -> k.startsWith("cache:services:list:"));
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", drop);
		mvc.perform(get("/api/services?sort=LATEST")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].id").value("" + keep));
	}

}
