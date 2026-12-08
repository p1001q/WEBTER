package com.webter.domain.webservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import com.webter.domain.webservice.entity.AvailabilityStatus;
import com.webter.domain.webservice.entity.DeviceCode;
import com.webter.domain.webservice.entity.PriceType;
import com.webter.domain.webservice.entity.WebService;
import com.webter.global.security.SessionPrincipal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 서비스·카테고리 조회 API: 로그인 없이 조회, 필터·정렬·검색·집계, 비공개 서비스 접근을 확인한다. 각 테스트는 롤백된다.
class ServiceQueryApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbc;

	User owner;

	User fan;

	@BeforeEach
	void setUp() {
		// 시드 서비스가 있다면 영향이 없도록 이 테스트의 서비스만 비교한다(테스트 DB는 서비스가 비어 있다)
		owner = createUser("maker_one");
		fan = createUser("fan_one");
	}

	WebService service(String name, String url) {
		WebService s = createService(owner, url);
		jdbc.update("UPDATE services SET name = ?, tagline = ? WHERE service_id = ?", name, name + " 소개", s.getId());
		em.flush();
		return s;
	}

	void category(WebService s, String code, int order) {
		jdbc.update("INSERT INTO service_categories (service_id, category_id, sort_order) "
				+ "SELECT ?, category_id, ? FROM categories WHERE code = ?", s.getId(), order, code);
	}

	void tag(WebService s, String name, int order) {
		jdbc.update("INSERT INTO tags (name, normalized_name) VALUES (?, lower(?)) ON CONFLICT DO NOTHING", name, name);
		jdbc.update("INSERT INTO service_tags (service_id, tag_id, sort_order) "
				+ "SELECT ?, tag_id, ? FROM tags WHERE normalized_name = lower(?)", s.getId(), order, name);
	}

	void like(WebService s, User user, Instant at) {
		jdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type, created_at) VALUES (?, ?, 'LIKE', ?)",
				user.getId(), s.getId(), java.sql.Timestamp.from(at));
	}

	void recommend(WebService s, User user, Instant at) {
		jdbc.update("""
				INSERT INTO reviews (service_id, author_id, author_kind, rating, content, recommended_at)
				VALUES (?, ?, 'MEMBER', 'RECOMMEND', '', ?)
				""", s.getId(), user.getId(), java.sql.Timestamp.from(at));
	}

	void launch(WebService s, Instant at, boolean counted) {
		jdbc.update("INSERT INTO service_events (service_id, actor_key, event_type, is_counted, excluded_reason, occurred_at) "
				+ "VALUES (?, 'actor', 'LAUNCH', ?, ?, ?)", s.getId(), counted, counted ? null : "ABUSE",
				java.sql.Timestamp.from(at));
	}

	void view(WebService s) {
		jdbc.update("INSERT INTO service_events (service_id, actor_key, event_type) VALUES (?, 'actor', 'VIEW')", s.getId());
	}

	void review(WebService s, User author, String rating, String content) {
		jdbc.update("INSERT INTO reviews (service_id, author_id, author_kind, rating, content) VALUES (?, ?, 'MEMBER', ?, ?)",
				s.getId(), author.getId(), rating, content);
	}

	RequestPostProcessor loginAs(User user, String role) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(
				new SessionPrincipal.Member(user.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
	}

	@Test
	void categoriesAreListedInOrderWithoutLogin() throws Exception {
		mockMvc.perform(get("/api/categories"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].code",
					contains("PLAY", "CREATIVE", "LIFE", "LEARNING", "TOOLS", "ETC")))
			.andExpect(jsonPath("$.data[*].name", contains("놀이", "창작", "생활", "학습", "도구", "기타")));
	}

	@Test
	void listAndDetailAreOpenWithoutLoginAndMutationsStillRequireIt() throws Exception {
		WebService s = service("공개 서비스", "https://open.example.test");
		flushAndClear();

		mockMvc.perform(get("/api/services")).andExpect(status().isOk());
		mockMvc.perform(get("/api/services/" + s.getId())).andExpect(status().isOk());
		// 서비스 하위 경로의 조회는 공개지만 쓰기는 로그인이 필요하다
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/services/" + s.getId() + "/likes"))
			.andExpect(status().isForbidden());
	}

	@Test
	void latestIsDefaultAndPagesByOffset() throws Exception {
		WebService first = service("첫째", "https://a.example.test");
		WebService second = service("둘째", "https://b.example.test");
		WebService third = service("셋째", "https://c.example.test");
		jdbc.update("UPDATE services SET created_at = ? WHERE service_id = ?", java.sql.Timestamp.from(Instant.now().minus(3, ChronoUnit.DAYS)), first.getId());
		jdbc.update("UPDATE services SET created_at = ? WHERE service_id = ?", java.sql.Timestamp.from(Instant.now().minus(2, ChronoUnit.DAYS)), second.getId());
		jdbc.update("UPDATE services SET created_at = ? WHERE service_id = ?", java.sql.Timestamp.from(Instant.now().minus(1, ChronoUnit.DAYS)), third.getId());
		flushAndClear();

		mockMvc.perform(get("/api/services").param("size", "2"))
			.andExpect(jsonPath("$.data.total").value(3))
			.andExpect(jsonPath("$.data.items[*].name", contains("셋째", "둘째")));
		mockMvc.perform(get("/api/services").param("size", "2").param("page", "1"))
			.andExpect(jsonPath("$.data.items[*].name", contains("첫째")));
	}

	@Test
	void filtersOrWithinAGroupAndAndAcrossGroups() throws Exception {
		WebService game = service("게임", "https://game.example.test");
		category(game, "PLAY", 1);
		jdbc.update("UPDATE services SET price_type = 'PAID', device_codes = '[\"MOBILE\"]'::jsonb WHERE service_id = ?", game.getId());
		WebService tool = service("도구", "https://tool.example.test");
		category(tool, "ETC", 1);
		jdbc.update("UPDATE services SET availability_status = 'UNAVAILABLE', unavailable_reason = '점검 중' WHERE service_id = ?", tool.getId());
		flushAndClear();

		mockMvc.perform(get("/api/services").param("category", "PLAY", "ETC"))
			.andExpect(jsonPath("$.data.items[*].name", containsInAnyOrder("게임", "도구")));
		mockMvc.perform(get("/api/services").param("category", "PLAY"))
			.andExpect(jsonPath("$.data.items[*].name", contains("게임")));
		mockMvc.perform(get("/api/services").param("device", "MOBILE").param("price", "PAID"))
			.andExpect(jsonPath("$.data.items[*].name", contains("게임")));
		mockMvc.perform(get("/api/services").param("device", "MOBILE").param("price", "FREE"))
			.andExpect(jsonPath("$.data.items", empty()));
		mockMvc.perform(get("/api/services").param("availability", AvailabilityStatus.AVAILABLE.name()))
			.andExpect(jsonPath("$.data.items[*].name", contains("게임")));
		mockMvc.perform(get("/api/services").param("availability", "UNAVAILABLE"))
			.andExpect(jsonPath("$.data.items[0].unavailableReason").value("점검 중"));
	}

	@Test
	void invalidFilterValueIsRejected() throws Exception {
		mockMvc.perform(get("/api/services").param("price", "CHEAP")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/services").param("sort", "RELEVANCE")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("SERVICE_400_01"));
	}

	@Test
	void trendingUsesRecentThreeDaysAndPopularUsesChosenPeriod() throws Exception {
		Instant now = Instant.now();
		WebService recent = service("최근 인기", "https://recent.example.test");
		WebService old = service("과거 인기", "https://old.example.test");
		launch(recent, now.minus(1, ChronoUnit.DAYS), true);
		recommend(recent, fan, now.minus(1, ChronoUnit.DAYS));
		launch(old, now.minus(20, ChronoUnit.DAYS), true);
		launch(old, now.minus(20, ChronoUnit.DAYS), true);
		recommend(old, fan, now.minus(20, ChronoUnit.DAYS));
		User olderFan = createUser("older_fan");
		em.flush();
		recommend(old, olderFan, now.minus(20, ChronoUnit.DAYS));
		like(old, fan, now.minus(1, ChronoUnit.DAYS));
		flushAndClear();

		// 최근 3일: 최근 인기 = 1 + 3, 과거 인기 = 0
		mockMvc.perform(get("/api/services").param("sort", "TRENDING"))
			.andExpect(jsonPath("$.data.items[*].name", contains("최근 인기", "과거 인기")));
		// 월간: 과거 인기 = 2 + 6 = 8이 최근 인기 4보다 크다. 주간에서는 과거 인기가 빠진다
		mockMvc.perform(get("/api/services").param("sort", "POPULAR").param("period", "MONTH"))
			.andExpect(jsonPath("$.data.items[*].name", contains("과거 인기", "최근 인기")));
		mockMvc.perform(get("/api/services").param("sort", "POPULAR").param("period", "WEEK"))
			.andExpect(jsonPath("$.data.items[0].name").value("최근 인기"));
		mockMvc.perform(get("/api/services").param("sort", "POPULAR"))
			.andExpect(jsonPath("$.data.items[0].name").value("과거 인기"));
	}

	@Test
	void reverseFlipsTheWholeOrderPreferredCategoriesGoFirstAndOwnerKindFilters() throws Exception {
		WebService a = service("에이", "https://a.example.test");
		WebService b = service("비", "https://b.example.test");
		WebService c = service("씨", "https://c.example.test");
		category(a, "ETC", 1);
		flushAndClear();
		// 같은 시각이면 id 내림차순이므로 최신순은 씨, 비, 에이
		mockMvc.perform(get("/api/services").param("sort", "LATEST"))
			.andExpect(jsonPath("$.data.items[*].name", contains("씨", "비", "에이")));
		mockMvc.perform(get("/api/services").param("sort", "LATEST").param("reverse", "true"))
			.andExpect(jsonPath("$.data.items[*].name", contains("에이", "비", "씨")));
		// 관심 카테고리의 서비스를 먼저 놓고 나머지는 원래 순서, 뒤집으면 통째로 뒤집힌다
		mockMvc.perform(get("/api/services").param("sort", "LATEST").param("preferCategory", "ETC"))
			.andExpect(jsonPath("$.data.items[*].name", contains("에이", "씨", "비")));
		mockMvc.perform(get("/api/services").param("sort", "LATEST").param("preferCategory", "ETC")
			.param("reverse", "true")).andExpect(jsonPath("$.data.items[*].name", contains("비", "씨", "에이")));
		// 등록 주체: 개인 서비스만 있으므로 팀 조건은 비고 개인 조건은 전부다
		mockMvc.perform(get("/api/services").param("ownerKind", "SOLO")).andExpect(jsonPath("$.data.total").value(3));
		mockMvc.perform(get("/api/services").param("ownerKind", "TEAM")).andExpect(jsonPath("$.data.total").value(0));
		assertThat(b.getId()).isNotEqualTo(c.getId());
	}

	@Test
	void categoryCountsCoverEveryPublicLiveServiceNotJustAPage() throws Exception {
		WebService a = service("에이", "https://ca.example.test");
		WebService b = service("비", "https://cb.example.test");
		WebService stopped = service("중지", "https://cc.example.test");
		category(a, "ETC", 1);
		category(b, "ETC", 1);
		category(b, "PLAY", 2);
		category(stopped, "ETC", 1);
		jdbc.update("UPDATE services SET availability_status = 'UNAVAILABLE', unavailable_reason = '점검' WHERE service_id = ?", stopped.getId());
		flushAndClear();
		mockMvc.perform(get("/api/services/category-counts")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.total").value(2)).andExpect(jsonPath("$.data.byCategory.ETC").value(2))
			.andExpect(jsonPath("$.data.byCategory.PLAY").value(1));
	}

	@Test
	void searchMatchesNameTagsAndDescriptionAndRanksByRelevance() throws Exception {
		WebService byName = service("타이머 앱", "https://timer.example.test");
		WebService byTag = service("집중 도구", "https://focus.example.test");
		tag(byTag, "타이머", 1);
		WebService byDescription = service("공부 노트", "https://note.example.test");
		jdbc.update("UPDATE services SET description_markdown = '공부 시간을 재는 타이머 기능' WHERE service_id = ?", byDescription.getId());
		service("관계없음", "https://none.example.test");
		flushAndClear();

		// 이름 3점 > 태그 2점 > 설명 1점(소개 문구는 "<이름> 소개"라 설명 일치는 별도 확인)
		mockMvc.perform(get("/api/services").param("q", "타이머"))
			.andExpect(jsonPath("$.data.total").value(3))
			.andExpect(jsonPath("$.data.items[*].name", contains("타이머 앱", "집중 도구", "공부 노트")));
		mockMvc.perform(get("/api/services").param("q", "없는검색어")).andExpect(jsonPath("$.data.items", empty()));
		// 와일드카드 문자는 글자로 취급한다
		mockMvc.perform(get("/api/services").param("q", "%")).andExpect(jsonPath("$.data.items", empty()));
	}

	@Test
	void expressionSearchAppendsMappedCategoryServicesAfterDirectMatches() throws Exception {
		WebService sheet = service("시트 계산기", "https://sheet.example.test");
		category(sheet, "TOOLS", 1);
		tag(sheet, "엑셀", 1);
		WebService memo = service("한 줄 메모", "https://memo.example.test");
		category(memo, "TOOLS", 1);
		WebService quiz = service("상식 퀴즈", "https://quiz.example.test");
		category(quiz, "PLAY", 1);
		WebService ladder = service("사다리 타기", "https://ladder.example.test");
		category(ladder, "PLAY", 1);
		WebService words = service("영단어 카드", "https://words.example.test");
		category(words, "LEARNING", 1);
		jdbc.update("UPDATE services SET description_markdown = '하루 10분 공부' WHERE service_id = ?", words.getId());
		WebService other = service("반려식물 일지", "https://plant.example.test");
		category(other, "LIFE", 1);
		flushAndClear();

		// 서비스명 검색은 그대로 동작한다
		mockMvc.perform(get("/api/services").param("q", "사다리"))
			.andExpect(jsonPath("$.data.items[*].name", contains("사다리 타기")))
			.andExpect(jsonPath("$.data.search.directTotal").value(1))
			.andExpect(jsonPath("$.data.search.mappedCategories", empty()));
		// 태그로 직접 일치한 서비스가 먼저, 같은 카테고리의 서비스는 그 뒤에 한 번씩 붙는다
		for (String q : List.of("엑셀", "엑셀 같은 것")) {
			mockMvc.perform(get("/api/services").param("q", q))
				.andExpect(jsonPath("$.data.items[*].name", contains("시트 계산기", "한 줄 메모")))
				.andExpect(jsonPath("$.data.total").value(2))
				.andExpect(jsonPath("$.data.search.directTotal").value(1))
				.andExpect(jsonPath("$.data.search.mappedCategories", contains("TOOLS")));
		}
		// 영문 표기는 직접 일치가 없어 도구 카테고리 서비스로 찾는다
		mockMvc.perform(get("/api/services").param("q", "Excel"))
			.andExpect(jsonPath("$.data.items[*].name", containsInAnyOrder("시트 계산기", "한 줄 메모")))
			.andExpect(jsonPath("$.data.search.directTotal").value(0));
		// 표현으로만 연결된 결과(직접 일치 없음)
		for (String q : List.of("심심풀이", "킬링타임", "놀만한 것")) {
			mockMvc.perform(get("/api/services").param("q", q))
				.andExpect(jsonPath("$.data.items[*].name", containsInAnyOrder("상식 퀴즈", "사다리 타기")))
				.andExpect(jsonPath("$.data.search.directTotal").value(0))
				.andExpect(jsonPath("$.data.search.mappedCategories", contains("PLAY")));
		}
		mockMvc.perform(get("/api/services").param("q", "공부에 도움 될만한 것"))
			.andExpect(jsonPath("$.data.items[*].name", contains("영단어 카드")))
			.andExpect(jsonPath("$.data.search.mappedCategories", contains("LEARNING")));
		// 직접 일치도 표현도 없으면 결과가 없다
		mockMvc.perform(get("/api/services").param("q", "냉장고"))
			.andExpect(jsonPath("$.data.items", empty()))
			.andExpect(jsonPath("$.data.total").value(0));
		// 검색어가 없으면 검색 구성 정보도 없다
		mockMvc.perform(get("/api/services")).andExpect(jsonPath("$.data.search").doesNotExist());
	}

	@Test
	void specificMatchStaysAheadOfCategoryMatchesInEverySortAndPage() throws Exception {
		// "퀴즈"는 놀이 표현이다. 이름이 일치한 학습 서비스가 새로 등록된 놀이 서비스보다 앞선다
		WebService named = service("영어 퀴즈", "https://named.example.test");
		category(named, "LEARNING", 1);
		jdbc.update("UPDATE services SET created_at = now() - interval '10 days' WHERE service_id = ?", named.getId());
		WebService game1 = service("블록 쌓기", "https://block.example.test");
		category(game1, "PLAY", 1);
		WebService game2 = service("숨은 그림", "https://hidden.example.test");
		category(game2, "PLAY", 1);
		flushAndClear();

		for (String sort : List.of("RELEVANCE", "LATEST", "POPULAR", "TRENDING")) {
			mockMvc.perform(get("/api/services").param("q", "퀴즈").param("sort", sort))
				.andExpect(jsonPath("$.data.items[0].name").value("영어 퀴즈"))
				.andExpect(jsonPath("$.data.total").value(3))
				.andExpect(jsonPath("$.data.search.directTotal").value(1));
		}
		mockMvc.perform(get("/api/services").param("q", "퀴즈").param("size", "1").param("page", "1"))
			.andExpect(jsonPath("$.data.items[0].name").value(org.hamcrest.Matchers.oneOf("블록 쌓기", "숨은 그림")));
		// 필터와는 AND로 결합한다
		mockMvc.perform(get("/api/services").param("q", "퀴즈").param("category", "PLAY"))
			.andExpect(jsonPath("$.data.items[*].name", containsInAnyOrder("블록 쌓기", "숨은 그림")))
			.andExpect(jsonPath("$.data.search.directTotal").value(0));
	}

	@Test
	void aggregatesComeFromRecordedActivity() throws Exception {
		WebService s = service("집계 서비스", "https://agg.example.test");
		Instant now = Instant.now();
		view(s);
		view(s);
		launch(s, now, true);
		launch(s, now, false);
		like(s, fan, now.minus(10, ChronoUnit.DAYS));
		jdbc.update("INSERT INTO service_reactions (user_id, service_id, reaction_type, created_at) VALUES (?, ?, 'SAVE', ?)",
				fan.getId(), s.getId(), java.sql.Timestamp.from(now.minus(1, ChronoUnit.DAYS)));
		User other = createUser("reviewer_one");
		em.flush();
		review(s, fan, "RECOMMEND", "좋아요");
		review(s, other, "NOT_RECOMMEND", "별로");
		// 제작자 리뷰는 평가에 넣지 않는다
		jdbc.update("INSERT INTO reviews (service_id, author_id, author_kind, rating, content, is_creator_review) VALUES (?, ?, 'MEMBER', 'NONE', '제작 후기', TRUE)",
				s.getId(), owner.getId());
		flushAndClear();

		mockMvc.perform(get("/api/services/" + s.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.views").value(2))
			// 집계에서 제외된 클릭은 세지 않는다
			.andExpect(jsonPath("$.data.clicks").value(1))
			.andExpect(jsonPath("$.data.likes").value(1))
			.andExpect(jsonPath("$.data.saves").value(1))
			.andExpect(jsonPath("$.data.reviews.up").value(1))
			.andExpect(jsonPath("$.data.reviews.down").value(1))
			.andExpect(jsonPath("$.data.reviews.none").value(0))
			// 각 기간에는 추천 3, 저장 5, 클릭 1이 들어가고 예전 좋아요는 빠진다
			.andExpect(jsonPath("$.data.scores.threeDays").value(9))
			.andExpect(jsonPath("$.data.scores.week").value(9))
			.andExpect(jsonPath("$.data.scores.month").value(9))
			.andExpect(jsonPath("$.data.owner.username").value("maker_one"))
			.andExpect(jsonPath("$.data.owner.email").doesNotExist());
	}

	@Test
	void detailIncludesCategoriesTagsAndVersions() throws Exception {
		WebService s = service("상세 서비스", "https://detail.example.test");
		category(s, "PLAY", 1);
		category(s, "ETC", 2);
		tag(s, "게임", 1);
		jdbc.update("INSERT INTO service_versions (service_id, version, title, content) VALUES (?, 'v1.0', '첫 공개', '처음 공개했어요')", s.getId());
		flushAndClear();

		mockMvc.perform(get("/api/services/" + s.getId()))
			.andExpect(jsonPath("$.data.categories", contains("PLAY", "ETC")))
			.andExpect(jsonPath("$.data.tags", contains("게임")))
			.andExpect(jsonPath("$.data.versions[0].version").value("v1.0"))
			.andExpect(jsonPath("$.data.projectType").value("SIDE"))
			.andExpect(jsonPath("$.data.priceType").value(PriceType.FREE.name()))
			.andExpect(jsonPath("$.data.devices", contains(DeviceCode.PC.name())));
	}

	@Test
	void hiddenServiceIsVisibleOnlyToOwnerAndAdmin() throws Exception {
		WebService s = service("숨김 서비스", "https://hidden.example.test");
		jdbc.update("UPDATE services SET visibility_status = 'TEMP_HIDDEN', hidden_reason = '신고 누적' WHERE service_id = ?", s.getId());
		flushAndClear();

		// 목록에는 나오지 않고, 남에게는 상세도 없는 것처럼 보인다
		mockMvc.perform(get("/api/services")).andExpect(jsonPath("$.data.items", empty()));
		mockMvc.perform(get("/api/services/" + s.getId())).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/services/" + s.getId()).with(loginAs(fan, "USER"))).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/services/" + s.getId()).with(loginAs(owner, "USER")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.visibility").value("TEMP_HIDDEN"))
			.andExpect(jsonPath("$.data.hiddenReason").value("신고 누적"));
		mockMvc.perform(get("/api/services/" + s.getId()).with(loginAs(fan, "ADMIN"))).andExpect(status().isOk());
	}

	@Test
	void unknownServiceIsNotFoundAndHiddenReasonIsNotExposedToOthers() throws Exception {
		mockMvc.perform(get("/api/services/999999")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("SERVICE_404_01"));
		WebService s = service("공개 서비스", "https://visible.example.test");
		jdbc.update("UPDATE services SET hidden_reason = '내부 메모' WHERE service_id = ?", s.getId());
		flushAndClear();
		mockMvc.perform(get("/api/services/" + s.getId())).andExpect(jsonPath("$.data.hiddenReason", nullValue()));
	}

}
