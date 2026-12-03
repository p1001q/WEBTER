package com.webter.domain.webservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

// 탐색 API: 랜덤 발견, 유사 추천, 태그 빈도, 정확한 태그 필터. 모두 공개이고 운영 중인 서비스만 대상이다. 각 테스트는 롤백된다.
class ServiceDiscoveryApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	final JsonMapper json = JsonMapper.builder().build();

	User owner;

	int seq;

	@BeforeEach
	void setUp() {
		owner = createUser("disc_owner");
	}

	long service(String name, String category, String... tags) {
		long id = createService(owner, "https://disc" + (seq++) + ".example.test").getId();
		jdbc.update("UPDATE services SET name = ? WHERE service_id = ?", name, id);
		if (category != null) {
			categories(id, category.split(","));
		}
		int order = 1;
		for (String t : tags) {
			jdbc.update("INSERT INTO tags (name, normalized_name) VALUES (?, lower(?)) ON CONFLICT DO NOTHING", t, t);
			jdbc.update("INSERT INTO service_tags (service_id, tag_id, sort_order) SELECT ?, tag_id, ? FROM tags WHERE normalized_name = lower(?)",
					id, order++, t);
		}
		return id;
	}

	void categories(long id, String... codes) {
		int order = 1;
		for (String code : codes) {
			jdbc.update("INSERT INTO service_categories (service_id, category_id, sort_order) SELECT ?, category_id, ? FROM categories WHERE code = ?",
					id, order++, code);
		}
	}

	void hide(long id) {
		jdbc.update("UPDATE services SET visibility_status = 'HIDDEN' WHERE service_id = ?", id);
	}

	void stop(long id) {
		jdbc.update("UPDATE services SET availability_status = 'UNAVAILABLE', unavailable_reason = '점검' WHERE service_id = ?", id);
	}

	void mobile(long id) {
		jdbc.update("UPDATE services SET device_codes = '[\"PC\",\"MOBILE\"]'::jsonb WHERE service_id = ?", id);
	}

	List<String> tagNames(String query) throws Exception {
		String body = mvc.perform(get("/api/services/tags/popular" + query)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<String> out = new ArrayList<>();
		json.readTree(body).get("data").forEach(n -> out.add(n.get("name").asText() + ":" + n.get("services").asInt()));
		return out;
	}

	JsonNode random(String query) throws Exception {
		String body = mvc.perform(get("/api/services/random" + query)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return json.readTree(body).get("data");
	}

	List<String> similar(long id) throws Exception {
		String body = mvc.perform(get("/api/services/" + id + "/similar")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<String> out = new ArrayList<>();
		json.readTree(body).get("data").forEach(n -> out.add(n.get("name").asText()));
		return out;
	}

	// ---- 태그 빈도 ----

	@Test
	void popularTagsCountDistinctEligibleServicesWithTieByNameAndNoFixedFill() throws Exception {
		service("a", "PLAY", "퍼즐", "보드게임");
		service("b", "PLAY", "퍼즐", "가나다");
		service("c", "CREATIVE", "퍼즐", "음악");
		long hidden = service("d", "PLAY", "퍼즐", "숨김태그");
		long stopped = service("e", "PLAY", "퍼즐", "중지태그");
		hide(hidden);
		stop(stopped);
		flushAndClear();
		// 전체: 퍼즐 3개 서비스(비공개·중지 제외), 나머지는 1개이며 같은 수는 이름순. 고정 추천 태그로 채우지 않는다
		assertThat(tagNames("")).containsExactly("퍼즐:3", "가나다:1", "보드게임:1", "음악:1");
		// 카테고리 단위
		assertThat(tagNames("?category=PLAY")).containsExactly("퍼즐:2", "가나다:1", "보드게임:1");
		assertThat(tagNames("?category=CREATIVE")).containsExactly("음악:1", "퍼즐:1");
		// 서비스 수 하한(등록 추천은 2)
		assertThat(tagNames("?minServices=2")).containsExactly("퍼즐:3");
	}

	@Test
	void popularTagsCountAServiceOnceAcrossSelectedCategoriesAndCapAtTwenty() throws Exception {
		service("a", "PLAY,CREATIVE", "퍼즐");
		service("b", "CREATIVE", "퍼즐");
		for (int i = 0; i < 25; i++) {
			service("x" + i, "LIFE", String.format("t%02d", i));
		}
		flushAndClear();
		assertThat(tagNames("?category=PLAY,CREATIVE")).containsExactly("퍼즐:2");
		assertThat(tagNames("?category=LIFE&limit=50")).hasSize(20);
		assertThat(tagNames("?category=LIFE")).startsWith("t00:1", "t01:1");
		mvc.perform(get("/api/services/tags/popular?minServices=0")).andExpect(status().isBadRequest());
	}

	// ---- 정확한 태그 필터 ----

	@Test
	void tagFilterIsExactAndAndedWithCategoryAndDoesNotChangeTagPopulation() throws Exception {
		long a = service("a", "PLAY", "퍼즐");
		service("b", "CREATIVE", "퍼즐");
		service("c", "PLAY", "퍼즐게임");
		service("d", "PLAY", "보드");
		flushAndClear();
		// 부분 일치(퍼즐게임)는 들어오지 않고, 앞의 # 과 대소문자는 무시한다
		mvc.perform(get("/api/services").param("tag", "퍼즐")).andExpect(jsonPath("$.data.total").value(2));
		mvc.perform(get("/api/services").param("tag", "#퍼즐")).andExpect(jsonPath("$.data.total").value(2));
		mvc.perform(get("/api/services").param("tag", "퍼즐").param("category", "PLAY"))
			.andExpect(jsonPath("$.data.items[*].id", contains("" + a)));
		// 결과가 없으면 비어 있다(다른 태그로 채우지 않는다)
		mvc.perform(get("/api/services").param("tag", "없는태그")).andExpect(jsonPath("$.data.items", hasSize(0)));
		// 태그 선택 여부와 상관없이 상위 태그 집계는 같다
		assertThat(tagNames("?category=PLAY")).containsExactly("보드:1", "퍼즐:1", "퍼즐게임:1");
	}

	// ---- 랜덤 발견 ----

	@Test
	void randomPicksOnlyEligibleServicesAndHonorsCategoryAndMobile() throws Exception {
		long play = service("play", "PLAY");
		long hidden = service("hidden", "PLAY");
		long stopped = service("stopped", "PLAY");
		long tool = service("tool", "TOOLS");
		hide(hidden);
		stop(stopped);
		mobile(tool);
		flushAndClear();
		for (int i = 0; i < 15; i++) {
			String id = random("").get("service").get("id").asText();
			assertThat(id).isIn("" + play, "" + tool);
		}
		for (int i = 0; i < 5; i++) {
			assertThat(random("?category=PLAY").get("service").get("id").asText()).isEqualTo("" + play);
			assertThat(random("?mobile=true").get("service").get("id").asText()).isEqualTo("" + tool);
		}
		assertThat(random("?category=PLAY").get("candidates").asInt()).isEqualTo(1);
		// 후보가 없으면 service 는 null
		mvc.perform(get("/api/services/random").param("category", "LIFE")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.service", nullValue()))
			.andExpect(jsonPath("$.data.candidates").value(0));
	}

	@Test
	void randomExcludesRecentAndResetsWhenExhausted() throws Exception {
		long a = service("a", "PLAY");
		long b = service("b", "PLAY");
		long c = service("c", "PLAY");
		flushAndClear();
		for (int i = 0; i < 12; i++) {
			var r = random("?exclude=" + a + "," + b);
			assertThat(r.get("service").get("id").asText()).isEqualTo("" + c);
			assertThat(r.get("reset").asBoolean()).isFalse();
		}
		// 모두 제외되면 목록을 비우고 다시 뽑되, 방금 본 것(맨 앞)은 다시 뽑지 않는다
		for (int i = 0; i < 12; i++) {
			var r = random("?exclude=" + c + "," + a + "," + b);
			assertThat(r.get("reset").asBoolean()).isTrue();
			assertThat(r.get("service").get("id").asText()).isIn("" + a, "" + b);
		}
	}

	@Test
	void randomWithSingleCandidateReturnsItEvenIfRecentAndReportsOneCandidate() throws Exception {
		long only = service("only", "PLAY");
		flushAndClear();
		var r = random("?category=PLAY&exclude=" + only);
		assertThat(r.get("service").get("id").asText()).isEqualTo("" + only);
		assertThat(r.get("candidates").asInt()).isEqualTo(1);
		assertThat(r.get("reset").asBoolean()).isTrue();
	}

	@Test
	void randomChoosesEligibleCandidatesWithEqualProbability() throws Exception {
		long a = service("a", "PLAY");
		long b = service("b", "PLAY");
		// 인기·반응이 크게 달라도 확률은 같다
		for (int i = 0; i < 30; i++) {
			jdbc.update("INSERT INTO service_events (service_id, actor_key, event_type, is_counted) VALUES (?, ?, 'LAUNCH', true)", a, "k" + i);
		}
		flushAndClear();
		Map<String, Integer> seen = new HashMap<>();
		for (int i = 0; i < 200; i++) {
			seen.merge(random("").get("service").get("id").asText(), 1, Integer::sum);
		}
		assertThat(seen.get("" + a)).isBetween(60, 140);
		assertThat(seen.get("" + b)).isBetween(60, 140);
	}

	@Test
	void randomDoesNotRecordViewsOrLaunches() throws Exception {
		service("a", "PLAY");
		flushAndClear();
		random("");
		Integer events = jdbc.queryForObject("SELECT count(*) FROM service_events", Integer.class);
		assertThat(events).isZero();
	}

	// ---- 유사 추천 ----

	@Test
	void similarPrefersTagMatchOverCategoryOnlyCapsAtSixAndSkipsSelfAndIneligible() throws Exception {
		long cur = service("현재", "PLAY,CREATIVE", "퍼즐", "보드게임");
		service("태그2", "LIFE", "퍼즐", "보드게임");
		service("태그1", "LIFE", "퍼즐");
		service("카테고리대표", "PLAY");
		service("카테고리일반", "CREATIVE");
		service("무관", "TOOLS", "계산기");
		long hidden = service("숨김", "PLAY", "퍼즐");
		long stopped = service("중지", "PLAY", "퍼즐");
		hide(hidden);
		stop(stopped);
		flushAndClear();
		// 공통 태그가 있는 서비스가 카테고리만 겹치는 서비스보다 앞이고, 무관·비공개·운영 중지·자기 자신은 없다
		assertThat(similar(cur)).containsExactly("태그2", "태그1", "카테고리대표", "카테고리일반");
	}

	@Test
	void similarReturnsAtMostSixWithoutFillingAndAllowsSameMaker() throws Exception {
		long cur = service("현재", "PLAY", "퍼즐");
		for (int i = 0; i < 8; i++) {
			service("같은제작자" + i, "PLAY", "퍼즐");
		}
		long lonely = service("외톨이", "LIFE", "고유태그");
		flushAndClear();
		assertThat(similar(cur)).hasSize(6);
		// 겹치는 것이 없으면 다른 서비스로 채우지 않는다
		assertThat(similar(lonely)).isEmpty();
	}

	@Test
	void similarRanksTagCountThenScoreThenPopularity() throws Exception {
		long cur = service("현재", "PLAY", "a", "b");
		long one = service("하나", "PLAY", "a");
		service("둘", "LIFE", "a", "b");
		flushAndClear();
		assertThat(similar(cur)).containsExactly("둘", "하나");
		// 같은 단계에서 점수가 같으면 인기 점수가 높은 것이 앞이다
		long twin = service("쌍둥이", "PLAY", "a");
		jdbc.update("INSERT INTO service_events (service_id, actor_key, event_type, is_counted) VALUES (?, 'k', 'LAUNCH', true)", twin);
		flushAndClear();
		assertThat(similar(cur)).containsExactly("둘", "쌍둥이", "하나");
		assertThat(one).isNotEqualTo(twin);
	}

	@Test
	void similarOfNonPublicOrMissingServiceIsNotFound() throws Exception {
		long cur = service("현재", "PLAY", "퍼즐");
		hide(cur);
		flushAndClear();
		mvc.perform(get("/api/services/" + cur + "/similar")).andExpect(status().isNotFound());
		mvc.perform(get("/api/services/999999999/similar")).andExpect(status().isNotFound());
	}

}
