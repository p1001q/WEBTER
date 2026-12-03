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

// V19·V20: 기존 데이터가 있는 DB(V18)에 적용해도 저장·컬렉션·좋아요 데이터가 그대로이고, 폴더·컬렉션 저장 제약이 동작하는지 확인한다.
class SavedFoldersMigrationTests {

	static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static JdbcTemplate jdbc;

	static UUID maker = UUID.randomUUID();

	static UUID fan = UUID.randomUUID();

	static long service;

	static long collection;

	@BeforeAll
	static void migrateWithExistingData() {
		postgres.start();
		DriverManagerDataSource dataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(),
				postgres.getPassword());
		jdbc = new JdbcTemplate(dataSource);
		flyway(dataSource, "18").migrate();

		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'mig_maker', '제작자')", maker);
		jdbc.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'mig_fan', '팬')", fan);
		Long policy = jdbc.queryForObject(
				"SELECT policy_document_id FROM policy_documents WHERE document_type = 'SERVICE_REGISTRATION'", Long.class);
		service = jdbc.queryForObject("""
				INSERT INTO services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registration_policy_id, registration_agreed_at, device_codes)
				VALUES (?, '기존 서비스', '소개', 'https://mig.example.com', 'https://mig.example.com', 'TOY', 'FREE',
				  ?, now(), '["PC"]') RETURNING service_id""", Long.class, maker, policy);
		jdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type) VALUES (?, ?, 'SAVE')", fan, service);
		collection = jdbc.queryForObject(
				"INSERT INTO collections (owner_user_id, title, summary) VALUES (?, '기존 모음', '요약') RETURNING collection_id",
				Long.class, maker);
		jdbc.update("INSERT INTO collection_likes (collection_id, user_id) VALUES (?, ?)", collection, fan);

		flyway(dataSource, "20").migrate();
	}

	@AfterAll
	static void stop() {
		postgres.stop();
	}

	private static Flyway flyway(DriverManagerDataSource dataSource, String target) {
		return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target(target).load();
	}

	@Test
	void keepsExistingDataAndStartsWithNoFoldersOrCollectionSaves() {
		assertThat(jdbc.queryForObject("SELECT count(*) FROM service_reactions WHERE reaction_type = 'SAVE'", Long.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM collections", Long.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM collection_likes", Long.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM saved_folders", Long.class)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM collection_saves", Long.class)).isZero();
	}

	@Test
	void folderConstraintsAndCascades() {
		long a = jdbc.queryForObject("INSERT INTO saved_folders (user_id, name) VALUES (?, '폴더') RETURNING folder_id", Long.class, fan);
		long child = jdbc.queryForObject(
				"INSERT INTO saved_folders (user_id, parent_id, name, depth) VALUES (?, ?, '하위', 2) RETURNING folder_id", Long.class, fan, a);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO saved_folders (user_id, name) VALUES (?, '폴더')", fan))
			.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO saved_folders (user_id, name, depth) VALUES (?, 'x', 4)", fan))
			.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO saved_folders (user_id, name) VALUES (?, ?)", fan, "가".repeat(31)))
			.isInstanceOf(DataIntegrityViolationException.class);
		// 다른 회원의 폴더 아래로는 둘 수 없다
		assertThatThrownBy(() -> jdbc.update("INSERT INTO saved_folders (user_id, parent_id, name, depth) VALUES (?, ?, 'z', 2)", maker, a))
			.isInstanceOf(DataIntegrityViolationException.class);

		jdbc.update("INSERT INTO saved_folder_items (folder_id, service_id, user_id) VALUES (?, ?, ?)", a, service, fan);
		jdbc.update("INSERT INTO saved_folder_items (folder_id, service_id, user_id) VALUES (?, ?, ?)", child, service, fan);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO saved_folder_items (folder_id, service_id, user_id) VALUES (?, ?, ?)", a, service, fan))
			.isInstanceOf(DataIntegrityViolationException.class);
		// 저장하지 않은 서비스·남의 저장으로는 분류할 수 없다
		assertThatThrownBy(() -> jdbc.update("INSERT INTO saved_folder_items (folder_id, service_id, user_id) VALUES (?, ?, ?)", a, service, maker))
			.isInstanceOf(DataIntegrityViolationException.class);

		// 저장 관계가 사라지면 모든 폴더 연결이 함께 사라지고, 폴더를 지우면 하위와 연결이 사라진다
		jdbc.update("DELETE FROM service_reactions WHERE user_id = ? AND service_id = ? AND reaction_type = 'SAVE'", fan, service);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM saved_folder_items", Long.class)).isZero();
		jdbc.update("DELETE FROM saved_folders WHERE folder_id = ?", a);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM saved_folders", Long.class)).isZero();
		jdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type) VALUES (?, ?, 'SAVE')", fan, service);
	}

	@Test
	void collectionSavesAreUniquePerUserAndCascadeWithCollection() {
		jdbc.update("INSERT INTO collection_saves (collection_id, user_id) VALUES (?, ?)", collection, fan);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO collection_saves (collection_id, user_id) VALUES (?, ?)", collection, fan))
			.isInstanceOf(DataIntegrityViolationException.class);
		long other = jdbc.queryForObject(
				"INSERT INTO collections (owner_user_id, title, summary) VALUES (?, '삭제용', '요약') RETURNING collection_id", Long.class, maker);
		jdbc.update("INSERT INTO collection_saves (collection_id, user_id) VALUES (?, ?)", other, fan);
		jdbc.update("DELETE FROM collections WHERE collection_id = ?", other);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM collection_saves WHERE collection_id = ?", Long.class, other)).isZero();
		jdbc.update("DELETE FROM collection_saves WHERE collection_id = ?", collection);
	}

}
