package com.webter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

// V23~V25: 운영과 같은 데이터가 있는 DB(V18)에 업그레이드해도 기존 데이터가 그대로이고 반응 이력이 채워지며 트리거가 동작하는지 확인한다.
class AnalyticsBaseMigrationTests {

	static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static JdbcTemplate jdbc;

	static UUID owner = UUID.randomUUID();

	static UUID member = UUID.randomUUID();

	static Long service;

	@BeforeAll
	static void upgradeWithExistingData() {
		postgres.start();
		DriverManagerDataSource dataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(),
				postgres.getPassword());
		jdbc = new JdbcTemplate(dataSource);
		flyway(dataSource, "18").migrate();
		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'mig_owner', '제작자')", owner);
		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'mig_member', '회원')", member);
		Long policy = jdbc.queryForObject(
				"SELECT policy_document_id FROM policy_documents WHERE document_type = 'SERVICE_REGISTRATION' LIMIT 1", Long.class);
		service = jdbc.queryForObject("""
				INSERT INTO services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registration_policy_id, registration_agreed_at, device_codes)
				VALUES (?, '기존 서비스', '소개', 'https://mig.example.com', 'https://mig.example.com', 'TOY', 'FREE',
				  ?, now(), '["PC"]') RETURNING service_id""", Long.class, owner, policy);
		jdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type) VALUES (?, ?, 'SAVE')", member, service);
		jdbc.update("""
				INSERT INTO reviews (service_id, author_id, author_kind, rating, content) VALUES (?, ?, 'MEMBER', 'RECOMMEND', '좋아요')""",
				service, member);
		jdbc.update("INSERT INTO service_events (service_id, actor_key, event_type) VALUES (?, 'ip:x', 'VIEW')", service);
		jdbc.update("INSERT INTO service_events (service_id, actor_key, event_type) VALUES (?, 'ip:x', 'LAUNCH')", service);
		jdbc.update("""
				INSERT INTO analytics_events (event_id, event_type, target_type, target_id, occurred_at, session_id, entry_source,
				  previous_source) VALUES (?, 'service_impression', 'SERVICE', ?, now(), ?, 'direct', 'direct')""", UUID.randomUUID(),
				"" + service, UUID.randomUUID().toString());

		flyway(dataSource, null).migrate();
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

	private static long count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	@Test
	void existingDataIsKeptAndHistoryIsBackfilled() {
		assertThat(count("SELECT count(*) FROM services")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM service_events WHERE is_counted")).isEqualTo(2);
		assertThat(count("SELECT count(*) FROM analytics_events")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM service_reactions WHERE reaction_type = 'SAVE'")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM flyway_schema_history WHERE success AND version IN ('23', '24', '25')")).isEqualTo(3);
		// 기존 반응은 신규 1건씩 이력에 들어가고 취소는 만들지 않는다
		assertThat(count("SELECT count(*) FROM reaction_events WHERE source = 'BACKFILL' AND action = 'ADD' AND kind = 'SAVE'")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM reaction_events WHERE source = 'BACKFILL' AND kind = 'RECOMMEND'")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM reaction_events WHERE source = 'BACKFILL' AND kind = 'REVIEW'")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM reaction_events WHERE action = 'CANCEL'")).isZero();
		// 새 구조는 비어 있고(수집 비활성) 공식 누적 표도 비어 있어 기존 COUNT 기준 집계가 그대로다
		assertThat(count("SELECT count(*) FROM service_event_contexts")).isZero();
		assertThat(count("SELECT count(*) FROM service_event_archive")).isZero();
		assertThat(count("SELECT count(*) FROM analytics_coverage_days")).isZero();
		assertThat(count("SELECT count(*) FROM analytics_facts")).isEqualTo(1);
	}

	@Test
	void triggersLogCancelAndKeepHistoryOnCascade() {
		UUID other = UUID.randomUUID();
		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'mig_other', '다른 회원')", other);
		jdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type) VALUES (?, ?, 'SAVE')", other, service);
		jdbc.update("DELETE FROM service_reactions WHERE user_id = ? AND service_id = ? AND reaction_type = 'SAVE'", other, service);
		assertThat(count("SELECT count(*) FROM reaction_events WHERE user_id = ? AND service_id = ? AND source = 'LIVE'", other, service))
			.isEqualTo(2);
		// 회원 삭제로 반응이 연쇄 삭제돼도 이력은 익명으로 남고 오류가 없다
		jdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type) VALUES (?, ?, 'SAVE')", other, service);
		jdbc.update("DELETE FROM users WHERE user_id = ?", other);
		assertThat(count("SELECT count(*) FROM reaction_events WHERE user_id IS NULL AND action = 'CANCEL' AND service_id = ?", service))
			.isGreaterThanOrEqualTo(1);
	}

}
