package com.webter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 마이그레이션 영구 시험. (1) 빈 DB에 처음부터 최신까지 설치, (2) P0 마지막 단계(V18)에서 데이터를 넣은 DB를 최신까지 올릴 때
 * 기존 데이터가 그대로이고 P1 신규 구조는 빈 상태로 시작하는지 확인한다. 두 경우 모두 Flyway 검증을 통과해야 하고 다시 실행해도 변화가 없다.
 */
class P1UpgradeMigrationTests {

	static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

	static final List<String> P1_TABLES = List.of("saved_folders", "saved_folder_items", "collection_saves", "notification_preferences",
			"service_event_contexts", "analytics_consent_log", "analytics_period_uv", "analytics_coverage_days", "service_event_daily",
			"service_event_archive", "user_follows", "redeploy_requests", "community_posts", "community_opinions", "community_votes",
			"community_launches", "reaction_events", "campaigns", "short_links", "inquiries", "inquiry_attachments", "report_reviews",
			"notices", "campaign_daily", "campaign_admin_actions", "community_launch_snapshots");

	static PostgreSQLContainer upgraded = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static PostgreSQLContainer fresh = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static JdbcTemplate upgradedJdbc;

	static JdbcTemplate freshJdbc;

	static DriverManagerDataSource upgradedSource;

	static DriverManagerDataSource freshSource;

	static UUID admin = UUID.randomUUID();

	static UUID maker = UUID.randomUUID();

	static UUID fan = UUID.randomUUID();

	static long service;

	static long team;

	static long collection;

	static String latest;

