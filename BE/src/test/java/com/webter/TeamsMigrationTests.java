package com.webter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

// V14: 레거시 데이터가 있는 DB(V13)에 적용했을 때 사용자 데이터는 지우고 카테고리·약관·ADMIN은 유지하는지, 팀 구조 제약이 동작하는지 확인한다.
class TeamsMigrationTests {

	static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static JdbcTemplate jdbc;

	static UUID admin = UUID.randomUUID();

	static UUID member = UUID.randomUUID();

	@BeforeAll
	static void migrateWithLegacyData() {
		postgres.start();
		DriverManagerDataSource dataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(),
				postgres.getPassword());
		jdbc = new JdbcTemplate(dataSource);
		flyway(dataSource, "13").migrate();

		jdbc.update("INSERT INTO users (user_id, username, nickname, role) VALUES (?, 'root_admin', '운영진', 'ADMIN')", admin);
		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'regular', '일반')", member);
		for (UUID id : new UUID[] { admin, member }) {
			jdbc.update("INSERT INTO oauth_identities (user_id, provider, provider_subject) VALUES (?, 'GOOGLE', ?)", id,
					"sub-" + id);
			jdbc.update("INSERT INTO user_interests (user_id, category_id, sort_order) SELECT ?, category_id, 1 FROM categories WHERE code = 'PLAY'",
					id);
		}
		Long policy = jdbc.queryForObject(
				"SELECT policy_document_id FROM policy_documents WHERE document_type = 'SERVICE_REGISTRATION'", Long.class);
		Long service = jdbc.queryForObject("""
				INSERT INTO services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registrant_type, registration_policy_id, registration_agreed_at, device_codes)
				VALUES (?, '옛 서비스', '소개', 'https://old.example.com', 'https://old.example.com', 'TOY', 'FREE',
				  'INDIVIDUAL', ?, now(), '["PC"]') RETURNING service_id""", Long.class, member, policy);
		jdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type) VALUES (?, ?, 'LIKE')", admin, service);
		jdbc.update("INSERT INTO daily_usage (actor_key, usage_date, usage_type, user_id, used_count) VALUES ('m', current_date, 'SERVICE_REGISTRATION', ?, 1)",
				member);
		jdbc.update("INSERT INTO notifications (recipient_id, notification_type, target_service_id) VALUES (?, 'REVIEW_CREATED', ?)",
				member, service);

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

	private static int count(String sql) {
		return jdbc.queryForObject(sql, Integer.class);
	}

	@Test
	void userGeneratedDataIsWipedButAdminAndSystemDataStay() {
		assertThat(count("SELECT count(*) FROM services")).isZero();
		assertThat(count("SELECT count(*) FROM service_reactions")).isZero();
		assertThat(count("SELECT count(*) FROM notifications")).isZero();
		assertThat(count("SELECT count(*) FROM daily_usage")).isZero();
		assertThat(count("SELECT count(*) FROM users WHERE role <> 'ADMIN'")).isZero();
		assertThat(count("SELECT count(*) FROM oauth_identities WHERE user_id = '" + member + "'")).isZero();
		assertThat(count("SELECT count(*) FROM users WHERE user_id = '" + admin + "'")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM oauth_identities WHERE user_id = '" + admin + "'")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM user_interests WHERE user_id = '" + admin + "'")).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM categories WHERE is_active")).isEqualTo(6);
		assertThat(count("SELECT count(*) FROM policy_documents")).isPositive();
	}

	@Test
	void adminHandleIsRegisteredAndSharedWithTeams() {
		assertThat(count("SELECT count(*) FROM public_handles WHERE handle = 'root_admin' AND kind = 'USER'")).isEqualTo(1);
		jdbc.update("INSERT INTO teams (public_id, name) VALUES ('team_one', '팀')");
		assertThat(count("SELECT count(*) FROM public_handles WHERE handle = 'team_one' AND kind = 'TEAM'")).isEqualTo(1);
		// 회원 아이디와 같은 팀 공개 아이디는 만들 수 없다
		assertThatThrownBy(() -> jdbc.update("INSERT INTO teams (public_id, name) VALUES ('root_admin', '충돌')"))
			.isInstanceOf(DataIntegrityViolationException.class);
		// 팀 공개 아이디와 같은 회원 아이디도 만들 수 없다
		assertThatThrownBy(() -> jdbc.update("INSERT INTO users (username, nickname) VALUES ('team_one', '충돌')"))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void teamConstraintsHold() {
		assertThatThrownBy(() -> jdbc.update("INSERT INTO teams (public_id, name) VALUES ('Upper', '대문자')"))
			.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO collections (title, summary) VALUES ('소유자 없음', '요약')"))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void serviceOwnershipColumnsReplaceRegistrantType() {
		assertThat(count("SELECT count(*) FROM information_schema.columns WHERE table_name = 'services' AND column_name IN ('registrant_type', 'team_name')"))
			.isZero();
		assertThat(count("SELECT count(*) FROM information_schema.columns WHERE table_name = 'services' AND column_name = 'team_id'"))
			.isEqualTo(1);
		assertThat(count("SELECT count(*) FROM information_schema.tables WHERE table_name IN ('service_members', 'service_invitations')"))
			.isZero();
	}

}
