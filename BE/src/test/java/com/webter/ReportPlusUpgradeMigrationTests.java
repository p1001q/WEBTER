package com.webter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * V35(출시 당시 집계 스냅샷)·V36(유입 출처 CHECK) 업그레이드와 이후 V37(개발 일지 공개 여부)·V38(소통터 글 등록 간격)까지의 최신 도달 시험. P0 마지막(V18)과 P1 마지막(V34) 상태에서 데이터를 넣고 최신까지 올려
 * 기존 행이 그대로이고, 기존 발송 기록에는 스냅샷이 만들어지지 않으며, 새 제약은 새 행에만 적용되는지 확인한다.
 */
class ReportPlusUpgradeMigrationTests {

	static PostgreSQLContainer fromV34 = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static PostgreSQLContainer fromV18 = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static DriverManagerDataSource v34Source;

	static DriverManagerDataSource v18Source;

	static JdbcTemplate v34;

	static JdbcTemplate v18;

	static UUID maker = UUID.randomUUID();

	static long post;

	static long service;

	static Flyway flyway(DriverManagerDataSource ds, String target) {
		var config = Flyway.configure().dataSource(ds).locations("classpath:db/migration");
		if (target != null) {
			config.target(target);
		}
		return config.load();
	}

	static long serviceFor(JdbcTemplate jdbc, UUID owner, String host) {
		Long policy = jdbc.queryForObject("SELECT policy_document_id FROM policy_documents WHERE document_type = 'SERVICE_REGISTRATION'",
				Long.class);
		return jdbc.queryForObject("""
				INSERT INTO services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registration_policy_id, registration_agreed_at, device_codes)
				VALUES (?, '기존 서비스', '소개', ?, ?, 'TOY', 'FREE', ?, now(), '["PC"]') RETURNING service_id""", Long.class, owner,
				"https://" + host, "https://" + host, policy);
	}

	@BeforeAll
	static void migrate() {
		fromV34.start();
		fromV18.start();
		v34Source = new DriverManagerDataSource(fromV34.getJdbcUrl(), fromV34.getUsername(), fromV34.getPassword());
		v34 = new JdbcTemplate(v34Source);
		flyway(v34Source, "34").migrate();
		v34.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'rp_maker', '제작자')", maker);
		service = serviceFor(v34, maker, "rp.example.com");
		post = v34.queryForObject("""
				INSERT INTO community_posts (board, author_id, title) VALUES ('DEVELOPER', ?, '기존 출시 글') RETURNING post_id""", Long.class,
				maker);
		v34.update("INSERT INTO community_launches (post_id, service_id, message, recipient_count, sent_by) VALUES (?, ?, '출시', 3, ?)",
				post, service, maker);
		// 이미 쌓인 분석 원본(허용 목록 밖 값 포함)은 검사하지 않고 그대로 둔다
		v34.update("""
				INSERT INTO analytics_events (event_id, event_type, target_type, target_id, occurred_at, session_id, entry_source, previous_source)
				VALUES (?, 'collection_viewed', 'COLLECTION', '1', now(), ?, 'legacy-source', 'direct')""", UUID.randomUUID(),
				UUID.randomUUID().toString());
		flyway(v34Source, null).migrate();