	@BeforeAll
	static void migrate() throws Exception {
		latest = latestVersion();
		upgraded.start();
		fresh.start();

		upgradedSource = new DriverManagerDataSource(upgraded.getJdbcUrl(), upgraded.getUsername(), upgraded.getPassword());
		upgradedJdbc = new JdbcTemplate(upgradedSource);
		flyway(upgradedSource, "18").migrate();
		upgradedJdbc.update("INSERT INTO users (user_id, username, nickname, role) VALUES (?, 'up_admin', '운영진', 'ADMIN')", admin);
		upgradedJdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'up_maker', '제작자')", maker);
		upgradedJdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'up_fan', '팬')", fan);
		Long policy = upgradedJdbc.queryForObject(
				"SELECT policy_document_id FROM policy_documents WHERE document_type = 'SERVICE_REGISTRATION'", Long.class);
		service = upgradedJdbc.queryForObject("""
				INSERT INTO services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registration_policy_id, registration_agreed_at, device_codes)
				VALUES (?, '기존 서비스', '소개', 'https://up.example.com', 'https://up.example.com', 'TOY', 'FREE',
				  ?, now(), '["PC"]') RETURNING service_id""", Long.class, maker, policy);
		upgradedJdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type) VALUES (?, ?, 'LIKE')", fan, service);
		upgradedJdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type) VALUES (?, ?, 'SAVE')", fan, service);
		team = upgradedJdbc.queryForObject("INSERT INTO teams (public_id, name) VALUES ('up_team', '기존 팀') RETURNING team_id",
				Long.class);
		upgradedJdbc.update("INSERT INTO team_members (team_id, user_id, role) VALUES (?, ?, 'OWNER')", team, maker);
		collection = upgradedJdbc.queryForObject(
				"INSERT INTO collections (owner_user_id, title, summary) VALUES (?, '기존 모음', '요약') RETURNING collection_id",
				Long.class, maker);
		upgradedJdbc.update("INSERT INTO collection_likes (collection_id, user_id) VALUES (?, ?)", collection, fan);
		upgradedJdbc.update("INSERT INTO notifications (recipient_id, notification_type, target_service_id) VALUES (?, 'REVIEW_CREATED', ?)",
				maker, service);
		flyway(upgradedSource, null).migrate();

		freshSource = new DriverManagerDataSource(fresh.getJdbcUrl(), fresh.getUsername(), fresh.getPassword());
		freshJdbc = new JdbcTemplate(freshSource);
		flyway(freshSource, null).migrate();
	}

	@AfterAll
	static void stop() {
		upgraded.stop();
		fresh.stop();
	}

	static Flyway flyway(DriverManagerDataSource dataSource, String target) {
		var config = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration");
		if (target != null) {
			config.target(target);
		}
		return config.load();
	}

	static String latestVersion() throws Exception {
		Pattern name = Pattern.compile("^V(\\d+)__.*\\.sql$");
		try (Stream<Path> files = Files.list(MIGRATIONS)) {
			return files.map(p -> name.matcher(p.getFileName().toString()))
				.filter(Matcher::matches)
				.map(m -> Integer.parseInt(m.group(1)))
				.max(Comparator.naturalOrder())
				.orElseThrow()
				.toString();
		}
	}

	static long count(JdbcTemplate jdbc, String sql) {
		return jdbc.queryForObject(sql, Long.class);
	}

	@Test
	void freshInstallReachesLatestVersionWithAllP1StructuresAndSeedData() {
		var flyway = flyway(freshSource, null);
		assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo(latest);
		assertThat(flyway.info().pending()).isEmpty();
		flyway.validate();
		for (String table : P1_TABLES) {
			assertThat(count(freshJdbc, "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' AND table_name = '"
					+ table + "'")).as(table).isEqualTo(1);
		}
		// 시드 데이터(카테고리·정책 문서)는 설치 직후부터 있고, 사용자 데이터는 없다
		assertThat(count(freshJdbc, "SELECT count(*) FROM categories")).isGreaterThanOrEqualTo(6);
		assertThat(count(freshJdbc, "SELECT count(*) FROM policy_documents")).isPositive();
		assertThat(count(freshJdbc, "SELECT count(*) FROM users")).isZero();
		// 다시 실행해도 아무 것도 적용하지 않는다
		assertThat(flyway.migrate().migrationsExecuted).isZero();
	}

	@Test
	void upgradeFromP0KeepsEveryExistingRowAndStartsP1StructuresEmpty() {
		var flyway = flyway(upgradedSource, null);
		assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo(latest);
		flyway.validate();
		assertThat(count(upgradedJdbc, "SELECT count(*) FROM users")).isEqualTo(3);
		assertThat(upgradedJdbc.queryForObject("SELECT role FROM users WHERE user_id = '" + admin + "'", String.class))
			.isEqualTo("ADMIN");
		assertThat(count(upgradedJdbc, "SELECT count(*) FROM services WHERE service_id = " + service)).isEqualTo(1);
		assertThat(count(upgradedJdbc, "SELECT count(*) FROM service_reactions")).isEqualTo(2);
		assertThat(count(upgradedJdbc, "SELECT count(*) FROM teams WHERE team_id = " + team)).isEqualTo(1);
		assertThat(count(upgradedJdbc, "SELECT count(*) FROM team_members WHERE team_id = " + team)).isEqualTo(1);
		assertThat(count(upgradedJdbc, "SELECT count(*) FROM collections WHERE collection_id = " + collection)).isEqualTo(1);
		assertThat(count(upgradedJdbc, "SELECT count(*) FROM collection_likes")).isEqualTo(1);
		assertThat(count(upgradedJdbc, "SELECT count(*) FROM notifications")).isEqualTo(1);
		for (String table : List.of("saved_folders", "collection_saves", "user_follows", "community_posts", "campaigns", "short_links",
				"inquiries", "notices", "notification_preferences")) {
			assertThat(count(upgradedJdbc, "SELECT count(*) FROM " + table)).as(table + "은 비어 있는 채로 시작").isZero();
		}
		for (String table : P1_TABLES) {
			assertThat(count(upgradedJdbc, "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' AND table_name = '"
					+ table + "'")).as(table).isEqualTo(1);
		}
		assertThat(flyway.migrate().migrationsExecuted).isZero();
	}

}
