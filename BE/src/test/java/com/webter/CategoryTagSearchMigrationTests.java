package com.webter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

// V12를 기존 데이터가 있는 DB에 적용했을 때 데이터가 새 기준으로 옮겨지는지 확인한다.
// 공용 테스트 DB와 섞이지 않도록 별도 컨테이너에서 V10까지 적용하고 옛 데이터를 넣은 뒤 V12를 적용한다.
class CategoryTagSearchMigrationTests {

	static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static JdbcTemplate jdbc;

	static UUID alice = UUID.randomUUID();

	static UUID bob = UUID.randomUUID();

	static UUID carol = UUID.randomUUID();

	static UUID mixedCase = UUID.randomUUID();

	static long timer;

	static long formatter;

	static long game;

	@BeforeAll
	static void migrateWithLegacyData() {
		postgres.start();
		DriverManagerDataSource dataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(),
				postgres.getPassword());
		jdbc = new JdbcTemplate(dataSource);
		flyway(dataSource, "10").migrate();

		for (UUID id : List.of(alice, bob, carol)) {
			jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, ?, ?)", id,
					"u" + id.toString().substring(0, 8), "회원");
		}
		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'Mixed.Case_Id', '대문자')", mixedCase);
		timer = service(alice, "타이머", "PRODUCTIVITY", "UTILITY", "LIFE");
		formatter = service(alice, "포매터", "DEV_TOOLS", "UTILITY", "ETC");
		game = service(bob, "게임", "PLAY", "DESIGN");
		interests(alice, "UTILITY", "PRODUCTIVITY", "DESIGN");
		interests(bob, "DEV_TOOLS", "PLAY", "ETC");
		interests(carol, "LIFE");
		draft(alice, "[\"util\", \"design\", \"prod\"]");
		draft(bob, "[\"play\", \"dev\", \"etc\"]");
		draft(carol, "[]");
		jdbc.update("INSERT INTO daily_usage (actor_key, usage_date, usage_type, used_count) VALUES ('guest', current_date, 'AI_SEARCH', 2)");
		jdbc.update("INSERT INTO daily_usage (actor_key, usage_date, usage_type, user_id, used_count) VALUES ('member', current_date, 'SERVICE_REGISTRATION', ?, 1)", alice);
		jdbc.update("INSERT INTO tags (name, normalized_name) VALUES ('타이머', '타이머')");
		jdbc.update("INSERT INTO service_tags (service_id, tag_id, sort_order) SELECT ?, tag_id, 5 FROM tags", timer);

		flyway(dataSource, "13").migrate();
	}

	@AfterAll
	static void stop() {
		postgres.stop();
	}

	private static Flyway flyway(DriverManagerDataSource dataSource, String target) {
		var config = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration");
		if (target != null) {
			config.target(target);
		}
		return config.load();
	}

	private static long service(UUID owner, String name, String... categoryCodes) {
		Long policy = jdbc.queryForObject(
				"SELECT policy_document_id FROM policy_documents WHERE document_type = 'SERVICE_REGISTRATION'",
				Long.class);
		Long id = jdbc.queryForObject("""
				INSERT INTO services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registrant_type, registration_policy_id, registration_agreed_at, device_codes)
				VALUES (?, ?, '소개', ?, ?, 'TOY', 'FREE', 'INDIVIDUAL', ?, now(), '["PC"]')
				RETURNING service_id""", Long.class, owner, name, "https://" + name.hashCode() + ".example.com",
				"https://" + name.hashCode() + ".example.com", policy);
		for (int i = 0; i < categoryCodes.length; i++) {
			jdbc.update("""
					INSERT INTO service_categories (service_id, category_id, sort_order)
					SELECT ?, category_id, ? FROM categories WHERE code = ?""", id, i + 1, categoryCodes[i]);
		}
		return id;
	}

	private static void interests(UUID user, String... categoryCodes) {
		for (int i = 0; i < categoryCodes.length; i++) {
			jdbc.update("""
					INSERT INTO user_interests (user_id, category_id, sort_order)
					SELECT ?, category_id, ? FROM categories WHERE code = ?""", user, i + 1, categoryCodes[i]);
		}
	}

	private static void draft(UUID user, String cats) {
		jdbc.update("INSERT INTO service_registration_drafts (user_id, revision, payload) VALUES (?, ?, ?::jsonb)",
				user, UUID.randomUUID(), "{\"name\": \"초안\", \"cats\": " + cats + ", \"tags\": []}");
	}

	private static List<String> serviceCategories(long serviceId) {
		return jdbc.queryForList("""
				SELECT c.code FROM service_categories sc JOIN categories c ON c.category_id = sc.category_id
				WHERE sc.service_id = ? ORDER BY sc.sort_order""", String.class, serviceId);
	}

	private static List<String> interests(UUID user) {
		return jdbc.queryForList("""
				SELECT c.code FROM user_interests ui JOIN categories c ON c.category_id = ui.category_id
				WHERE ui.user_id = ? ORDER BY ui.sort_order""", String.class, user);
	}

	@Test
	void activeCategoriesFollowNewOrder() {
		List<Map<String, Object>> rows = jdbc.queryForList(
				"SELECT code, name, sort_order, is_active FROM categories ORDER BY sort_order");

		assertThat(rows).extracting(r -> r.get("code"))
			.containsExactly("PLAY", "CREATIVE", "LIFE", "LEARNING", "TOOLS", "ETC", "UTILITY", "DEV_TOOLS");
		assertThat(rows).extracting(r -> r.get("name"))
			.containsExactly("놀이", "창작", "생활", "학습", "도구", "기타", "유틸리티", "개발자 도구");
		assertThat(rows).extracting(r -> r.get("is_active"))
			.containsExactly(true, true, true, true, true, true, false, false);
	}

	@Test
	void serviceCategoriesAreMergedKeepingOrder() {
		// 도구로 합쳐진 두 카테고리는 앞선 하나만 남고, 대표 카테고리와 순서가 유지된다
		assertThat(serviceCategories(timer)).containsExactly("TOOLS", "LIFE");
		assertThat(serviceCategories(formatter)).containsExactly("ETC", "TOOLS");
		assertThat(serviceCategories(game)).containsExactly("PLAY", "CREATIVE");
		Integer gaps = jdbc.queryForObject("""
				SELECT count(*) FROM (
				  SELECT service_id, max(sort_order) <> count(*) AS gap FROM service_categories GROUP BY service_id
				) x WHERE gap""", Integer.class);
		assertThat(gaps).isZero();
	}

	@Test
	void interestsAreMergedKeepingOrder() {
		assertThat(interests(alice)).containsExactly("TOOLS", "CREATIVE");
		assertThat(interests(bob)).containsExactly("ETC", "PLAY");
		assertThat(interests(carol)).containsExactly("LIFE");
	}

	@Test
	void noRelationPointsToInactiveCategory() {
		Integer left = jdbc.queryForObject("""
				SELECT (SELECT count(*) FROM service_categories sc JOIN categories c USING (category_id) WHERE NOT c.is_active)
				     + (SELECT count(*) FROM user_interests ui JOIN categories c USING (category_id) WHERE NOT c.is_active)""",
				Integer.class);
		assertThat(left).isZero();
	}

	@Test
	void draftCategoryIdsAreConverted() {
		assertThat(draftCats(alice)).isEqualTo("[\"tools\", \"creative\"]");
		assertThat(draftCats(bob)).isEqualTo("[\"play\", \"etc\"]");
		assertThat(draftCats(carol)).isEqualTo("[]");
		assertThat(jdbc.queryForObject(
				"SELECT payload ->> 'name' FROM service_registration_drafts WHERE user_id = ?", String.class, alice))
			.isEqualTo("초안");
	}

	private static String draftCats(UUID user) {
		return jdbc.queryForObject("SELECT payload -> 'cats' FROM service_registration_drafts WHERE user_id = ?",
				String.class, user);
	}

	@Test
	void tagsAllowUpToTenAndKeepExistingRows() {
		Integer kept = jdbc.queryForObject("SELECT count(*) FROM service_tags WHERE service_id = ?", Integer.class, timer);
		assertThat(kept).isEqualTo(1);
		String check = jdbc.queryForObject("""
				SELECT pg_get_constraintdef(oid) FROM pg_constraint
				WHERE conrelid = 'service_tags'::regclass AND conname = 'service_tags_sort_order_check'""", String.class);
		assertThat(check).contains("<= 10");
	}

	@Test
	void aiSearchUsageIsRemovedAndNoLongerAllowed() {
		assertThat(jdbc.queryForList("SELECT usage_type FROM daily_usage", String.class))
			.containsExactly("SERVICE_REGISTRATION");
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO daily_usage (actor_key, usage_date, usage_type) VALUES ('guest2', current_date, 'AI_SEARCH')"))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void existingUsernamesAreLowerCasedAndChangeHistoryTableExists() {
		assertThat(jdbc.queryForObject("SELECT username FROM users WHERE user_id = ?", String.class, mixedCase))
			.isEqualTo("mixed.case_id");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE username <> lower(username)", Integer.class))
			.isZero();
		jdbc.update("INSERT INTO username_changes (user_id, old_username, new_username) VALUES (?, 'mixed.case_id', 'next_id')",
				mixedCase);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM username_changes WHERE user_id = ?", Integer.class, mixedCase))
			.isEqualTo(1);
		assertThatThrownBy(() -> jdbc.update("UPDATE users SET username = 'Upper' WHERE user_id = ?", alice))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

}
