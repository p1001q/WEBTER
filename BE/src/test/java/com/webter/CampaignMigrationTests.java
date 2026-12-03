package com.webter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

// V30~V32: V25까지 적용되고 데이터가 있는 DB에 업그레이드해도 기존 데이터가 그대로이고 새 제약이 동작하는지 확인한다.
class CampaignMigrationTests {

	static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static JdbcTemplate jdbc;

	static UUID owner = UUID.randomUUID();

	static Long service;

	static Long collection;

	@BeforeAll
	static void upgradeWithExistingData() {
		postgres.start();
		DriverManagerDataSource dataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(),
				postgres.getPassword());
		jdbc = new JdbcTemplate(dataSource);
		flyway(dataSource, "25").migrate();
		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'cmig_owner', '제작자')", owner);
		Long policy = jdbc.queryForObject(
				"SELECT policy_document_id FROM policy_documents WHERE document_type = 'SERVICE_REGISTRATION' LIMIT 1", Long.class);
		service = jdbc.queryForObject("""
				INSERT INTO services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registration_policy_id, registration_agreed_at, device_codes)
				VALUES (?, '기존 서비스', '소개', 'https://cmig.example.com', 'https://cmig.example.com', 'TOY', 'FREE',
				  ?, now(), '["PC"]') RETURNING service_id""", Long.class, owner, policy);
		collection = jdbc.queryForObject("""
				INSERT INTO collections (owner_user_id, title, summary, visibility, moderation_status, created_by)
				VALUES (?, '모음', '요약', 'PUBLIC', 'NORMAL', ?) RETURNING collection_id""", Long.class, owner, owner);
		jdbc.update("INSERT INTO service_events (service_id, actor_key, event_type) VALUES (?, 'ip:x', 'VIEW')", service);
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
	void existingDataIsKeptAndNewTablesAreEmpty() {
		assertThat(count("SELECT count(*) FROM services")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM collections")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM service_events WHERE is_counted")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM flyway_schema_history WHERE success AND version IN ('30', '31', '32')")).isEqualTo(3);
		assertThat(count("SELECT count(*) FROM campaign_daily")).isZero();
	}

	@Test
	void constraintsRejectInvalidRowsAndCascadeKeepsIntegrity() {
		String insert = "INSERT INTO campaigns (owner_user_id, service_id, collection_id, name, channel) VALUES (?, ?, ?, ?, ?)";
		// 자산은 정확히 하나, 이름 50자, 정해진 채널만
		assertThatThrownBy(() -> jdbc.update(insert, owner, service, collection, "둘 다", "SNS")).isInstanceOf(Exception.class);
		assertThatThrownBy(() -> jdbc.update(insert, owner, null, null, "없음", "SNS")).isInstanceOf(Exception.class);
		assertThatThrownBy(() -> jdbc.update(insert, owner, service, null, "가".repeat(51), "SNS")).isInstanceOf(Exception.class);
		assertThatThrownBy(() -> jdbc.update(insert, owner, service, null, "x", "TIKTOK")).isInstanceOf(Exception.class);
		jdbc.update(insert, owner, service, null, "정상", "SNS");
		Long id = jdbc.queryForObject("SELECT campaign_id FROM campaigns WHERE name = '정상'", Long.class);
		jdbc.update("INSERT INTO short_links (code, kind, campaign_id) VALUES ('abcdefghjk', 'CAMPAIGN_QR', ?)", id);
		// 같은 캠페인의 같은 종류, 같은 코드, 외부 주소 형태의 코드, 캠페인 링크에 직접 대상 지정은 거절
		assertThatThrownBy(() -> jdbc.update("INSERT INTO short_links (code, kind, campaign_id) VALUES ('bcdefghjkm', 'CAMPAIGN_QR', ?)", id))
			.isInstanceOf(Exception.class);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO short_links (code, kind, campaign_id) VALUES ('abcdefghjk', 'CAMPAIGN_LINK', ?)", id))
			.isInstanceOf(Exception.class);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO short_links (code, kind, campaign_id) VALUES ('http://evil', 'CAMPAIGN_LINK', ?)", id))
			.isInstanceOf(Exception.class);
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO short_links (code, kind, campaign_id, target_type, target_id) VALUES ('cdefghjkmn', 'CAMPAIGN_LINK', ?, 'SERVICE', '1')", id))
			.isInstanceOf(Exception.class);
		// 만료일은 QR 코드에만
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO short_links (code, kind, campaign_id, expires_at) VALUES ('defghjkmnp', 'CAMPAIGN_LINK', ?, now())", id))
			.isInstanceOf(Exception.class);
		// 기본 단축 링크는 대상당 하나
		jdbc.update("INSERT INTO short_links (code, kind, target_type, target_id) VALUES ('efghjkmnpq', 'DEFAULT', 'SERVICE', ?)", "" + service);
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO short_links (code, kind, target_type, target_id) VALUES ('fghjkmnpqr', 'DEFAULT', 'SERVICE', ?)", "" + service))
			.isInstanceOf(Exception.class);
		// 서비스가 삭제되면 그 캠페인·캠페인 주소가 함께 사라진다(기본 단축 링크 행은 해석 시점에 비공개·삭제로 막힌다)
		Long policy = jdbc.queryForObject(
				"SELECT policy_document_id FROM policy_documents WHERE document_type = 'SERVICE_REGISTRATION' LIMIT 1", Long.class);
		Long doomed = jdbc.queryForObject("""
				INSERT INTO services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registration_policy_id, registration_agreed_at, device_codes)
				VALUES (?, '삭제될 서비스', '소개', 'https://cmig2.example.com', 'https://cmig2.example.com', 'TOY', 'FREE',
				  ?, now(), '["PC"]') RETURNING service_id""", Long.class, owner, policy);
		jdbc.update(insert, owner, doomed, null, "삭제 시험", "SNS");
		Long doomedCampaign = jdbc.queryForObject("SELECT campaign_id FROM campaigns WHERE service_id = ?", Long.class, doomed);
		jdbc.update("INSERT INTO short_links (code, kind, campaign_id) VALUES ('ghjkmnpqrs', 'CAMPAIGN_LINK', ?)", doomedCampaign);
		jdbc.update("DELETE FROM services WHERE service_id = ?", doomed);
		assertThat(count("SELECT count(*) FROM campaigns WHERE campaign_id = ?", doomedCampaign)).isZero();
		assertThat(count("SELECT count(*) FROM short_links WHERE campaign_id = ?", doomedCampaign)).isZero();
		assertThat(count("SELECT count(*) FROM campaigns WHERE service_id = ?", service)).isEqualTo(1);
	}

}
