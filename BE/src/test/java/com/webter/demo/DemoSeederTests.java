package com.webter.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

import com.webter.IntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 선택 실행 시드가 새 스키마(팀·컬렉션)에서 끝까지 실행되고, 다시 실행해도 중복되지 않는지 확인한다.
// 시드는 업무 데이터를 지우고 커밋하므로 테스트가 끝나면 다시 정리한다.
class DemoSeederTests extends IntegrationTest {

	@Autowired
	DemoSeeder seeder;

	@Autowired
	JdbcTemplate jdbc;

	@MockitoBean
	DemoImages images;

	@Autowired
	org.springframework.transaction.support.TransactionTemplate tx;

	@AfterEach
	void cleanUp() {
		tx.executeWithoutResult(status -> {
		jdbc.queryForObject("select set_config('webter.audit_maintenance', 'on', true)", String.class);
		for (String sql : List.of("DELETE FROM notifications", "DELETE FROM reports", "DELETE FROM moderation_actions",
				"DELETE FROM collections", "DELETE FROM services", "DELETE FROM teams", "DELETE FROM tags",
				"DELETE FROM service_registration_drafts", "DELETE FROM daily_usage", "DELETE FROM image_upload_usage", "DELETE FROM users")) {
			jdbc.update(sql);
		}
		});
	}

	private void stubImages() {
		when(images.upload(anySet())).thenAnswer(inv -> {
			Map<String, DemoImages.Uploaded> result = new HashMap<>();
			for (Object name : (Set<?>) inv.getArgument(0)) {
				result.put(name.toString(), new DemoImages.Uploaded(DemoImages.KEY_PREFIX + name, "https://img.example.test/" + name, 10));
			}
			return result;
		});
	}

	private void owner() {
		jdbc.update("INSERT INTO users (user_id, username, nickname, email, role) VALUES (?, 'seed_owner', '운영진', 'seed-owner@example.test', 'ADMIN')",
				UUID.randomUUID());
	}

	private int count(String table) {
		return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
	}

	@Test
	void seedCreatesTeamsCollectionsAndSurvivesARerun() {
		stubImages();
		owner();
		var summary = seeder.run("seed-owner@example.test", DemoContent.plan());
		assertThat(summary).containsKeys("teams", "collections", "collection_items");
		int teams = count("teams");
		int collections = count("collections");
		assertThat(teams).isEqualTo(4);
		assertThat(collections).isGreaterThanOrEqualTo(5);
		assertThat(count("team_members")).isGreaterThan(teams);
		assertThat(count("collection_likes")).isPositive();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM services WHERE team_id IS NOT NULL", Integer.class)).isPositive();
		// 탈퇴한 마지막 소유자의 팀은 다른 팀원이 소유자로 남는다
		assertThat(jdbc.queryForObject("SELECT count(*) FROM teams t WHERE NOT EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = t.team_id AND m.role = 'OWNER')",
				Integer.class)).isZero();
		// 초대 알림은 팀을 가리킨다
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE notification_type = 'TEAM_INVITATION' AND target_team_id IS NULL",
				Integer.class)).isZero();

		seeder.run("seed-owner@example.test", DemoContent.plan());
		assertThat(count("teams")).isEqualTo(teams);
		assertThat(count("collections")).isEqualTo(collections);
	}

}
