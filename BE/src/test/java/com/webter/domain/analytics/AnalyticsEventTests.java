package com.webter.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.webter.DomainFixtureTest;
import com.webter.domain.analytics.service.AnalyticsJobs;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 사용자 지정 분석 이벤트: 본인 소유 개인 서비스 권한, 서비스당 100개 한도, 날짜 경계, 같은 날짜 복수, 자동 기록 구분·불변,
// 전후 7일(당일 제외)·두 이벤트 이후 동일 기간 비교, 데이터 부족·등록 이전·미완료 구간 안내, 성과 원본 불변, PDF·CSV 반영. 각 테스트는 롤백된다.
@TestPropertySource(properties = { "app.analytics.enabled=true", "app.analytics.report-min-interval-ms=0" })
class AnalyticsEventTests extends DomainFixtureTest {

	static final java.time.ZoneId KST = java.time.ZoneId.of("Asia/Seoul");
	static final LocalDate TODAY = LocalDate.now(KST);

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	AnalyticsJobs jobs;

	RequestPostProcessor as(User user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()), null,
				List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	static String base(long service) {
		return "/api/creator-analytics/services/" + service + "/events";
	}

	static String body(String title, LocalDate date, String description) {
		return "{\"title\":\"" + title + "\",\"date\":\"" + date + "\""
				+ (description == null ? "" : ",\"description\":\"" + description + "\"") + "}";
	}

	ResultActions add(User u, long service, String title, LocalDate date, String description) throws Exception {
		return mvc.perform(post(base(service)).with(as(u)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(body(title, date, description)));
	}

	long addOk(User u, long service, String title, LocalDate date) throws Exception {
		String json = add(u, service, title, date, null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(json, "$.data.id")).longValue();
	}

	ResultActions list(User u, long service) throws Exception {
		return mvc.perform(get(base(service)).with(as(u)));
	}

	ResultActions cmp(User u, long service, String event, String other) throws Exception {
		return mvc.perform(get(base(service) + "/compare?event=" + event + (other == null ? "" : "&other=" + other)).with(as(u)));
	}

	/** 서비스를 만들고 등록일을 daysAgo일 전으로 옮긴다. */
	long service(User owner, String host, int daysAgo) {
		long s = createService(owner, "https://example.com/" + host).getId();
		jdbc.update("update services set created_at = ? where service_id = ?",
				Timestamp.from(TODAY.minusDays(daysAgo).atTime(9, 0).atZone(KST).toInstant()), s);
		return s;
	}

	static Instant at(LocalDate day, int hour) {
		return day.atTime(hour, 0).atZone(KST).toInstant();
	}

	void view(long service, LocalDate day, int hour) {
		jdbc.update("""
				insert into service_events (service_id, actor_key, event_type, is_counted, occurred_at)
				values (?, ?, 'VIEW', true, ?)""", service, "ip:" + UUID.randomUUID(), Timestamp.from(at(day, hour)));
	}

	void views(long service, LocalDate day, int n) {
		for (int i = 0; i < n; i++) {
			view(service, day, 10 + i % 10);
		}
	}

	void collect(LocalDate from, LocalDate to) {
		for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
			jdbc.update("insert into analytics_coverage_days (day) values (?) on conflict do nothing", java.sql.Date.valueOf(d));
			jobs.aggregateDay(d);
		}
	}

	static Map<String, Object> row(String json, String name) {
		List<Map<String, Object>> found = JsonPath.read(json, "$.data.comparison.rows[?(@.name=='" + name + "')]");
		assertThat(found).as(name).hasSize(1);
		return found.get(0);
	}

