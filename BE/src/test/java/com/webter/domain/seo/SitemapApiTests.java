package com.webter.domain.seo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import com.webter.domain.webservice.entity.WebService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** 사이트맵 공개 경량 목록: 비로그인 접근, 공개 상태 필터(운영 중지 포함), 실제 수정 시각, 커서 순회. 각 테스트는 롤백된다. */
class SitemapApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	final ObjectMapper json = new ObjectMapper();

	JsonNode call(String path) throws Exception {
		String body = mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return json.readTree(body).get("data");
	}

	/** 커서를 끝까지 따라가며 모든 항목을 모은다. */
	List<JsonNode> walk(String kind, int size) throws Exception {
		List<JsonNode> all = new ArrayList<>();
		String after = null;
		for (int guard = 0; guard < 1000; guard++) {
			JsonNode page = call("/api/seo/sitemap/" + kind + "?size=" + size + (after == null ? "" : "&after=" + after));
			page.get("items").forEach(all::add);
			if (page.get("nextCursor").isNull()) {
				return all;
			}
			after = page.get("nextCursor").asText();
		}
		throw new AssertionError("커서가 끝나지 않는다");
	}

	List<String> ids(List<JsonNode> items) {
		return items.stream().map(n -> n.get("id").asText()).toList();
	}

	@Test
	void 서비스는_공개_상태만_담고_운영_중지_공개_서비스도_포함한다() throws Exception {
		User owner = createUser("seo_owner");
		WebService open = createService(owner, "https://open.example.test");
		WebService stopped = createService(owner, "https://stopped.example.test");
		WebService tempHidden = createService(owner, "https://temp.example.test");
		WebService hidden = createService(owner, "https://hidden.example.test");
		em.flush();
		jdbc.update("UPDATE services SET availability_status = 'UNAVAILABLE', unavailable_reason = '점검' WHERE service_id = ?",
				stopped.getId());
		jdbc.update("UPDATE services SET visibility_status = 'TEMP_HIDDEN' WHERE service_id = ?", tempHidden.getId());
		jdbc.update("UPDATE services SET visibility_status = 'HIDDEN' WHERE service_id = ?", hidden.getId());

		List<String> ids = ids(walk("services", 1000));
		assertThat(ids).contains(String.valueOf(open.getId()), String.valueOf(stopped.getId()))
			.doesNotContain(String.valueOf(tempHidden.getId()), String.valueOf(hidden.getId()));
	}

	@Test
	void 수정_시각은_행의_실제_수정_시각이고_생성_시각으로_채우지_않는다() throws Exception {
		User owner = createUser("seo_time");
		WebService a = createService(owner, "https://a.example.test");
		WebService b = createService(owner, "https://b.example.test");
		em.flush();
		Instant old = Instant.parse("2025-01-02T03:04:05Z");
		Instant recent = Instant.parse("2026-06-07T08:09:10Z");
		jdbc.update("UPDATE services SET updated_at = ? WHERE service_id = ?", Timestamp.from(old), a.getId());
		jdbc.update("UPDATE services SET updated_at = ? WHERE service_id = ?", Timestamp.from(recent), b.getId());

		var byId = new java.util.HashMap<String, Instant>();
		walk("services", 1000).forEach(n -> byId.put(n.get("id").asText(), Instant.parse(n.get("updatedAt").asText())));
		assertThat(byId.get(String.valueOf(a.getId()))).isEqualTo(old);
		assertThat(byId.get(String.valueOf(b.getId()))).isEqualTo(recent);
	}

	@Test
	void 모음터는_공개이고_정상인_것만_담는다() throws Exception {
		User owner = createUser("seo_col");
		long open = collection(owner, "PUBLIC", "NORMAL");
		long priv = collection(owner, "PRIVATE", "NORMAL");
		long hidden = collection(owner, "PUBLIC", "HIDDEN");
		long temp = collection(owner, "PUBLIC", "TEMP_HIDDEN");

		List<String> ids = ids(walk("collections", 1000));
		assertThat(ids).contains(String.valueOf(open))
			.doesNotContain(String.valueOf(priv), String.valueOf(hidden), String.valueOf(temp));
	}

	long collection(User owner, String visibility, String moderation) {
		em.flush();
		return jdbc.queryForObject("""
				INSERT INTO collections (owner_user_id, title, summary, visibility, moderation_status)
				VALUES (?, '모음', '소개', ?, ?) RETURNING collection_id
				""", Long.class, owner.getId(), visibility, moderation);
	}

	@Test
	void 팀과_회원은_공개이고_정지되지_않은_것만_담는다() throws Exception {
		User owner = createUser("seo_team_owner");
		long open = createTeam(owner, "seo-open");
		long hiddenTeam = createTeam(owner, "seo-hidden");
		jdbc.update("UPDATE teams SET visibility_status = 'HIDDEN' WHERE team_id = ?", hiddenTeam);
		User hiddenUser = createUser("seo_hidden_user");
		User suspended = createUser("seo_suspended");
		em.flush();
		jdbc.update("UPDATE users SET visibility_status = 'HIDDEN' WHERE user_id = ?", hiddenUser.getId());
		jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE user_id = ?", suspended.getId());

		assertThat(ids(walk("teams", 1000))).contains(String.valueOf(open)).doesNotContain(String.valueOf(hiddenTeam));
		List<String> users = ids(walk("users", 1000));
		assertThat(users).contains(owner.getId().toString())
			.doesNotContain(hiddenUser.getId().toString(), suspended.getId().toString());
	}

	@Test
	void 커서_순회는_작은_페이지로도_중복과_누락_없이_같은_결과를_준다() throws Exception {
		User owner = createUser("seo_cursor");
		List<String> created = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			created.add(String.valueOf(createService(owner, "https://c" + i + ".example.test").getId()));
		}
		em.flush();

		List<String> small = ids(walk("services", 2));
		assertThat(small).doesNotHaveDuplicates().containsAll(created);
		assertThat(small).isEqualTo(ids(walk("services", 1000)));
		assertThat(small.stream().map(Long::valueOf).toList()).isSorted();
		// 사용자 순회도 같은 방식이다
		List<String> users = ids(walk("users", 1));
		assertThat(users).doesNotHaveDuplicates().contains(owner.getId().toString());
	}

	@Test
	void 순회_중_삭제와_비공개_전환이_다음_조회에_반영된다() throws Exception {
		User owner = createUser("seo_change");
		WebService s = createService(owner, "https://change.example.test");
		em.flush();
		assertThat(ids(walk("services", 1000))).contains(String.valueOf(s.getId()));
		jdbc.update("UPDATE services SET visibility_status = 'HIDDEN' WHERE service_id = ?", s.getId());
		assertThat(ids(walk("services", 1000))).doesNotContain(String.valueOf(s.getId()));
		jdbc.update("UPDATE services SET visibility_status = 'PUBLIC' WHERE service_id = ?", s.getId());
		assertThat(ids(walk("services", 1000))).contains(String.valueOf(s.getId()));
		jdbc.update("DELETE FROM services WHERE service_id = ?", s.getId());
		assertThat(ids(walk("services", 1000))).doesNotContain(String.valueOf(s.getId()));
	}

	@Test
	void 대상_수는_공개_기준과_일치하고_응답에_개인정보가_없다() throws Exception {
		User owner = createUser("seo_count");
		createService(owner, "https://count.example.test");
		em.flush();
		JsonNode counts = call("/api/seo/sitemap/counts");
		assertThat(counts.get("services").asLong()).isEqualTo(walk("services", 1000).size());
		assertThat(counts.get("users").asLong()).isEqualTo(walk("users", 1000).size());
		assertThat(counts.get("teams").asLong()).isEqualTo(walk("teams", 1000).size());
		assertThat(counts.get("collections").asLong()).isEqualTo(walk("collections", 1000).size());
		String body = mvc.perform(get("/api/seo/sitemap/users")).andReturn().getResponse().getContentAsString();
		assertThat(body).doesNotContain("email", "nickname", "username");
	}

	@Test
	void 잘못된_종류_크기_커서는_400이다() throws Exception {
		mvc.perform(get("/api/seo/sitemap/posts")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/seo/sitemap/services?size=0")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/seo/sitemap/services?size=5001")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/seo/sitemap/services?after=abc")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/seo/sitemap/users?after=1")).andExpect(status().isBadRequest());
	}

}