		v18Source = new DriverManagerDataSource(fromV18.getJdbcUrl(), fromV18.getUsername(), fromV18.getPassword());
		v18 = new JdbcTemplate(v18Source);
		flyway(v18Source, "18").migrate();
		v18.update("INSERT INTO users (user_id, username, nickname) VALUES (?, 'rp_old', '기존')", maker);
		serviceFor(v18, maker, "old.example.com");
		flyway(v18Source, null).migrate();
	}

	@AfterAll
	static void stop() {
		fromV34.stop();
		fromV18.stop();
	}

	/** 클래스패스에 있는 가장 높은 마이그레이션 버전(새 마이그레이션이 늘어도 이 시험을 고치지 않게 한다). */
	static org.flywaydb.core.api.MigrationVersion latest(org.flywaydb.core.Flyway flyway) {
		return java.util.Arrays.stream(flyway.info().all())
			.map(org.flywaydb.core.api.MigrationInfo::getVersion)
			.filter(java.util.Objects::nonNull)
			.max(java.util.Comparator.naturalOrder())
			.orElseThrow();
	}

	static long count(JdbcTemplate jdbc, String sql) {
		return jdbc.queryForObject(sql, Long.class);
	}

	@Test
	void upgradeFromV34KeepsLaunchRecordsWithoutInventingSnapshots() {
		var flyway = flyway(v34Source, null);
		assertThat(flyway.info().current().getVersion()).isEqualTo(latest(flyway));
		flyway.validate();
		assertThat(count(v34, "SELECT count(*) FROM community_launches WHERE post_id = " + post)).isEqualTo(1);
		assertThat(v34.queryForObject("SELECT recipient_count FROM community_launches WHERE post_id = " + post, Integer.class)).isEqualTo(3);
		// 과거 발송 기록에는 당시 집계가 없으므로 스냅샷을 만들지 않는다(복원 불가)
		assertThat(count(v34, "SELECT count(*) FROM community_launch_snapshots")).isZero();
		assertThat(count(v34, "SELECT count(*) FROM analytics_events WHERE entry_source = 'legacy-source'")).isEqualTo(1);
		assertThat(flyway.migrate().migrationsExecuted).isZero();
	}

	@Test
	void snapshotTableEnforcesOnePerLaunchConsistentTotalsAndCascades() {
		String insert = "INSERT INTO community_launch_snapshots (post_id, voter_count, yes_count, conditional_count, no_count, subscriber_count, opinion_count) VALUES (?, ?, ?, ?, ?, ?, ?)";
		long mine = v34.queryForObject("INSERT INTO community_posts (board, author_id, title) VALUES ('DEVELOPER', ?, '스냅샷 글') RETURNING post_id",
				Long.class, maker);
		v34.update("INSERT INTO community_launches (post_id, service_id, recipient_count, sent_by) VALUES (?, ?, 0, ?)", mine, service, maker);
		v34.update(insert, mine, 3, 1, 1, 1, 2, 4);
		assertThatThrownBy(() -> v34.update(insert, mine, 3, 1, 1, 1, 2, 4)).hasMessageContaining("community_launch_snapshots_pkey");
		long other = v34.queryForObject("INSERT INTO community_posts (board, author_id, title) VALUES ('DEVELOPER', ?, '다른 글') RETURNING post_id",
				Long.class, maker);
		v34.update("INSERT INTO community_launches (post_id, service_id, recipient_count, sent_by) VALUES (?, ?, 0, ?)", other, service, maker);
		assertThatThrownBy(() -> v34.update(insert, other, 5, 1, 1, 1, 0, 0)).hasMessageContaining("ck_community_launch_snapshots_votes");
		// 발송 기록이 없는 글에는 스냅샷을 만들 수 없다
		long none = v34.queryForObject("INSERT INTO community_posts (board, author_id, title) VALUES ('DEVELOPER', ?, '미발송') RETURNING post_id",
				Long.class, maker);
		assertThatThrownBy(() -> v34.update(insert, none, 0, 0, 0, 0, 0, 0)).hasMessageContaining("foreign key");
		v34.update("DELETE FROM community_launches WHERE post_id IN (?, ?)", mine, other);
		assertThat(count(v34, "SELECT count(*) FROM community_launch_snapshots")).isZero();
		v34.update("DELETE FROM community_posts WHERE post_id IN (?, ?, ?)", mine, other, none);
	}

	@Test
	void sourceCheckAppliesToNewRowsOnlyAndAcceptsAllClassifiedSources() {
		for (String source : List.of("google", "naver", "bing", "daum", "duckduckgo", "chatgpt", "perplexity", "gemini", "claude", "copilot",
				"instagram", "youtube", "x", "messenger", "external", "direct", "home", "saved")) {
			v34.update("""
					INSERT INTO analytics_events (event_id, event_type, target_type, target_id, occurred_at, session_id, entry_source, previous_source)
					VALUES (?, 'collection_viewed', 'COLLECTION', '1', now(), ?, ?, ?)""", UUID.randomUUID(),
					UUID.randomUUID().toString(), source, source);
		}
		assertThatThrownBy(() -> v34.update("""
				INSERT INTO analytics_events (event_id, event_type, target_type, target_id, occurred_at, session_id, entry_source, previous_source)
				VALUES (?, 'collection_viewed', 'COLLECTION', '1', now(), ?, 'chatgpt.com/?q=secret', 'direct')""",
				UUID.randomUUID(), UUID.randomUUID().toString())).hasMessageContaining("ck_analytics_events_entry_source");
		assertThatThrownBy(() -> v34.update("""
				INSERT INTO analytics_events (event_id, event_type, target_type, target_id, occurred_at, session_id, entry_source, previous_source)
				VALUES (?, 'collection_viewed', 'COLLECTION', '1', now(), ?, 'direct', 'bogus')""", UUID.randomUUID(),
				UUID.randomUUID().toString())).hasMessageContaining("ck_analytics_events_previous_source");
	}

	@Test
	void upgradeFromP0KeepsDataAndReachesLatest() {
		var flyway = flyway(v18Source, null);
		assertThat(flyway.info().current().getVersion()).isEqualTo(latest(flyway));
		flyway.validate();
		assertThat(count(v18, "SELECT count(*) FROM users")).isEqualTo(1);
		assertThat(count(v18, "SELECT count(*) FROM services")).isEqualTo(1);
		assertThat(count(v18, "SELECT count(*) FROM community_launch_snapshots")).isZero();
		assertThat(count(v18, "SELECT count(*) FROM information_schema.tables WHERE table_name = 'community_launch_snapshots'")).isEqualTo(1);
		assertThat(count(v18, "SELECT count(*) FROM pg_constraint WHERE conname IN ('ck_analytics_events_entry_source','ck_analytics_events_previous_source')"))
			.isEqualTo(2);
		assertThat(flyway.migrate().migrationsExecuted).isZero();
	}

}