	@Test
	void ownerCreatesListsUpdatesAndDeletesEventsAndSameDayEventsAreAllowed() throws Exception {
		var owner = createUser("ev_owner1");
		long s = service(owner, "ev1", 60);
		LocalDate day = TODAY.minusDays(10);
		long a = addOk(owner, s, "리뉴얼 오픈", day);
		long b = addOk(owner, s, "광고 시작", day);
		add(owner, s, "과거 이벤트", TODAY.minusDays(200), "  등록 이전 날짜도 허용  ").andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.description").value("등록 이전 날짜도 허용"));
		list(owner, s).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.customCount").value(3))
			.andExpect(jsonPath("$.data.limit").value(100))
			.andExpect(jsonPath("$.data.registeredDate").value(TODAY.minusDays(60).toString()))
			.andExpect(jsonPath("$.data.items[?(@.date=='" + day + "')]", org.hamcrest.Matchers.hasSize(2)));
		mvc.perform(put(base(s) + "/" + a).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(body("수정한 제목", day.minusDays(1), "설명")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.title").value("수정한 제목"))
			.andExpect(jsonPath("$.data.date").value(day.minusDays(1).toString()));
		mvc.perform(delete(base(s) + "/" + b).with(as(owner)).with(csrf())).andExpect(status().isOk());
		list(owner, s).andExpect(jsonPath("$.data.customCount").value(2));
		mvc.perform(delete(base(s) + "/" + b).with(as(owner)).with(csrf())).andExpect(status().isNotFound());
	}

	@Test
	void titleDescriptionAndDateBoundariesAreValidated() throws Exception {
		var owner = createUser("ev_owner2");
		long s = service(owner, "ev2", 30);
		add(owner, s, "   ", TODAY, null).andExpect(status().isBadRequest());
		add(owner, s, "가".repeat(61), TODAY, null).andExpect(status().isBadRequest());
		add(owner, s, "가".repeat(60), TODAY, null).andExpect(status().isCreated());
		add(owner, s, "설명 초과", TODAY, "나".repeat(501)).andExpect(status().isBadRequest());
		add(owner, s, "내일", TODAY.plusDays(1), null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ANALYTICS_EVENT_400_02"));
		add(owner, s, "오늘", TODAY, null).andExpect(status().isCreated());
		add(owner, s, "너무 과거", LocalDate.of(1999, 12, 31), null).andExpect(status().isBadRequest());
		add(owner, s, "하한", LocalDate.of(2000, 1, 1), null).andExpect(status().isCreated());
		mvc.perform(post(base(s)).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"날짜 없음\"}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void limitIs100PerServiceAndOtherServicesAreIndependent() throws Exception {
		var owner = createUser("ev_owner3");
		long s = service(owner, "ev3", 30);
		long other = service(owner, "ev3b", 30);
		for (int i = 0; i < 99; i++) {
			jdbc.update("insert into service_analytics_events (service_id, owner_id, title, event_date) values (?, ?, ?, ?)", s,
					owner.getId(), "이벤트 " + i, java.sql.Date.valueOf(TODAY.minusDays(i % 20)));
		}
		add(owner, s, "백 번째", TODAY, null).andExpect(status().isCreated());
		add(owner, s, "백한 번째", TODAY, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ANALYTICS_EVENT_409_01"));
		add(owner, other, "다른 서비스", TODAY, null).andExpect(status().isCreated());
		// 삭제하면 다시 추가할 수 있다
		long first = jdbc.queryForObject("select min(event_id) from service_analytics_events where service_id = ?", Long.class, s);
		mvc.perform(delete(base(s) + "/" + first).with(as(owner)).with(csrf())).andExpect(status().isOk());
		add(owner, s, "다시 추가", TODAY, null).andExpect(status().isCreated());
	}

	@Test
	void onlyOwnerOfPersonalServiceCanUseEvents() throws Exception {
		var owner = createUser("ev_owner4");
		var stranger = createUser("ev_stranger4");
		var member = createUser("ev_member4");
		long s = service(owner, "ev4", 30);
		long ev = addOk(owner, s, "내 이벤트", TODAY.minusDays(3));
		list(stranger, s).andExpect(status().isNotFound());
		add(stranger, s, "침입", TODAY, null).andExpect(status().isNotFound());
		mvc.perform(put(base(s) + "/" + ev).with(as(stranger)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body("변조", TODAY, null)))
			.andExpect(status().isNotFound());
		mvc.perform(delete(base(s) + "/" + ev).with(as(stranger)).with(csrf())).andExpect(status().isNotFound());
		cmp(stranger, s, "c-" + ev, null).andExpect(status().isNotFound());
		assertThat(jdbc.queryForObject("select title from service_analytics_events where event_id = ?", String.class, ev)).isEqualTo("내 이벤트");
		// 다른 서비스 주소로 이 이벤트를 고칠 수 없다
		long mine2 = service(owner, "ev4b", 30);
		mvc.perform(put(base(mine2) + "/" + ev).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body("옮김", TODAY, null)))
			.andExpect(status().isNotFound());
		// 팀 소유 서비스는 상세 분석 보류(403), 비로그인은 401
		long team = createTeam(owner, "ev-team4");
		addTeamMember(team, member, "MEMBER");
		long teamSvc = createTeamService(team, owner, "https://example.com/ev4team").getId();
		list(member, teamSvc).andExpect(status().isForbidden());
		add(member, teamSvc, "팀 이벤트", TODAY, null).andExpect(status().isForbidden());
		mvc.perform(get(base(s))).andExpect(status().isUnauthorized());
	}

	@Test
	void autoRecordsAreListedSeparatelyAndCannotBeChanged() throws Exception {
		var owner = createUser("ev_owner5");
		long s = service(owner, "ev5", 60);
		long v = jdbc.queryForObject("""
				insert into service_versions (service_id, version, title, content, created_at)
				values (?, 'v1.2', '검색 개선', '내용', ?) returning service_version_id""", Long.class, s,
				Timestamp.from(at(TODAY.minusDays(20), 12)));
		addOk(owner, s, "내 이벤트", TODAY.minusDays(20));
		String json = list(owner, s).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> auto = JsonPath.read(json, "$.data.items[?(@.kind=='AUTO')]");
		List<Map<String, Object>> custom = JsonPath.read(json, "$.data.items[?(@.kind=='CUSTOM')]");
		assertThat(auto).hasSize(1);
		assertThat(auto.get(0)).containsEntry("key", "v-" + v).containsEntry("editable", false).containsEntry("title", "검색 개선")
			.containsEntry("version", "v1.2");
		assertThat(custom.get(0)).containsEntry("editable", true);
		assertThat((Integer) JsonPath.read(json, "$.data.customCount")).isEqualTo(1);
		// 자동 기록의 id로는 수정·삭제가 되지 않고(사용자 지정 이벤트만 대상) 원본이 그대로다
		long absent = v + 100_000;
		mvc.perform(put(base(s) + "/" + absent).with(as(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body("변조", TODAY, null)))
			.andExpect(status().isNotFound());
		mvc.perform(delete(base(s) + "/" + absent).with(as(owner)).with(csrf())).andExpect(status().isNotFound());
		assertThat(jdbc.queryForObject("select title from service_versions where service_version_id = ?", String.class, v)).isEqualTo("검색 개선");
		// 자동 기록도 전후 비교에는 쓸 수 있다(데이터 부족이면 이유와 함께 거절)
		cmp(owner, s, "v-" + v, null).andExpect(status().isOk()).andExpect(jsonPath("$.data.context.event.kind").value("AUTO"));
	}

	@Test
	void aroundCompareUsesSevenDaysBeforeAndAfterAndExcludesTheEventDay() throws Exception {
		var owner = createUser("ev_owner6");
		long s = service(owner, "ev6", 90);
		LocalDate day = TODAY.minusDays(20);
		for (int i = 1; i <= 7; i++) {
			views(s, day.minusDays(i), 1);
		}
		views(s, day, 30); // 당일 값은 어느 쪽에도 들어가지 않는다
		for (int i = 1; i <= 7; i++) {
			views(s, day.plusDays(i), 2);
		}
		views(s, day.minusDays(8), 50); // 이전 7일 밖
		views(s, day.plusDays(8), 50); // 이후 7일 밖
		collect(day.minusDays(10), day.plusDays(10));
		long ev = addOk(owner, s, "리뉴얼", day);
		String json = cmp(owner, s, "c-" + ev, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.context.mode").value("AROUND"))
			.andExpect(jsonPath("$.data.context.comparable").value(true))
			.andExpect(jsonPath("$.data.context.base.from").value(day.minusDays(7).toString()))
			.andExpect(jsonPath("$.data.context.base.to").value(day.minusDays(1).toString()))
			.andExpect(jsonPath("$.data.context.current.from").value(day.plusDays(1).toString()))
			.andExpect(jsonPath("$.data.context.current.to").value(day.plusDays(7).toString()))
			.andExpect(jsonPath("$.data.context.base.state").value("READY"))
			.andExpect(jsonPath("$.data.comparison.compare.event.mode").value("AROUND"))
			.andReturn().getResponse().getContentAsString();
		var views = row(json, "상세 조회(공식)");
		assertThat(views).containsEntry("cur", 14).containsEntry("prev", 7).containsEntry("changeKind", "COMPUTED").containsEntry("changePct", 100.0);
		// 이벤트를 만들고 지워도 성과 원본 값은 바뀌지 않는다
		long total = jdbc.queryForObject("select count(*) from service_events where service_id = ?", Long.class, s);
		mvc.perform(delete(base(s) + "/" + ev).with(as(owner)).with(csrf())).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select count(*) from service_events where service_id = ?", Long.class, s)).isEqualTo(total);
	}

	@Test
	void pairCompareUsesEqualLengthWindowsAfterEachEvent() throws Exception {
		var owner = createUser("ev_owner7");
		long s = service(owner, "ev7", 90);
		LocalDate a = TODAY.minusDays(40);
		LocalDate b = TODAY.minusDays(20);
		for (int i = 1; i <= 7; i++) {
			views(s, a.plusDays(i), 1);
			views(s, b.plusDays(i), 3);
		}
		views(s, a, 9);
		views(s, b, 9);
		collect(a, b.plusDays(8));
		long ea = addOk(owner, s, "첫 이벤트", a);
		long eb = addOk(owner, s, "둘째 이벤트", b);
		long same = addOk(owner, s, "같은 날", a);
		String json = cmp(owner, s, "c-" + ea, "c-" + eb).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.context.mode").value("PAIR"))
			.andExpect(jsonPath("$.data.context.base.from").value(a.plusDays(1).toString()))
			.andExpect(jsonPath("$.data.context.base.to").value(a.plusDays(7).toString()))
			.andExpect(jsonPath("$.data.context.current.from").value(b.plusDays(1).toString()))
			.andExpect(jsonPath("$.data.context.current.to").value(b.plusDays(7).toString()))
			.andExpect(jsonPath("$.data.context.comparable").value(true))
			.andReturn().getResponse().getContentAsString();
		assertThat(row(json, "상세 조회(공식)")).containsEntry("cur", 21).containsEntry("prev", 7);
		// 같은 날짜의 이벤트 두 개, 같은 이벤트끼리, 잘못된 키는 비교할 수 없다
		cmp(owner, s, "c-" + ea, "c-" + same).andExpect(status().isBadRequest());
		cmp(owner, s, "c-" + ea, "c-" + ea).andExpect(status().isBadRequest());
		cmp(owner, s, "x-1", null).andExpect(status().isBadRequest());
		cmp(owner, s, "c-999999", null).andExpect(status().isNotFound());
	}

	@Test
	void insufficientWindowsAreExplainedAndNeverFilledWithZero() throws Exception {
		var owner = createUser("ev_owner8");
		long s = service(owner, "ev8", 30);
		// 이후 7일이 오늘까지 끝나지 않음(미래 포함) → 비교하지 않는다
		long recent = addOk(owner, s, "어제", TODAY.minusDays(1));
		cmp(owner, s, "c-" + recent, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.context.comparable").value(false))
			.andExpect(jsonPath("$.data.context.reason").value("AFTER_NOT_COMPLETE"))
			.andExpect(jsonPath("$.data.context.current.state").value("NOT_COMPLETE"))
			.andExpect(jsonPath("$.data.comparison").doesNotExist());
		// 이후 7일의 마지막 날이 오늘이면 아직 끝나지 않은 것으로 본다. 8일 전 이벤트는 가능
		long edge = addOk(owner, s, "경계", TODAY.minusDays(7));
		cmp(owner, s, "c-" + edge, null).andExpect(jsonPath("$.data.context.reason").value("AFTER_NOT_COMPLETE"));
		long ok = addOk(owner, s, "충분", TODAY.minusDays(8));
		cmp(owner, s, "c-" + ok, null).andExpect(jsonPath("$.data.context.comparable").value(true))
			.andExpect(jsonPath("$.data.context.base.state").value("READY"));
		// 서비스 등록 이전: 이전 구간 전체가 등록 전이면 실제 데이터 없음
		long old = addOk(owner, s, "등록 전", TODAY.minusDays(100));
		cmp(owner, s, "c-" + old, null).andExpect(jsonPath("$.data.context.comparable").value(false))
			.andExpect(jsonPath("$.data.context.reason").value("BEFORE_NO_DATA"))
			.andExpect(jsonPath("$.data.context.base.state").value("NO_DATA"))
			.andExpect(jsonPath("$.data.comparison").doesNotExist());
		// 이전 구간 일부만 등록 이후면 일부 데이터
		long partial = addOk(owner, s, "등록 직후", TODAY.minusDays(28));
		cmp(owner, s, "c-" + partial, null).andExpect(jsonPath("$.data.context.reason").value("BEFORE_PARTIAL"))
			.andExpect(jsonPath("$.data.context.base.state").value("PARTIAL"));
		// 두 이벤트 비교에서 한쪽 구간이 부족하면 어느 쪽인지 알려 준다
		cmp(owner, s, "c-" + ok, "c-" + recent).andExpect(jsonPath("$.data.context.reason").value("SECOND_NOT_COMPLETE"));
		cmp(owner, s, "c-" + old, "c-" + ok).andExpect(jsonPath("$.data.context.reason").value("FIRST_NO_DATA"));
	}

	@Test
	void csvAndPdfReportsIncludeSelectedEventsAndRejectInsufficientWindows() throws Exception {
		var owner = createUser("ev_owner9");
		long s = service(owner, "ev9", 90);
		LocalDate a = TODAY.minusDays(40);
		LocalDate b = TODAY.minusDays(20);
		for (int i = 1; i <= 7; i++) {
			views(s, a.minusDays(i), 1);
			views(s, a.plusDays(i), 2);
			views(s, b.plusDays(i), 3);
		}
		collect(a.minusDays(8), b.plusDays(8));
		long ea = addOk(owner, s, "리뉴얼 오픈", a);
		long eb = addOk(owner, s, "광고 시작", b);
		long recent = addOk(owner, s, "어제", TODAY.minusDays(1));
		String around = "/api/creator-analytics/report?scope=services&serviceIds=" + s + "&eventKey=c-" + ea + "&format=";
		String csv = new String(mvc.perform(get(around + "csv").with(as(owner))).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(csv).contains("분석 이벤트," + a + " 리뉴얼 오픈 (사용자 지정)")
			.contains("이벤트 당일을 제외한 이전 7일과 이후 7일 비교")
			.contains("이벤트 이전 7일 구간(KST)," + a.minusDays(7) + " ~ " + a.minusDays(1))
			.contains("이벤트 이후 7일 구간(KST)," + a.plusDays(1) + " ~ " + a.plusDays(7))
			.contains("상세 조회(공식),14,7,")
			.contains("단정할 수 없습니다");
		String pairCsv = new String(mvc.perform(get(around + "csv&otherEventKey=c-" + eb).with(as(owner))).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(pairCsv).contains("비교 이벤트," + b + " 광고 시작 (사용자 지정)").contains("상세 조회(공식),21,14,");
		byte[] pdf = mvc.perform(get(around + "pdf&otherEventKey=c-" + eb).with(as(owner))).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsByteArray();
		PdfReader reader = new PdfReader(pdf);
		StringBuilder text = new StringBuilder();
		for (int p = 1; p <= reader.getNumberOfPages(); p++) {
			text.append(new PdfTextExtractor(reader).getTextFromPage(p));
		}
		assertThat(text.toString()).contains("분석 이벤트").contains("리뉴얼 오픈").contains("광고 시작");
		// 구간이 부족한 이벤트·권한 없는 요청·서비스 여러 개는 리포트를 만들지 않는다
		mvc.perform(get("/api/creator-analytics/report?scope=services&serviceIds=" + s + "&eventKey=c-" + recent + "&format=csv").with(as(owner)))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ANALYTICS_EVENT_409_02"));
		mvc.perform(get(around + "csv").with(as(createUser("ev_stranger9")))).andExpect(status().isNotFound());
		mvc.perform(get("/api/creator-analytics/report?scope=services&eventKey=c-" + ea + "&format=csv").with(as(owner)))
			.andExpect(status().isBadRequest());
	}

}
