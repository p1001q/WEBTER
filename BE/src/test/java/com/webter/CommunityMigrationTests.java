package com.webter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

// V26~V29(소통터·문의)를 기존 데이터가 있는 DB(V22)에 적용했을 때 기존 신고·알림·서비스가 그대로 남고 새 구조가 동작하는지 확인한다.
class CommunityMigrationTests {

	static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static JdbcTemplate jdbc;

	static UUID member = UUID.randomUUID();

	static UUID reporter = UUID.randomUUID();

	static long service;

	@BeforeAll
	static void migrateWithExistingData() {
		postgres.start();
		DriverManagerDataSource dataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(),
				postgres.getPassword());
		jdbc = new JdbcTemplate(dataSource);
		flyway(dataSource, "22").migrate();

		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'mg_member', '회원')", member);
		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'mg_reporter', '신고자')", reporter);
		Long policy = jdbc.queryForObject(
				"SELECT policy_document_id FROM policy_documents WHERE document_type = 'SERVICE_REGISTRATION'", Long.class);
		service = jdbc.queryForObject("""
				INSERT INTO services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registration_policy_id, registration_agreed_at, device_codes)
				VALUES (?, '기존 서비스', '소개', 'https://mg.example.com', 'https://mg.example.com', 'TOY', 'FREE', ?, now(), '["PC"]')
				RETURNING service_id""", Long.class, member, policy);
		jdbc.update("""
				INSERT INTO reports (reporter_id, target_type, target_key, target_service_id, reason_code)
				VALUES (?, 'SERVICE', ?, ?, 'PHISHING_MALWARE')""", reporter, String.valueOf(service), service);
		jdbc.update("""
				INSERT INTO notifications (recipient_id, notification_type, target_service_id, dedupe_key)
				VALUES (?, 'SERVICE_HIDDEN', ?, 'SERVICE_HIDDEN:legacy')""", member, service);
		jdbc.update("INSERT INTO moderation_actions (target_type, target_key, action_type, reason) VALUES ('SERVICE', ?, 'TEMP_HIDE', '기존')",
				String.valueOf(service));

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

	@Test
	void existingDataSurvivesUpgrade() {
		assertThat(jdbc.queryForObject("SELECT count(*) FROM reports WHERE target_type = 'SERVICE'", Long.class)).isEqualTo(1L);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE notification_type = 'SERVICE_HIDDEN'", Long.class))
			.isEqualTo(1L);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM moderation_actions", Long.class)).isEqualTo(1L);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM services", Long.class)).isEqualTo(1L);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE version IN ('26','27','28','29') AND success",
				Long.class)).isEqualTo(4L);
	}

	@Test
	void newReportTargetsWorkAndTargetKeyStaysConsistent() {
		long post = jdbc.queryForObject(
				"INSERT INTO community_posts (board, author_id, title) VALUES ('USER', ?, '글') RETURNING post_id", Long.class, member);
		jdbc.update("INSERT INTO reports (reporter_id, target_type, target_key, target_post_id, reason_code) VALUES (?, 'COMMUNITY_POST', ?, ?, 'ABUSE')",
				reporter, String.valueOf(post), post);
		// 대상 종류와 ID가 어긋나면 DB가 거절한다
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO reports (reporter_id, target_type, target_key, target_post_id, reason_code) VALUES (?, 'COMMUNITY_OPINION', ?, ?, 'ABUSE')",
				reporter, String.valueOf(post), post)).isInstanceOf(DataAccessException.class);
		// 대상이 지워져도 신고 행은 남고 대상 ID만 비워진다
		jdbc.update("DELETE FROM community_posts WHERE post_id = ?", post);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM reports WHERE target_type = 'COMMUNITY_POST' AND target_post_id IS NULL",
				Long.class)).isEqualTo(1L);
	}

	@Test
	void boardCannotChangeAndSettingsRowExists() {
		long post = jdbc.queryForObject(
				"INSERT INTO community_posts (board, author_id, title) VALUES ('DEVELOPER', ?, '글2') RETURNING post_id", Long.class, member);
		assertThatThrownBy(() -> jdbc.update("UPDATE community_posts SET board = 'USER' WHERE post_id = ?", post))
			.isInstanceOf(DataAccessException.class);
		assertThat(jdbc.queryForObject("SELECT opinions_disabled FROM community_settings WHERE settings_id = 1", Boolean.class)).isFalse();
		// 하루 5개를 넘는 집계값은 DB가 거절한다
		assertThatThrownBy(() -> jdbc.update("INSERT INTO community_post_quota (user_id, quota_date, posted_count) VALUES (?, current_date, 6)", member))
			.isInstanceOf(DataAccessException.class);
	}

	@Test
	void inquiryAttachmentsMustLiveUnderPrivatePrefix() {
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO inquiry_attachments (object_key, content_type, size_bytes) VALUES ('uploads/2026/12/x.png', 'image/png', 10)"))
			.isInstanceOf(DataAccessException.class);
		jdbc.update("INSERT INTO inquiry_attachments (object_key, content_type, size_bytes) VALUES ('private/inquiries/2026/12/x.png', 'image/png', 10)");
	}

}
