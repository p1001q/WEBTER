package com.webter.domain.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.webter.DomainFixtureTest;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 운영진 페이지(P1-6): 권한(서버 현재 권한·즉시 차단), 대시보드·회원·자산 관리, 통합 신고, 소통터 관리, 태그, 공지, 이력 불변.
// 각 테스트는 롤백된다.
class AdminApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	int voteSeq;

	User admin;

	User member;

	User other;

	@BeforeEach
	void setUp() {
		admin = createUser("ad_admin");
		member = createUser("ad_member");
		other = createUser("ad_other");
		em.flush();
		jdbc.update("update users set role = 'ADMIN' where user_id = ?", admin.getId());
		em.clear();
	}

	static RequestPostProcessor as(User user, String role) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList(role)));
	}

	ResultActions asAdmin(MockHttpServletRequestBuilder builder) throws Exception {
		return mvc.perform(builder.with(as(admin, "ROLE_ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	ResultActions asMember(MockHttpServletRequestBuilder builder, User user) throws Exception {
		return mvc.perform(builder.with(as(user, "ROLE_USER")).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	long count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	long newPost(User author, String board, String title) {
		return jdbc.queryForObject("""
				insert into community_posts (board, author_id, title, suggestion_status)
				values (?, ?, ?, case when ? = 'SUGGESTION' then 'RECEIVED' end) returning post_id""", Long.class,
				board, author.getId(), title, board);
	}

	long newOpinion(long post, User author, String text) {
		return jdbc.queryForObject("insert into community_opinions (post_id, author_id, content) values (?, ?, ?) returning opinion_id",
				Long.class, post, author.getId(), text);
	}

	/** 실패해야 하는 문장을 세이브포인트 안에서 실행한다(실패해도 테스트 트랜잭션이 계속 유효하다). */
	void rejects(String sql, Object... args) {
		jdbc.execute("SAVEPOINT guard");
		assertThatThrownBy(() -> jdbc.update(sql, args)).isInstanceOf(DataAccessException.class)
			.hasMessageContaining("append-only");
		jdbc.execute("ROLLBACK TO SAVEPOINT guard");
	}

	// ---- 권한(Q344~346, Q350) ----

	static final List<String> ADMIN_GETS = List.of("/api/admin/dashboard", "/api/admin/members", "/api/admin/services",
			"/api/admin/teams", "/api/admin/collections", "/api/admin/community/posts", "/api/admin/community/launches",
			"/api/admin/community/settings", "/api/admin/taxonomy/categories", "/api/admin/taxonomy/tags",
			"/api/admin/audit-log", "/api/admin/reports", "/api/admin/temporarily-hidden", "/api/admin/moderation-actions",
			"/api/admin/notices", "/api/admin/inquiries", "/api/admin/campaigns");

	@Test
	void demoRemoteSendsEveryNotificationTypeToTheAdminAndResetsOnlyTheirLimits() throws Exception {
		jdbc.update("insert into daily_usage (actor_key, usage_date, usage_type, user_id, used_count) values (?, current_date, 'SERVICE_REGISTRATION', ?, 3)",
				"u:" + admin.getId(), admin.getId());
		asAdmin(post("/api/admin/demo/notifications").content("{}")).andExpect(status().isOk());
		Integer total = jdbc.queryForObject("select count(*) from notifications where recipient_id = ?", Integer.class, admin.getId());
		assertThat(total).isEqualTo(com.webter.domain.notification.entity.NotificationType.values().length);
		asAdmin(post("/api/admin/demo/reset-limits")).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select count(*) from daily_usage where user_id = ?", Integer.class, admin.getId())).isZero();
		asMember(post("/api/admin/demo/notifications").content("{}"), member).andExpect(status().isForbidden());
		asMember(post("/api/admin/demo/reset-limits"), member).andExpect(status().isForbidden());
	}

	@Test
	void everyAdminEndpointChecksTheServerSideCurrentRole() throws Exception {
		User suspendedAdmin = createUser("ad_susp");
		em.flush();
		jdbc.update("update users set role = 'ADMIN', account_status = 'SUSPENDED' where user_id = ?", suspendedAdmin.getId());
		em.clear();
		for (String path : ADMIN_GETS) {
			mvc.perform(get(path)).andExpect(status().isUnauthorized());
			mvc.perform(get(path).with(as(member, "ROLE_USER"))).andExpect(status().isForbidden());
			// 세션에는 ADMIN이 있지만 DB의 현재 권한은 일반 회원
			mvc.perform(get(path).with(as(member, "ROLE_ADMIN"))).andExpect(status().isForbidden());
			// 이용 제한된 운영진도 막는다
			mvc.perform(get(path).with(as(suspendedAdmin, "ROLE_ADMIN"))).andExpect(status().isForbidden());
			assertThat(mvc.perform(get(path).with(as(admin, "ROLE_ADMIN"))).andReturn().getResponse().getStatus())
				.as(path).isEqualTo(200);
		}
		// 대소문자·인코딩으로 경로를 바꿔도 같은 검사를 받는다
		mvc.perform(get("/api/%61dmin/dashboard").with(as(member, "ROLE_ADMIN"))).andExpect(status().is4xxClientError());
	}

	@Test
	void revokingAdminRoleBlocksTheVeryNextRequestEvenWithAnOldSession() throws Exception {
		mvc.perform(get("/api/admin/dashboard").with(as(admin, "ROLE_ADMIN"))).andExpect(status().isOk());
		jdbc.update("update users set role = 'USER' where user_id = ?", admin.getId());
		em.clear();
		// 같은 세션 권한(ROLE_ADMIN)으로 읽기·쓰기 모두 즉시 403
		mvc.perform(get("/api/admin/dashboard").with(as(admin, "ROLE_ADMIN"))).andExpect(status().isForbidden());
		mvc.perform(get("/api/admin/reports").with(as(admin, "ROLE_ADMIN"))).andExpect(status().isForbidden());
		asAdmin(post("/api/admin/notices").content("{\"kind\":\"GENERAL\",\"title\":\"t\",\"body\":\"b\"}"))
			.andExpect(status().isForbidden());
		asAdmin(post("/api/admin/users/" + member.getId() + "/sanctions").content("{\"action\":\"WARNING\",\"reason\":\"x\"}"))
			.andExpect(status().isForbidden());
		asAdmin(put("/api/admin/community/settings/opinions-disabled").content("{\"disabled\":true}"))
			.andExpect(status().isForbidden());
		asAdmin(post("/api/admin/campaigns/1/disable").content("{\"reason\":\"x\"}")).andExpect(status().isForbidden());
		assertThat(count("select count(*) from notices")).isZero();
		assertThat(count("select count(*) from moderation_actions where actor_id = ?", admin.getId())).isZero();
	}

	@Test
	void regularMembersCannotWriteAdminActions() throws Exception {
		asMember(post("/api/admin/notices").content("{\"kind\":\"GENERAL\",\"title\":\"t\",\"body\":\"b\"}"), member)
			.andExpect(status().isForbidden());
		asMember(post("/api/admin/users/" + other.getId() + "/sanctions").content("{\"action\":\"WARNING\",\"reason\":\"x\"}"), member)
			.andExpect(status().isForbidden());
		asMember(put("/api/admin/community/settings/opinions-disabled").content("{\"disabled\":true}"), member)
			.andExpect(status().isForbidden());
		assertThat(count("select count(*) from notices")).isZero();
	}

	// ---- 대시보드(Q284~289) ----

	@Test
	void dashboardShowsRealCountsPendingWorkAndPeriodTrend() throws Exception {
		long before = JsonPath.<Integer>read(asAdmin(get("/api/admin/dashboard")).andReturn().getResponse().getContentAsString(),
				"$.data.totals.members");
		long post = newPost(member, "SUGGESTION", "건의");
		newPost(member, "USER", "사용자 글");
		jdbc.update("insert into inquiries (author_id, kind, title, body) values (?, 'BUG', '문의', '내용')", member.getId());
		jdbc.update("""
				insert into reports (reporter_id, target_type, target_key, target_post_id, reason_code)
				values (?, 'COMMUNITY_POST', ?, ?, 'SPAM_ADVERTISING')""", other.getId(), String.valueOf(post), post);
		jdbc.update("update community_posts set visibility_status = 'TEMP_HIDDEN' where post_id = ?", post);

		asAdmin(get("/api/admin/dashboard").param("range", "7d")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.range").value("7d"))
			.andExpect(jsonPath("$.data.totals.members").value(before))
			.andExpect(jsonPath("$.data.totals.communityPosts").value(2))
			.andExpect(jsonPath("$.data.pending.openReports").value(1))
			.andExpect(jsonPath("$.data.pending.openReportTargets").value(1))
			.andExpect(jsonPath("$.data.pending.temporarilyHidden").value(1))
			.andExpect(jsonPath("$.data.pending.unansweredInquiries").value(1))
			.andExpect(jsonPath("$.data.pending.newSuggestions").value(1))
			.andExpect(jsonPath("$.data.trend.length()").value(7))
			// 오늘 가입한 회원(admin·member·other)이 마지막 날에 잡힌다
			.andExpect(jsonPath("$.data.trend[6].newMembers").value(3));
		asAdmin(get("/api/admin/dashboard").param("range", "today")).andExpect(jsonPath("$.data.trend.length()").value(1));
		asAdmin(get("/api/admin/dashboard").param("range", "30d")).andExpect(jsonPath("$.data.trend.length()").value(30));
		asAdmin(get("/api/admin/dashboard").param("range", "90d")).andExpect(jsonPath("$.data.trend.length()").value(90));
		asAdmin(get("/api/admin/dashboard").param("range", "1y")).andExpect(status().isBadRequest());
	}

	// ---- 회원 관리(Q290~298) ----

	@Test
	void memberSearchFiltersAndDetailShowOnlyMinimalOperatingInfo() throws Exception {
		jdbc.update("update users set email = 'secret.person@example.com', bio = '소개' where user_id = ?", member.getId());
		long service = createService(member, "https://example.com/ad-m1").getId();
		long team = createTeam(member, "ad-team");
		em.flush();
		jdbc.update("update users set account_status = 'SUSPENDED', restriction_reason = '욕설' where user_id = ?", other.getId());
		em.clear();

		asAdmin(get("/api/admin/members").param("q", "ad_member")).andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].username").value("ad_member"))
			.andExpect(jsonPath("$.data.items[0].serviceCount").value(1))
			.andExpect(jsonPath("$.data.items[0].email").doesNotExist());
		// 이메일은 정확히 일치할 때만 찾는다(부분 일치 없음)
		asAdmin(get("/api/admin/members").param("q", "secret.person@example.com"))
			.andExpect(jsonPath("$.data.items.length()").value(1));
		asAdmin(get("/api/admin/members").param("q", "secret.person")).andExpect(jsonPath("$.data.items.length()").value(0));
		asAdmin(get("/api/admin/members").param("status", "SUSPENDED")).andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].username").value("ad_other"));
		asAdmin(get("/api/admin/members").param("status", "NOPE")).andExpect(status().isBadRequest());
		asAdmin(get("/api/admin/members").param("from", "2999-01-01")).andExpect(jsonPath("$.data.items.length()").value(0));
		asAdmin(get("/api/admin/members").param("q", "%")).andExpect(jsonPath("$.data.items.length()").value(0));

		String body = asAdmin(get("/api/admin/members/" + member.getId())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.maskedEmail").value("s***@example.com"))
			.andExpect(jsonPath("$.data.teams[0].publicId").value("ad-team"))
			.andExpect(jsonPath("$.data.teams[0].role").value("OWNER"))
			.andExpect(jsonPath("$.data.services[0].id").value(String.valueOf(service)))
			.andReturn().getResponse().getContentAsString();
		// 이메일 원문·저장 폴더·반응 이력은 응답에 없다
		assertThat(body).doesNotContain("secret.person").doesNotContain("folder").doesNotContain("reaction");
		assertThat(team).isPositive();
		asAdmin(get("/api/admin/members/" + UUID.randomUUID())).andExpect(status().isNotFound());
	}

	@Test
	void sanctionNeedsReasonConfirmationForSuspensionAndNotifiesAndRecordsBeforeAfter() throws Exception {
		String path = "/api/admin/users/" + member.getId() + "/sanctions";
		asAdmin(post(path).content("{\"action\":\"WARNING\",\"reason\":\" \"}")).andExpect(status().isBadRequest());
		// 이용 제한은 최종 확인(confirmed) 없이는 적용되지 않는다
		asAdmin(post(path).content("{\"action\":\"SUSPENDED\",\"reason\":\"반복 욕설\"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("REPORT_400_03"));
		assertThat(jdbc.queryForObject("select account_status from users where user_id = ?", String.class, member.getId()))
			.isEqualTo("ACTIVE");

		asAdmin(post(path).content("{\"action\":\"WARNING\",\"reason\":\"주의\"}")).andExpect(status().isOk());
		asAdmin(post(path).content("{\"action\":\"SUSPENDED\",\"reason\":\"반복 욕설\",\"confirmed\":true}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.type").value("SUSPENDED"))
			.andExpect(jsonPath("$.data.before").value("{\"accountStatus\":\"ACTIVE\"}"))
			.andExpect(jsonPath("$.data.after").value("{\"accountStatus\":\"SUSPENDED\"}"))
			.andExpect(jsonPath("$.data.actorId").value(admin.getId().toString()));
		em.flush();
		assertThat(jdbc.queryForObject("select account_status from users where user_id = ?", String.class, member.getId()))
			.isEqualTo("SUSPENDED");
		// 사유가 담긴 필수 운영 안내가 제재 회원에게도 간다(처리한 운영진은 알리지 않는다)
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'OPERATION_NOTICE' and reason = '반복 욕설' and actor_id is null",
				member.getId())).isEqualTo(1);
		// 이미 제한된 회원에게 같은 조치를 또 하면 거절
		asAdmin(post(path).content("{\"action\":\"SUSPENDED\",\"reason\":\"또\",\"confirmed\":true}")).andExpect(status().isConflict());
		// 운영진은 제재할 수 없다
		asAdmin(post("/api/admin/users/" + admin.getId() + "/sanctions").content("{\"action\":\"WARNING\",\"reason\":\"x\"}"))
			.andExpect(status().isForbidden());

		String release = "/api/admin/users/" + member.getId() + "/sanctions/release";
		asAdmin(post(release).content("{\"reason\":\" \"}")).andExpect(status().isBadRequest());
		asAdmin(post(release).content("{\"reason\":\"소명 확인\"}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.type").value("RELEASE"))
			.andExpect(jsonPath("$.data.before").value("{\"accountStatus\":\"SUSPENDED\"}"))
			.andExpect(jsonPath("$.data.after").value("{\"accountStatus\":\"ACTIVE\"}"));
		em.flush();
		assertThat(jdbc.queryForObject("select account_status from users where user_id = ?", String.class, member.getId()))
			.isEqualTo("ACTIVE");
		assertThat(jdbc.queryForObject("select restriction_reason from users where user_id = ?", String.class, member.getId()))
			.isNull();
		asAdmin(post(release).content("{\"reason\":\"또\"}")).andExpect(status().isConflict());
		// 회원 상세의 제재 이력과 통합 이력 필터
		asAdmin(get("/api/admin/members/" + member.getId())).andExpect(jsonPath("$.data.sanctions.length()").value(3))
			.andExpect(jsonPath("$.data.sanctions[0].type").value("RELEASE"));
		asAdmin(get("/api/admin/audit-log").param("targetType", "PROFILE").param("actionType", "RELEASE"))
			.andExpect(jsonPath("$.data.items.length()").value(1));
	}

	// ---- 서비스·팀·컬렉션(Q299~307) ----

	@Test
	void assetListsSeparateMakerOperationStatusFromSanctionAndTeamProfileFromOwnedAssets() throws Exception {
		long svc = createService(member, "https://example.com/ad-s1").getId();
		long stopped = createService(other, "https://example.com/ad-s2").getId();
		long team = createTeam(member, "ad-t1");
		long teamSvc = createTeamService(team, member, "https://example.com/ad-s3").getId();
		em.flush();
		jdbc.update("update services set availability_status = 'UNAVAILABLE', unavailable_reason = '점검' where service_id = ?", stopped);
		jdbc.update("update services set visibility_status = 'HIDDEN', hidden_reason = '운영 검토' where service_id = ?", svc);
		long category = jdbc.queryForObject("select category_id from categories order by sort_order limit 1", Long.class);
		jdbc.update("insert into service_categories (service_id, category_id, sort_order) values (?, ?, 1)", svc, category);
		em.clear();

		// 운영 중지(제작자)와 제재(운영진 비공개)는 서로 다른 필드다
		asAdmin(get("/api/admin/services").param("availability", "UNAVAILABLE")).andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].id").value(stopped))
			.andExpect(jsonPath("$.data.items[0].visibility").value("PUBLIC"))
			.andExpect(jsonPath("$.data.items[0].unavailableReason").value("점검"));
		asAdmin(get("/api/admin/services").param("visibility", "HIDDEN")).andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].id").value(svc))
			.andExpect(jsonPath("$.data.items[0].availability").value("AVAILABLE"))
			.andExpect(jsonPath("$.data.items[0].categories.length()").value(1));
		asAdmin(get("/api/admin/services").param("categoryId", String.valueOf(category)))
			.andExpect(jsonPath("$.data.items.length()").value(1));
		asAdmin(get("/api/admin/services").param("q", "ad_other")).andExpect(jsonPath("$.data.items[0].id").value(stopped))
			.andExpect(jsonPath("$.data.items[0].owner.kind").value("USER"));
		asAdmin(get("/api/admin/services").param("q", "ad-t1")).andExpect(jsonPath("$.data.items[0].id").value(teamSvc))
			.andExpect(jsonPath("$.data.items[0].owner.kind").value("TEAM"));

		// 팀 프로필 제재는 팀 행에만 적용되고 소유 서비스의 공개 상태는 바뀌지 않는다
		asAdmin(post("/api/admin/reports/TEAM/" + team + "/actions").content("{\"action\":\"HIDE\",\"reason\":\"팀 소개 위반\"}"))
			.andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select visibility_status from services where service_id = ?", String.class, teamSvc))
			.isEqualTo("PUBLIC");
		asAdmin(get("/api/admin/teams").param("visibility", "HIDDEN")).andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].serviceCount").value(1));
		asAdmin(get("/api/admin/teams/" + team)).andExpect(jsonPath("$.data.members[0].role").value("OWNER"))
			.andExpect(jsonPath("$.data.services[0].visibility").value("PUBLIC"));
		// 팀은 삭제 조치 대상이 아니다
		asAdmin(post("/api/admin/reports/TEAM/" + team + "/actions").content("{\"action\":\"DELETE\",\"reason\":\"x\",\"confirmed\":true}"))
			.andExpect(status().isConflict());
		// 서비스 일반 정보를 운영진이 고치는 API는 없다
		asAdmin(put("/api/admin/services/" + svc).content("{\"name\":\"바꿈\"}")).andExpect(status().is4xxClientError());
		assertThat(jdbc.queryForObject("select name from services where service_id = ?", String.class, svc)).isEqualTo("테스트 서비스");

		long collection = jdbc.queryForObject("""
				insert into collections (owner_user_id, title, summary, visibility) values (?, '내 모음', '요약', 'PUBLIC')
				returning collection_id""", Long.class, member.getId());
		jdbc.update("insert into collection_items (collection_id, service_id, position) values (?, ?, 1)", collection, svc);
		asAdmin(get("/api/admin/collections").param("q", "내 모음")).andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].itemCount").value(1))
			.andExpect(jsonPath("$.data.items[0].owner.name").value("닉네임_ad_member"));
		asAdmin(get("/api/admin/collections/" + collection)).andExpect(jsonPath("$.data.services[0].id").value(String.valueOf(svc)));
		asAdmin(get("/api/admin/collections").param("moderation", "HIDDEN")).andExpect(jsonPath("$.data.items.length()").value(0));
	}

	@Test
	void permanentDeletionShowsImpactAndRequiresFinalConfirmation() throws Exception {
		long svc = createService(member, "https://example.com/ad-del").getId();
		em.flush();
		jdbc.update("insert into service_reactions (user_id, service_id, reaction_type) values (?, ?, 'LIKE')", other.getId(), svc);
		em.clear();
		String target = "/api/admin/reports/SERVICE/" + svc;
		asAdmin(get(target + "/delete-impact")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.deletable").value(true))
			.andExpect(jsonPath("$.data.items[?(@.label == '좋아요·저장')].count").value(1));
		// 확인 없이 삭제 요청하면 거절되고 서비스는 남는다
		asAdmin(post(target + "/actions").content("{\"action\":\"DELETE\",\"reason\":\"위반\"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("REPORT_400_03"));
		asAdmin(post(target + "/actions").content("{\"action\":\"DELETE\",\"reason\":\"위반\",\"confirmed\":false}"))
			.andExpect(status().isBadRequest());
		assertThat(count("select count(*) from services where service_id = ?", svc)).isEqualTo(1);
		asAdmin(post(target + "/actions").content("{\"action\":\"DELETE\",\"reason\":\"위반\",\"confirmed\":true}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.before").value(org.hamcrest.Matchers.containsString("PUBLIC")))
			.andExpect(jsonPath("$.data.after").value(org.hamcrest.Matchers.containsString("\"deleted\":true")));
		assertThat(count("select count(*) from services where service_id = ?", svc)).isZero();
		asAdmin(get("/api/admin/reports/PROFILE/" + member.getId() + "/delete-impact")).andExpect(jsonPath("$.data.deletable").value(false));
	}

	// ---- 통합 신고(Q308~317) ----

	@Test
	void unifiedReportQueueGroupsByTargetWithStatusPriorityAndHidesReporters() throws Exception {
		long svc = createService(member, "https://example.com/ad-rp").getId();
		long post = newPost(member, "USER", "신고 글");
		long opinion = newOpinion(post, other, "의견 본문");
		long post2 = newPost(other, "USER", "다른 글");
		em.flush();
		List<User> reporters = List.of(createUser("ad_r1"), createUser("ad_r2"), createUser("ad_r3"));
		em.flush();
		for (User r : reporters) {
			jdbc.update("""
					insert into reports (reporter_id, target_type, target_key, target_post_id, reason_code)
					values (?, 'COMMUNITY_POST', ?, ?, 'SPAM_ADVERTISING')""", r.getId(), String.valueOf(post), post);
		}
		jdbc.update("""
				insert into reports (reporter_id, target_type, target_key, target_opinion_id, reason_code)
				values (?, 'COMMUNITY_OPINION', ?, ?, 'ABUSE')""", reporters.get(0).getId(), String.valueOf(opinion), opinion);
		jdbc.update("""
				insert into reports (reporter_id, target_type, target_key, target_post_id, reason_code)
				values (?, 'COMMUNITY_POST', ?, ?, 'OTHER')""", reporters.get(0).getId(), String.valueOf(post2), post2);
		jdbc.update("""
				insert into reports (reporter_id, target_type, target_key, target_service_id, reason_code)
				values (?, 'SERVICE', ?, ?, 'UNREACHABLE')""", reporters.get(0).getId(), String.valueOf(svc), svc);
		// 임시 비공개 + 미처리인 대상이 가장 앞에 온다
		jdbc.update("update community_posts set visibility_status = 'TEMP_HIDDEN' where post_id = ?", post2);
		em.clear();

		// 소통터 게시글·의견은 4명이 넘어도 자동 숨김이 아니라 운영진 대기열에만 있다
		asAdmin(get("/api/admin/reports")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.groups.items.length()").value(4))
			.andExpect(jsonPath("$.data.groups.items[0].target.targetId").value(String.valueOf(post2)))
			.andExpect(jsonPath("$.data.groups.items[0].temporarilyHidden").value(true))
			.andExpect(jsonPath("$.data.groups.items[0].status").value("WAITING"))
			.andExpect(jsonPath("$.data.pendingCount").value(6));
		assertThat(jdbc.queryForObject("select visibility_status from community_posts where post_id = ?", String.class, post))
			.isEqualTo("PUBLIC");
		asAdmin(get("/api/admin/reports").param("type", "COMMUNITY_OPINION")).andExpect(jsonPath("$.data.groups.items.length()").value(1))
			.andExpect(jsonPath("$.data.groups.items[0].title").value("의견"));

		String postRef = "/api/admin/reports/COMMUNITY_POST/" + post;
		String detail = asAdmin(get(postRef)).andExpect(jsonPath("$.data.reportCount").value(3))
			.andExpect(jsonPath("$.data.reasons[0].reason").value("SPAM_ADVERTISING"))
			.andExpect(jsonPath("$.data.status").value("WAITING")).andReturn().getResponse().getContentAsString();
		assertThat(detail).doesNotContain("reporter");
		// 검토 시작 -> 검토 중, 조치 -> 처리 완료
		asAdmin(post(postRef + "/review")).andExpect(status().isOk());
		asAdmin(get("/api/admin/reports").param("status", "REVIEWING")).andExpect(jsonPath("$.data.groups.items.length()").value(1))
			.andExpect(jsonPath("$.data.groups.items[0].status").value("REVIEWING"))
			.andExpect(jsonPath("$.data.reviewingCount").value(1));
		asAdmin(get("/api/admin/reports").param("status", "WAITING")).andExpect(jsonPath("$.data.groups.items.length()").value(3));
		asAdmin(post(postRef + "/actions").content("{\"action\":\"HIDE\",\"reason\":\"스팸 확인\"}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.target.targetType").value("COMMUNITY_POST"))
			.andExpect(jsonPath("$.data.before").value(org.hamcrest.Matchers.containsString("\"openReports\":3")))
			.andExpect(jsonPath("$.data.after").value(org.hamcrest.Matchers.containsString("HIDDEN")));
		em.flush();
		asAdmin(get("/api/admin/reports").param("status", "DONE")).andExpect(jsonPath("$.data.groups.items.length()").value(1))
			.andExpect(jsonPath("$.data.groups.items[0].status").value("DONE"));
		asAdmin(get(postRef)).andExpect(jsonPath("$.data.status").value("DONE")).andExpect(jsonPath("$.data.actions.length()").value(1));
		// 작성자에게 필수 운영 안내(사유 포함)가 가고, 신고자 정보는 담기지 않는다
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'OPERATION_NOTICE' and reason = '스팸 확인'",
				member.getId())).isEqualTo(1);
		asAdmin(get("/api/admin/reports").param("status", "BOGUS")).andExpect(status().isBadRequest());
		// 게시글만 숨겨졌고 첨부된 원본 서비스는 영향이 없다
		assertThat(jdbc.queryForObject("select visibility_status from services where service_id = ?", String.class, svc))
			.isEqualTo("PUBLIC");
	}

	// ---- 소통터 관리(Q318~327) ----

	@Test
	void communityManagementListsOpinionsVotesAndLaunchResultsReadOnly() throws Exception {
		long dev = newPost(member, "DEVELOPER", "개발자 글");
		long suggestion = newPost(other, "SUGGESTION", "건의");
		long op1 = newOpinion(dev, other, "좋아요");
		newOpinion(dev, admin, "의견2");
		for (String choice : List.of("YES", "YES", "NO")) {
			User voter = createUser("ad_v" + voteSeq++);
			em.flush();
			jdbc.update("insert into community_votes (post_id, user_id, choice) values (?, ?, ?)", dev, voter.getId(), choice);
		}
		jdbc.update("insert into community_launch_subscriptions (post_id, user_id) values (?, ?)", dev, other.getId());
		jdbc.update("insert into community_launches (post_id, message, recipient_count, sent_by) values (?, '출시했어요', 1, ?)", dev, member.getId());
		em.clear();

		asAdmin(get("/api/admin/community/posts").param("board", "DEVELOPER")).andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].opinionCount").value(2))
			.andExpect(jsonPath("$.data.items[0].authorNickname").value("닉네임_ad_member"));
		asAdmin(get("/api/admin/community/posts").param("q", "건의")).andExpect(jsonPath("$.data.items[0].suggestionStatus").value("RECEIVED"));
		asAdmin(get("/api/admin/community/posts").param("board", "BOGUS")).andExpect(status().isBadRequest());
		asAdmin(get("/api/admin/community/posts/" + dev + "/opinions")).andExpect(jsonPath("$.data.items.length()").value(2));
		// 투표 집계는 조회만 되고 개인별 선택은 응답에 없다
		String insights = asAdmin(get("/api/admin/community/posts/" + dev + "/insights")).andExpect(jsonPath("$.data.votes.yes").value(2))
			.andExpect(jsonPath("$.data.votes.no").value(1)).andExpect(jsonPath("$.data.votes.total").value(3))
			.andExpect(jsonPath("$.data.subscribers").value(1))
			.andExpect(jsonPath("$.data.launch.recipientCount").value(1))
			.andExpect(jsonPath("$.data.launch.message").value("출시했어요")).andReturn().getResponse().getContentAsString();
		assertThat(insights).doesNotContain("userId").doesNotContain("voter");
		asAdmin(get("/api/admin/community/launches")).andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].postTitle").value("개발자 글"));
		// 득표 수 수정·대리 발송 API는 없다
		asAdmin(put("/api/admin/community/posts/" + dev + "/votes").content("{\"yes\":100}")).andExpect(status().is4xxClientError());
		asAdmin(post("/api/admin/community/posts/" + dev + "/launch")).andExpect(status().is4xxClientError());
		assertThat(count("select count(*) from community_votes where post_id = ?", dev)).isEqualTo(3);
		assertThat(count("select count(*) from community_launches")).isEqualTo(1);

		// 의견 숨김·삭제는 작성자에게 필수 안내를 보내고 전후 상태를 남긴다
		asAdmin(put("/api/admin/community/opinions/" + op1 + "/hidden").content("{\"hidden\":true,\"reason\":\"욕설\"}"))
			.andExpect(status().isOk());
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'OPERATION_NOTICE'", other.getId()))
			.isEqualTo(1);
		asAdmin(post("/api/admin/community/opinions/" + op1 + "/delete").content("{\"reason\":\" \"}")).andExpect(status().isBadRequest());
		asAdmin(post("/api/admin/community/opinions/" + op1 + "/delete").content("{\"reason\":\"운영 정책 위반\"}")).andExpect(status().isOk());
		assertThat(count("select count(*) from community_opinions where opinion_id = ?", op1)).isZero();
		asAdmin(post("/api/admin/community/opinions/" + op1 + "/delete").content("{\"reason\":\"또\"}")).andExpect(status().isNotFound());
		asAdmin(get("/api/admin/audit-log").param("targetType", "COMMUNITY_OPINION").param("actionType", "DELETE"))
			.andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].before").value("{\"visibility\":\"HIDDEN\"}"))
			.andExpect(jsonPath("$.data.items[0].after").value("{\"deleted\":true}"));

		// 전체·개별 의견 강제 비활성화와 공식 답변, 설정 조회
		asAdmin(put("/api/admin/community/settings/opinions-disabled").content("{\"disabled\":true}")).andExpect(status().isOk());
		asAdmin(get("/api/admin/community/settings")).andExpect(jsonPath("$.data.opinionsDisabled").value(true));
		asAdmin(put("/api/admin/community/posts/" + dev + "/opinions-disabled").content("{\"disabled\":true}")).andExpect(status().isOk());
		asAdmin(put("/api/admin/community/suggestions/" + suggestion + "/status").content("{\"status\":\"REVIEWING\"}"))
			.andExpect(status().isOk());
		asAdmin(put("/api/admin/community/suggestions/" + suggestion + "/answer").content("{\"content\":\"검토할게요\"}"))
			.andExpect(status().isOk());
		asAdmin(get("/api/admin/audit-log").param("actionType", "SUGGESTION_REVIEWING"))
			.andExpect(jsonPath("$.data.items[0].before").value("{\"suggestionStatus\":\"RECEIVED\"}"))
			.andExpect(jsonPath("$.data.items[0].after").value("{\"suggestionStatus\":\"REVIEWING\"}"));
		asAdmin(get("/api/admin/audit-log").param("actionType", "GLOBAL_OPINIONS_DISABLE"))
			.andExpect(jsonPath("$.data.items[0].before").value("{\"opinionsDisabled\":false}"));
	}

	// ---- 카테고리·태그·캠페인(Q328~335) ----

	@Test
	void taxonomyShowsRealCountsAndFrequenciesAndHasNoEditingEndpoints() throws Exception {
		long a = createService(member, "https://example.com/ad-tag1").getId();
		long b = createService(other, "https://example.com/ad-tag2").getId();
		em.flush();
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", b);
		long category = jdbc.queryForObject("select category_id from categories order by sort_order limit 1", Long.class);
		jdbc.update("insert into service_categories (service_id, category_id, sort_order) values (?, ?, 1), (?, ?, 1)", a, category, b, category);
		long common = jdbc.queryForObject("insert into tags (name, normalized_name) values ('공통', 'ad-common') returning tag_id", Long.class);
		long rare = jdbc.queryForObject("insert into tags (name, normalized_name) values ('희귀', 'ad-rare') returning tag_id", Long.class);
		jdbc.update("insert into service_tags (service_id, tag_id, sort_order) values (?, ?, 1), (?, ?, 1), (?, ?, 2)", a, common, b, common, a, rare);
		em.clear();

		asAdmin(get("/api/admin/taxonomy/categories")).andExpect(jsonPath("$.data.categories[0].services").value(2))
			.andExpect(jsonPath("$.data.categories[0].publicServices").value(1)).andExpect(jsonPath("$.data.totalServices").value(2));
		// 공개 서비스 빈도 -> 전체 빈도 순. 공통(공개 1, 전체 2)과 희귀(공개 1, 전체 1) 중 전체가 많은 쪽이 앞
		asAdmin(get("/api/admin/taxonomy/tags")).andExpect(jsonPath("$.data.items[0].name").value("공통"))
			.andExpect(jsonPath("$.data.items[0].services").value(2)).andExpect(jsonPath("$.data.items[0].publicServices").value(1))
			.andExpect(jsonPath("$.data.items[1].name").value("희귀"));
		asAdmin(get("/api/admin/taxonomy/tags").param("q", "rare")).andExpect(jsonPath("$.data.items.length()").value(1));
		asAdmin(get("/api/admin/taxonomy/tags/" + common + "/services")).andExpect(jsonPath("$.data.items.length()").value(2));
		// 카테고리 추가·삭제·태그 병합·순위 편집은 없다
		asAdmin(post("/api/admin/taxonomy/categories").content("{\"name\":\"새\"}")).andExpect(status().is4xxClientError());
		asAdmin(delete("/api/admin/taxonomy/categories/" + category)).andExpect(status().is4xxClientError());
		asAdmin(post("/api/admin/taxonomy/tags/merge").content("{\"from\":1,\"to\":2}")).andExpect(status().is4xxClientError());
		asAdmin(put("/api/admin/taxonomy/tags/" + common + "/rank").content("{\"rank\":1}")).andExpect(status().is4xxClientError());
	}

	@Test
	void campaignAdminActionsAreRecordedInTheOperatorHistory() throws Exception {
		long svc = createService(member, "https://example.com/ad-camp").getId();
		em.flush();
		em.clear();
		String created = asMember(post("/api/campaigns").content("{\"targetType\":\"SERVICE\",\"targetId\":\"" + svc
				+ "\",\"name\":\"악성\",\"channel\":\"SNS\"}"), member).andExpect(status().isCreated()).andReturn()
			.getResponse().getContentAsString();
		long id = ((Number) JsonPath.read(created, "$.data.id")).longValue();
		asAdmin(get("/api/admin/campaigns")).andExpect(jsonPath("$.data[0].name").value("악성"));
		asAdmin(post("/api/admin/campaigns/" + id + "/disable").content("{\"reason\":\"악성 홍보\"}")).andExpect(status().isOk());
		asAdmin(get("/api/admin/audit-log").param("targetType", "CAMPAIGN")).andExpect(jsonPath("$.data.items[0].type").value("CAMPAIGN_DISABLE"))
			.andExpect(jsonPath("$.data.items[0].before").value("{\"scope\":\"CAMPAIGN\",\"adminDisabled\":false}"))
			.andExpect(jsonPath("$.data.items[0].after").value("{\"scope\":\"CAMPAIGN\",\"adminDisabled\":true}"));
		// 정상 서비스는 그대로이고, 제작자는 운영진이 막은 캠페인을 직접 켤 수 없다
		assertThat(jdbc.queryForObject("select visibility_status from services where service_id = ?", String.class, svc)).isEqualTo("PUBLIC");
		asMember(put("/api/campaigns/" + id + "/active").content("{\"active\":true}"), member).andExpect(status().is4xxClientError());
	}

	// ---- 공지사항(Q336~343) ----

	@Test
	void noticesAreWrittenByAdminsReadByEveryoneAndNotifyOnlyOnceAtCreation() throws Exception {
		User muted = createUser("ad_muted");
		User suspended = createUser("ad_susp2");
		em.flush();
		jdbc.update("insert into notification_preferences (user_id, notification_type, enabled) values (?, 'NOTICE_GENERAL', false)", muted.getId());
		jdbc.update("update users set account_status = 'SUSPENDED' where user_id = ?", suspended.getId());
		em.clear();
		long users = count("select count(*) from users");

		// 작성은 운영진만
		asMember(post("/api/admin/notices").content("{\"kind\":\"GENERAL\",\"title\":\"t\",\"body\":\"b\"}"), member).andExpect(status().isForbidden());
		asAdmin(post("/api/admin/notices").content("{\"kind\":\"GENERAL\",\"title\":\" \",\"body\":\"b\"}")).andExpect(status().isBadRequest());
		asAdmin(post("/api/admin/notices").content("{\"kind\":\"SALE\",\"title\":\"t\",\"body\":\"b\"}")).andExpect(status().isBadRequest());

		// 알림 없이 올린 공지는 알림이 없다
		long plain = JsonPath.<Integer>read(asAdmin(post("/api/admin/notices").content("{\"kind\":\"UPDATE\",\"title\":\"업데이트\",\"body\":\"내용\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.notifyMode").value("NONE")).andReturn().getResponse().getContentAsString(), "$.data.id");
		assertThat(count("select count(*) from notifications where notification_type in ('NOTICE_GENERAL', 'OPERATION_NOTICE')")).isZero();

		// 일반 공지 알림: 끈 회원·제재 회원·작성 운영진은 제외
		long general = JsonPath.<Integer>read(asAdmin(post("/api/admin/notices")
			.content("{\"kind\":\"GENERAL\",\"title\":\"일반 공지\",\"body\":\"본문\",\"pinned\":true,\"notifyMode\":\"GENERAL\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.pinned").value(true))
			.andExpect(jsonPath("$.data.notifiedCount").value(users - 3)).andReturn().getResponse().getContentAsString(), "$.data.id");
		assertThat(count("select count(*) from notifications where notification_type = 'NOTICE_GENERAL' and target_ref_id = ?", general))
			.isEqualTo(users - 3);
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'NOTICE_GENERAL'", muted.getId())).isZero();
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'NOTICE_GENERAL'", suspended.getId())).isZero();
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'NOTICE_GENERAL'", member.getId())).isEqualTo(1);

		// 필수 운영 안내는 끈 회원·제재 회원에게도 간다
		long operation = JsonPath.<Integer>read(asAdmin(post("/api/admin/notices")
			.content("{\"kind\":\"MAINTENANCE\",\"title\":\"점검 안내\",\"body\":\"새벽 점검\",\"notifyMode\":\"OPERATION\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.notifiedCount").value(users - 1)).andReturn().getResponse().getContentAsString(), "$.data.id");
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'OPERATION_NOTICE'", muted.getId())).isEqualTo(1);
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'OPERATION_NOTICE'", suspended.getId())).isEqualTo(1);

		// 수정·고정 변경으로는 알림을 다시 보내지 않는다
		long notifications = count("select count(*) from notifications");
		asAdmin(put("/api/admin/notices/" + general).content("{\"kind\":\"UPDATE\",\"title\":\"고친 제목\",\"body\":\"고친 본문\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("고친 제목"))
			.andExpect(jsonPath("$.data.notifyMode").value("GENERAL"));
		asAdmin(put("/api/admin/notices/" + general + "/pin").content("{\"pinned\":false}")).andExpect(status().isOk());
		asAdmin(put("/api/admin/notices/" + general + "/pin").content("{\"pinned\":true}")).andExpect(status().isOk());
		assertThat(count("select count(*) from notifications")).isEqualTo(notifications);
		// 수정 요청 본문에 알림 지시를 넣어도 무시된다
		asAdmin(put("/api/admin/notices/" + plain).content("{\"kind\":\"GENERAL\",\"title\":\"또\",\"body\":\"b\",\"notifyMode\":\"OPERATION\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.notifyMode").value("NONE"));
		assertThat(count("select count(*) from notifications")).isEqualTo(notifications);

		// 공개 목록·상세(비로그인): 고정이 먼저
		mvc.perform(get("/api/notices")).andExpect(status().isOk()).andExpect(jsonPath("$.data.items.length()").value(3))
			.andExpect(jsonPath("$.data.items[0].id").value(general));
		mvc.perform(get("/api/notices/" + operation)).andExpect(status().isOk()).andExpect(jsonPath("$.data.kind").value("MAINTENANCE"))
			.andExpect(jsonPath("$.data.body").value("새벽 점검"));
		mvc.perform(get("/api/notices/999999")).andExpect(status().isNotFound());

		// 알림을 눌렀을 때: 공지가 있으면 열리고, 삭제되면 열리지 않는다
		long notificationId = jdbc.queryForObject("select notification_id from notifications where recipient_id = ? and notification_type = 'NOTICE_GENERAL'", Long.class, member.getId());
		mvc.perform(get("/api/notifications/" + notificationId + "/access").with(as(member, "ROLE_USER"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.accessible").value(true));
		asAdmin(post("/api/admin/notices/" + general + "/delete").content("{\"reason\":\" \"}")).andExpect(status().isBadRequest());
		asAdmin(post("/api/admin/notices/" + general + "/delete").content("{\"reason\":\"잘못 올림\"}")).andExpect(status().isOk());
		mvc.perform(get("/api/notifications/" + notificationId + "/access").with(as(member, "ROLE_USER"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.accessible").value(false));
		mvc.perform(get("/api/notices/" + general)).andExpect(status().isNotFound());
		asAdmin(post("/api/admin/notices/" + general + "/delete").content("{\"reason\":\"또\"}")).andExpect(status().isNotFound());
		// 작성·수정·삭제 이력
		asAdmin(get("/api/admin/audit-log").param("targetType", "NOTICE").param("actionType", "NOTICE_DELETE"))
			.andExpect(jsonPath("$.data.items.length()").value(1))
			.andExpect(jsonPath("$.data.items[0].reason").value("잘못 올림"));
	}

	// ---- 조치 이력 불변(Q347~349, AUD-11) ----

	@Test
	void actionHistoryCannotBeChangedOrDeletedThroughApiOrDatabase() throws Exception {
		asAdmin(post("/api/admin/users/" + member.getId() + "/sanctions").content("{\"action\":\"WARNING\",\"reason\":\"기록\"}"))
			.andExpect(status().isOk());
		long id = jdbc.queryForObject("select moderation_action_id from moderation_actions where target_key = ?", Long.class, member.getId().toString());
		// 이력 수정·삭제 API가 없다
		asAdmin(put("/api/admin/audit-log/" + id).content("{\"reason\":\"조작\"}")).andExpect(status().is4xxClientError());
		asAdmin(delete("/api/admin/audit-log/" + id)).andExpect(status().is4xxClientError());
		asAdmin(delete("/api/admin/moderation-actions/" + id)).andExpect(status().is4xxClientError());
		asAdmin(post("/api/admin/audit-log").content("{}")).andExpect(status().is4xxClientError());

		// DB 수준에서도 기록된 내용의 수정·삭제는 거절된다
		rejects("update moderation_actions set reason = '조작' where moderation_action_id = ?", id);
		rejects("update moderation_actions set after_state = null, before_state = 'x' where moderation_action_id = ?", id);
		rejects("update moderation_actions set actor_id = '" + other.getId() + "' where moderation_action_id = ?", id);
		rejects("update moderation_actions set created_at = now() - interval '1 day' where moderation_action_id = ?", id);
		rejects("delete from moderation_actions where moderation_action_id = ?", id);
		assertThat(jdbc.queryForObject("select reason from moderation_actions where moderation_action_id = ?", String.class, id)).isEqualTo("기록");

		// 운영진 계정이 사라질 때 외래키가 참조를 비우는 것은 허용된다(기록 자체는 남는다)
		jdbc.update("delete from users where user_id = ?", admin.getId());
		assertThat(jdbc.queryForObject("select actor_id from moderation_actions where moderation_action_id = ?", UUID.class, id)).isNull();
		assertThat(jdbc.queryForObject("select reason from moderation_actions where moderation_action_id = ?", String.class, id)).isEqualTo("기록");
	}

	// ---- 제재 이의 제기 경로가 일반 권한을 우회하지 않는지(Q356) ----

	@Test
	void sanctionAppealPathDoesNotGrantAdminOrOtherMembersAccess() throws Exception {
		asAdmin(post("/api/admin/users/" + member.getId() + "/sanctions").content("{\"action\":\"SUSPENDED\",\"reason\":\"위반\",\"confirmed\":true}"))
			.andExpect(status().isOk());
		em.flush();
		long othersInquiry = jdbc.queryForObject("insert into inquiries (author_id, kind, title, body) values (?, 'BUG', '남의 문의', '내용') returning inquiry_id",
				Long.class, other.getId());

		// 제한적 이의 제기는 된다
		asMember(get("/api/me/sanction"), member).andExpect(status().isOk());
		long appeal = Long.parseLong(String.valueOf((Object) JsonPath.read(asMember(post("/api/me/sanction/appeals").content("{\"body\":\"억울해요\"}"), member)
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.id")));
		// 하지만 운영진 API·다른 회원의 문의·일반 문의·소통터 글쓰기는 열리지 않는다
		for (String path : ADMIN_GETS) {
			asMember(get(path), member).andExpect(status().isForbidden());
		}
		asMember(get("/api/inquiries/" + othersInquiry), member).andExpect(status().is4xxClientError());
		asMember(get("/api/me/sanction/appeals/" + othersInquiry), member).andExpect(status().isNotFound());
		asMember(post("/api/inquiries").content("{\"kind\":\"BUG\",\"title\":\"일반 문의\",\"body\":\"내용\",\"attachmentIds\":[]}"), member)
			.andExpect(status().isForbidden());
		asMember(post("/api/community/posts").content("{\"board\":\"USER\",\"title\":\"글\",\"body\":\"본문\"}"), member)
			.andExpect(status().isForbidden());
		// 운영진은 이의 제기를 내부 문의로 처리한다(내용 열람은 운영진만)
		asAdmin(get("/api/admin/inquiries/" + appeal)).andExpect(status().isOk());
		asMember(get("/api/admin/inquiries/" + appeal), member).andExpect(status().isForbidden());
		asAdmin(post("/api/admin/inquiries/" + appeal + "/start")).andExpect(status().isOk());
		asAdmin(post("/api/admin/inquiries/" + appeal + "/answer").content("{\"content\":\"확인했어요\"}")).andExpect(status().isOk());
		asAdmin(get("/api/admin/audit-log").param("targetType", "INQUIRY")).andExpect(jsonPath("$.data.items.length()").value(2))
			.andExpect(jsonPath("$.data.items[0].type").value("INQUIRY_ANSWER"))
			.andExpect(jsonPath("$.data.items[0].before").value("{\"status\":\"IN_PROGRESS\"}"))
			.andExpect(jsonPath("$.data.items[0].after").value("{\"status\":\"ANSWERED\"}"));
		assertThat(jdbc.queryForObject("select account_status from users where user_id = ?", String.class, member.getId()))
			.isEqualTo("SUSPENDED");
	}

}
