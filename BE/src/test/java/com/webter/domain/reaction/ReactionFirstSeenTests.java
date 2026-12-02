package com.webter.domain.reaction;

import static org.assertj.core.api.Assertions.assertThat;

import com.webter.DomainFixtureTest;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 저장·추천을 취소했다가 다시 해도 점수 반영 시각은 최초 등록 시각을 유지한다(DATA-034).
class ReactionFirstSeenTests extends DomainFixtureTest {

	@Autowired
	JdbcTemplate jdbc;

	static final Timestamp FIRST = Timestamp.from(Instant.parse("2026-01-01T00:00:00Z"));

	@Test
	void saveKeepsFirstRegistrationTimeAfterCancelAndResave() {
		var owner = createUser("fs_owner1");
		var fan = createUser("fs_fan1");
		long sid = createService(owner, "https://example.com/fs1").getId();
		flushAndClear();
		jdbc.update("insert into service_reactions (user_id, service_id, reaction_type, created_at) values (?, ?, 'SAVE', ?)",
				fan.getId(), sid, FIRST);
		jdbc.update("delete from service_reactions where user_id = ? and service_id = ? and reaction_type = 'SAVE'", fan.getId(), sid);
		jdbc.update("insert into service_reactions (user_id, service_id, reaction_type) values (?, ?, 'SAVE')", fan.getId(), sid);
		assertThat(jdbc.queryForObject(
				"select created_at from service_reactions where user_id = ? and service_id = ? and reaction_type = 'SAVE'",
				Timestamp.class, fan.getId(), sid)).isEqualTo(FIRST);
	}

	@Test
	void recommendKeepsFirstRegistrationTimeAfterChangingAndRestoringRating() {
		var owner = createUser("fs_owner2");
		var fan = createUser("fs_fan2");
		long sid = createService(owner, "https://example.com/fs2").getId();
		flushAndClear();
		jdbc.update("""
				insert into reviews (service_id, author_id, author_kind, rating, content, recommended_at)
				values (?, ?, 'MEMBER', 'RECOMMEND', '', ?)""", sid, fan.getId(), FIRST);
		jdbc.update("update reviews set rating = 'NOT_RECOMMEND', recommended_at = null where service_id = ? and author_id = ?", sid, fan.getId());
		jdbc.update("update reviews set rating = 'RECOMMEND', recommended_at = now() where service_id = ? and author_id = ?", sid, fan.getId());
		assertThat(jdbc.queryForObject("select recommended_at from reviews where service_id = ? and author_id = ?", Timestamp.class,
				sid, fan.getId())).isEqualTo(FIRST);
	}

	@Test
	void firstSaveIsRecorded() {
		var owner = createUser("fs_owner3");
		var fan = createUser("fs_fan3");
		long sid = createService(owner, "https://example.com/fs3").getId();
		flushAndClear();
		jdbc.update("insert into service_reactions (user_id, service_id, reaction_type) values (?, ?, 'SAVE')", fan.getId(), sid);
		assertThat(jdbc.queryForObject("select count(*) from reaction_first_seen where user_id = ? and kind = 'SAVE'", Long.class,
				fan.getId())).isEqualTo(1);
	}

}
