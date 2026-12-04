package com.webter.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

import com.webter.IntegrationTest;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 배포물에 들어 있는 시연 계획(demo/plan)으로 시드를 격리 DB(Testcontainers)에서 끝까지 실행하고 수량·정합성을 확인한다.
 * 운영·공유 DB에는 연결하지 않는다(통합 테스트 컨테이너 전용).
 */
class DemoPlanJsonSeedTests extends IntegrationTest {

	@Autowired DemoSeeder seeder;
	@Autowired JdbcTemplate jdbc;
	@MockitoBean DemoImages images;
	@Autowired org.springframework.transaction.support.TransactionTemplate tx;

	@AfterEach
	void cleanUp() {
		tx.executeWithoutResult(status -> {
			jdbc.queryForObject("select set_config('webter.audit_maintenance', 'on', true)", String.class);
			for (String sql : List.of("DELETE FROM notifications", "DELETE FROM reports", "DELETE FROM moderation_actions",
					"DELETE FROM collections", "DELETE FROM services", "DELETE FROM teams", "DELETE FROM tags",
					"DELETE FROM service_registration_drafts", "DELETE FROM daily_usage", "DELETE FROM image_upload_usage",
					"DELETE FROM users")) {
				jdbc.update(sql);
			}
		});
	}

	int count(String sql) {
		return jdbc.queryForObject(sql, Integer.class);
	}

	@Test
	void preparedPlanSeedsAndReruns() throws Exception {
		when(images.upload(anySet())).thenAnswer(inv -> {
			Map<String, DemoImages.Uploaded> result = new HashMap<>();
			for (Object name : (Set<?>) inv.getArgument(0)) {
				result.put(name.toString(), new DemoImages.Uploaded(DemoImages.KEY_PREFIX + name, "https://img.example.test/" + name, 10));
			}
			return result;
		});
		jdbc.update("INSERT INTO users (user_id, username, nickname, email, role) VALUES (?, 'seed_owner', '운영진', 'seed-owner@example.test', 'ADMIN')",
				UUID.randomUUID());
		DemoPlan plan;
		plan = DemoPlanJson.bundled();
		var summary = seeder.run("seed-owner@example.test", plan);
		Map<String, Object> stats = new LinkedHashMap<>();
		stats.put("summary", summary);
		for (String t : List.of("users", "services", "reviews", "comments", "teams", "team_members", "reports", "moderation_actions",
				"notifications", "service_events", "service_versions", "community_posts", "community_opinions", "community_votes",
				"inquiries", "notices", "collections", "user_follows", "redeploy_requests", "team_join_codes", "user_reflections", "analytics_events", "service_event_contexts", "analytics_consent_log", "campaigns", "short_links", "analytics_daily", "collection_service_clicks", "analytics_coverage_days")) {
			try {
				stats.put(t, count("SELECT count(*) FROM " + t));
			}
			catch (RuntimeException ex) {
				stats.put(t, "n/a");
			}
		}
		System.out.println("DEMO-STATS " + stats);
		var types = jdbc.queryForList("SELECT DISTINCT notification_type FROM notifications n JOIN users u ON u.user_id = n.recipient_id WHERE u.email IS NOT NULL AND u.role = 'ADMIN'", String.class);
		var missing = new java.util.ArrayList<String>();
		for (var t : com.webter.domain.notification.entity.NotificationType.values()) {
			if (!types.contains(t.name())) {
				missing.add(t.name());
			}
		}
		System.out.println("DEMO-MISSING-OWNER-TYPES " + missing);
		assertThat(missing).isEmpty();
		assertThat(count("SELECT count(*) FROM services")).isEqualTo(85);
		assertThat(count("SELECT count(*) FROM teams t WHERE NOT EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = t.team_id AND m.role = 'OWNER')")).isZero();
		int services = count("SELECT count(*) FROM services");
		seeder.run("seed-owner@example.test", plan);
		assertThat(count("SELECT count(*) FROM services")).isEqualTo(services);
	}

}
