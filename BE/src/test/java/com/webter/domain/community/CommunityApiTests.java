package com.webter.domain.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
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
import com.webter.domain.upload.service.ImageVerifier;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 소통터 게시글·공감·관련 서비스 첨부·투표·의견·수동 출시 알림·공개 건의와 신고 연결을 확인한다. 각 테스트는 롤백된다.
class CommunityApiTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@MockitoBean
	ImageVerifier images;

	User author;

	User fan;

	User other;

	User admin;

	@BeforeEach
	void setUp() {
		author = createUser("cm_author");
		fan = createUser("cm_fan");
		other = createUser("cm_other");
		admin = createUser("cm_admin");
		em.flush();
		jdbc.update("update users set role = 'ADMIN' where user_id = ?", admin.getId());
		em.clear();
		when(images.isOwnUrl(anyString())).thenAnswer(inv -> ((String) inv.getArgument(0)).startsWith("https://img.test/"));
	}

	static RequestPostProcessor as(User user) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList(user.getRole().name().equals("ADMIN") ? "ROLE_ADMIN" : "ROLE_USER")));
	}

	RequestPostProcessor asAdmin() {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(admin.getId()), null,
				AuthorityUtils.createAuthorityList("ROLE_ADMIN")));
	}

	String body(String board, String title) {
		return "{\"board\":\"" + board + "\",\"title\":\"" + title + "\",\"body\":\"본문\"}";
	}

	long newPost(User by, String board, String title) throws Exception {
		String res = mvc.perform(post("/api/community/posts").with(as(by)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body(board, title))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return Long.parseLong(JsonPath.read(res, "$.data.id"));
	}

	ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder, User by)
			throws Exception {
		return mvc.perform(builder.with(as(by)).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	long count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	// ---- 게시글 공통 ----

	@Test
	void anyoneReadsButOnlyMembersWriteWithPersonalNameAndValidatedInput() throws Exception {
		mvc.perform(post("/api/community/posts").with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(body("USER", "비회원 글"))).andExpect(status().isUnauthorized());
		long id = newPost(author, "USER", "원하는 서비스");
		// 비회원 열람(목록·상세)
		mvc.perform(get("/api/community/posts").param("board", "USER"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[0].title").value("원하는 서비스"))
			.andExpect(jsonPath("$.data.items[0].author.handle").value("cm_author"));
		mvc.perform(get("/api/community/posts/" + id))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.body").value("본문"))
			.andExpect(jsonPath("$.data.opinionEnabled").value(true))
			.andExpect(jsonPath("$.data.viewerIsAuthor").value(false));

		// 제목 60자 / 본문 5000자 / 이미지 5장 / 게시판 필수
		mvc.perform(post("/api/community/posts").with(as(author)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(body("USER", "가".repeat(61)))).andExpect(status().isBadRequest());
		mvc.perform(post("/api/community/posts").with(as(author)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(body("USER", "가".repeat(60)))).andExpect(status().isCreated());
		mvc.perform(post("/api/community/posts").with(as(author)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"board\":\"USER\",\"title\":\"긴 본문\",\"body\":\"" + "a".repeat(5001) + "\"}"))
			.andExpect(status().isBadRequest());
		List<String> six = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			six.add("\"https://img.test/uploads/" + i + ".png\"");
		}
		mvc.perform(post("/api/community/posts").with(as(author)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"board\":\"USER\",\"title\":\"사진\",\"images\":[" + String.join(",", six) + "]}"))
			.andExpect(status().isBadRequest());
		// To.제작자에는 외부 설문 링크를 쓸 수 없다
		mvc.perform(post("/api/community/posts").with(as(author)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"board\":\"USER\",\"title\":\"설문\",\"surveyUrl\":\"https://forms.example.com/a\"}"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMUNITY_400_03"));
		// 본인 소유가 아닌 이미지(사용 기록 없음)는 거절한다
		mvc.perform(post("/api/community/posts").with(as(author)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"board\":\"USER\",\"title\":\"남의 사진\",\"images\":[\"https://img.test/uploads/x.png\"]}"))
			.andExpect(status().isBadRequest());
		// 게시판 유형은 수정 요청으로 바꿀 수 없고 DB도 막는다
		org.assertj.core.api.Assertions
			.assertThatThrownBy(() -> jdbc.update("update community_posts set board = 'DEVELOPER' where post_id = ?", id))
			.isInstanceOf(org.springframework.dao.DataAccessException.class);
	}

	@Test
	void ownImagesAreAcceptedAndKeptAfterOwnerEdits() throws Exception {
		String url = "https://img.test/uploads/ok-1.png";
		jdbc.update("insert into image_upload_usage (object_key, user_id, image_url, size_bytes, retain_until) values (?,?,?,?, now() + interval '7 days')",
				"uploads/ok-1.png", author.getId(), url, 10);
		mvc.perform(post("/api/community/posts").with(as(author)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"board\":\"USER\",\"title\":\"사진 글\",\"images\":[\"" + url + "\"]}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.images[0]").value(url));
		// 다른 회원은 이 기록의 이미지를 쓸 수 없다
		mvc.perform(post("/api/community/posts").with(as(fan)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"board\":\"USER\",\"title\":\"도용\",\"images\":[\"" + url + "\"]}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void manyPostsInOneDayAreAllowed() throws Exception {
		for (int i = 1; i <= 7; i++) {
			newPost(author, i % 2 == 0 ? "USER" : "DEVELOPER", "글" + i);
		}
	}

	@Test
	void suspendedMembersCannotWriteOrReact() throws Exception {
		long id = newPost(author, "USER", "글");
		jdbc.update("update users set account_status = 'SUSPENDED' where user_id = ?", fan.getId());
		mvc.perform(post("/api/community/posts").with(as(fan)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(body("USER", "정지 회원"))).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMUNITY_403_01"));
		send(put("/api/community/posts/" + id + "/empathy"), fan).andExpect(status().isForbidden());
		send(put("/api/community/posts/" + id + "/opinions/mine").content("{\"content\":\"의견\"}"), fan)
			.andExpect(status().isForbidden());
		// 열람은 가능하다
		mvc.perform(get("/api/community/posts/" + id).with(as(fan))).andExpect(status().isOk());
	}

	@Test
	void searchAlsoMatchesPublicAuthorNicknamesWithOr() throws Exception {
		jdbc.update("update users set nickname = '김밥러' where user_id = ?", author.getId());
		jdbc.update("update users set nickname = '김밥집사장' where user_id = ?", fan.getId());
		newPost(author, "USER", "달력 앱");
		newPost(fan, "USER", "김밥 레시피");
		newPost(other, "USER", "무관한 글");
		// 제목·본문 일치 또는 작성자 닉네임 일치
		mvc.perform(get("/api/community/posts").param("q", "김밥")).andExpect(jsonPath("$.data.items.length()").value(2));
		mvc.perform(get("/api/community/posts").param("q", "사장")).andExpect(jsonPath("$.data.items.length()").value(1));
		// 비공개 처리된 작성자의 닉네임으로는 찾을 수 없다(제목·본문 일치는 그대로)
		jdbc.update("update users set visibility_status = 'HIDDEN' where user_id = ?", author.getId());
		mvc.perform(get("/api/community/posts").param("q", "김밥")).andExpect(jsonPath("$.data.items.length()").value(1));
	}

	@Test
	void listSupportsSearchSortAndCursor() throws Exception {
		long a = newPost(author, "USER", "달력 앱");
		long b = newPost(fan, "USER", "100% 할인 앱_테스트");
		newPost(other, "DEVELOPER", "개발자 글");
		send(put("/api/community/posts/" + b + "/empathy"), other).andExpect(status().isOk());
		send(put("/api/community/posts/" + b + "/empathy"), author).andExpect(status().isOk());
		send(put("/api/community/posts/" + a + "/empathy"), other).andExpect(status().isOk());
		// 공감순
		mvc.perform(get("/api/community/posts").param("board", "USER").param("sort", "reactions"))
			.andExpect(jsonPath("$.data.items[0].title").value("100% 할인 앱_테스트"))
			.andExpect(jsonPath("$.data.items[0].reactionCount").value(2))
			.andExpect(jsonPath("$.data.items[1].reactionCount").value(1));
		// 검색: 제목, % 와 _ 는 문자 그대로
		mvc.perform(get("/api/community/posts").param("q", "달력")).andExpect(jsonPath("$.data.items.length()").value(1));
		mvc.perform(get("/api/community/posts").param("q", "%")).andExpect(jsonPath("$.data.items.length()").value(1));
		mvc.perform(get("/api/community/posts").param("q", "앱_")).andExpect(jsonPath("$.data.items.length()").value(1));
		// 게시판 유형으로 나뉜다
		mvc.perform(get("/api/community/posts").param("board", "DEVELOPER")).andExpect(jsonPath("$.data.items.length()").value(1));
		// 커서
		String first = mvc.perform(get("/api/community/posts").param("board", "USER").param("limit", "1")
			.param("sort", "reactions")).andReturn().getResponse().getContentAsString();
		String cursor = JsonPath.read(first, "$.data.nextCursor");
		mvc.perform(get("/api/community/posts").param("board", "USER").param("limit", "1").param("sort", "reactions")
			.param("cursor", cursor))
			.andExpect(jsonPath("$.data.items[0].title").value("달력 앱"))
			.andExpect(jsonPath("$.data.nextCursor").isEmpty());
		mvc.perform(get("/api/community/posts").param("sort", "weird")).andExpect(status().isBadRequest());
	}

	@Test
	void hiddenPostsAreHiddenExceptFromTheirAuthor() throws Exception {
		long id = newPost(author, "USER", "숨길 글");
		jdbc.update("update community_posts set visibility_status = 'HIDDEN' where post_id = ?", id);
		mvc.perform(get("/api/community/posts/" + id)).andExpect(status().isNotFound());
		mvc.perform(get("/api/community/posts")).andExpect(jsonPath("$.data.items.length()").value(0));
		mvc.perform(get("/api/community/posts/" + id).with(as(author)))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.visibility").value("HIDDEN"));
		send(put("/api/community/posts/" + id + "/empathy"), fan).andExpect(status().isNotFound());
	}

	@Test
	void updateAndDeleteAreForTheAuthorOnly() throws Exception {
		long id = newPost(author, "USER", "원래 제목");
		send(put("/api/community/posts/" + id).content("{\"title\":\"바꿈\",\"body\":\"새 본문\"}"), fan)
			.andExpect(status().isForbidden());
		send(put("/api/community/posts/" + id).content("{\"title\":\"바꿈\",\"body\":\"새 본문\"}"), author)
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("바꿈"));
		send(delete("/api/community/posts/" + id), fan).andExpect(status().isForbidden());
		send(delete("/api/community/posts/" + id), author).andExpect(status().isOk());
		mvc.perform(get("/api/community/posts/" + id)).andExpect(status().isNotFound());
	}

	// ---- To.제작자: 공감·관련 서비스 ----

	@Test
	void empathyIsOnePerMemberCancelableAndNotForOwnPost() throws Exception {
		long id = newPost(author, "USER", "공감 글");
		send(put("/api/community/posts/" + id + "/empathy"), author).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_01"));
		send(put("/api/community/posts/" + id + "/empathy"), fan)
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(1));
		send(put("/api/community/posts/" + id + "/empathy"), fan)
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(1));
		mvc.perform(get("/api/community/posts/" + id).with(as(fan)))
			.andExpect(jsonPath("$.data.viewerReacted").value(true)).andExpect(jsonPath("$.data.reactionCount").value(1));
		send(delete("/api/community/posts/" + id + "/empathy"), fan)
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(0));
		mvc.perform(put("/api/community/posts/" + id + "/empathy").with(csrf())).andExpect(status().isUnauthorized());
		long dev = newPost(author, "DEVELOPER", "개발자 글");
		send(put("/api/community/posts/" + dev + "/empathy"), fan).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_05"));
	}

	@Test
	void relatedServicesFollowAttachmentRulesAndRemovalNeverTouchesTheService() throws Exception {
		User maker = createUser("cm_maker");
		var mine = createService(author, "https://cm-a.example.com");
		var s2 = createService(maker, "https://cm-b.example.com");
		var s3 = createService(maker, "https://cm-c.example.com");
		var s4 = createService(maker, "https://cm-d.example.com");
		var hiddenService = createService(maker, "https://cm-e.example.com");
		em.flush();
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", hiddenService.getId());
		long id = newPost(author, "USER", "관련 서비스 글");
		String attach = "/api/community/posts/" + id + "/services";
		// 자기 서비스와 남의 서비스 모두 승인 없이 붙는다
		send(post(attach).content("{\"serviceId\":" + mine.getId() + "}"), fan).andExpect(status().isCreated());
		send(post(attach).content("{\"serviceId\":" + s2.getId() + "}"), fan).andExpect(status().isCreated());
		// 같은 서비스 중복 불가(다른 회원이 붙여도)
		send(post(attach).content("{\"serviceId\":" + s2.getId() + "}"), other).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_08"));
		send(post(attach).content("{\"serviceId\":" + s3.getId() + "}"), fan).andExpect(status().isCreated());
		// 회원당 글별 3개
		send(post(attach).content("{\"serviceId\":" + s4.getId() + "}"), fan).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_07"));
		send(post(attach).content("{\"serviceId\":" + s4.getId() + "}"), other).andExpect(status().isCreated());
		// 비공개 서비스는 붙일 수 없다
		send(post(attach).content("{\"serviceId\":" + hiddenService.getId() + "}"), other).andExpect(status().isNotFound());
		// 로그인 필요
		mvc.perform(post(attach).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"serviceId\":" + s3.getId() + "}")).andExpect(status().isUnauthorized());

		String detail = mvc.perform(get("/api/community/posts/" + id).with(as(fan)))
			.andExpect(jsonPath("$.data.services.length()").value(4)).andReturn().getResponse().getContentAsString();
		String ownedByFan = JsonPath.read(detail, "$.data.services[0].attachmentId");
		assertThat(count("select count(*) from community_post_services where post_id = ?", id)).isEqualTo(4);
		mvc.perform(get("/api/community/posts").param("board", "USER"))
			.andExpect(jsonPath("$.data.items[0].serviceCount").exists());

		// 제거 권한: 기타 회원 X, 서비스 제작자 X(직접 붙인 것이 아닐 때), 첨부자 O, 글 작성자 O, 운영진 O
		User stranger = createUser("cm_stranger");
		em.flush();
		send(delete(attach + "/" + ownedByFan), stranger).andExpect(status().isForbidden());
		send(delete(attach + "/" + ownedByFan), maker).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("COMMUNITY_403_03"));
		send(delete(attach + "/" + ownedByFan), fan).andExpect(status().isOk());
		String second = JsonPath.read(mvc.perform(get("/api/community/posts/" + id)).andReturn().getResponse().getContentAsString(),
				"$.data.services[0].attachmentId");
		send(delete(attach + "/" + second), author).andExpect(status().isOk());
		String third = JsonPath.read(mvc.perform(get("/api/community/posts/" + id)).andReturn().getResponse().getContentAsString(),
				"$.data.services[0].attachmentId");
		mvc.perform(delete(attach + "/" + third).with(asAdmin()).with(csrf())).andExpect(status().isOk());
		// 제작자는 자신이 직접 붙인 첨부는 제거할 수 있다
		send(post(attach).content("{\"serviceId\":" + s3.getId() + "}"), maker).andExpect(status().isCreated());
		List<String> makerOwnIds = JsonPath.read(mvc.perform(get("/api/community/posts/" + id).with(as(maker))).andReturn().getResponse().getContentAsString(),
				"$.data.services[?(@.service.id=='" + s3.getId() + "')].attachmentId");
		String makerOwn = makerOwnIds.get(0);
		send(delete(attach + "/" + makerOwn), maker).andExpect(status().isOk());

		// 첨부 제거는 원 서비스를 삭제·숨김·제재하지 않는다
		assertThat(count("select count(*) from services where service_id in (?,?,?) and visibility_status = 'PUBLIC'",
				mine.getId(), s2.getId(), s3.getId())).isEqualTo(3);
	}

	@Test
	void attachedServiceHiddenLaterIsNotExposedOrCounted() throws Exception {
		var service = createService(createUser("cm_maker2"), "https://cm-f.example.com");
		em.flush();
		long id = newPost(author, "USER", "글");
		send(post("/api/community/posts/" + id + "/services").content("{\"serviceId\":" + service.getId() + "}"), fan)
			.andExpect(status().isCreated());
		jdbc.update("update services set visibility_status = 'TEMP_HIDDEN' where service_id = ?", service.getId());
		mvc.perform(get("/api/community/posts/" + id)).andExpect(jsonPath("$.data.services.length()").value(0));
		mvc.perform(get("/api/community/posts")).andExpect(jsonPath("$.data.items[0].serviceCount").value(0));
	}

	// ---- To.사용자: 투표·설문 ----

	@Test
	void pollIsSingleChoiceChangeableCancelableAndPublishesOnlyTotals() throws Exception {
		long id = newPost(author, "DEVELOPER", "수요조사");
		String vote = "/api/community/posts/" + id + "/vote";
		send(put(vote).content("{\"choice\":\"YES\"}"), author).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_01"));
		send(put(vote).content("{\"choice\":\"YES\"}"), fan).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.total").value(1)).andExpect(jsonPath("$.data.myChoice").value("YES"));
		send(put(vote).content("{\"choice\":\"CONDITIONAL\"}"), fan).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.total").value(1)).andExpect(jsonPath("$.data.yes.count").value(0))
			.andExpect(jsonPath("$.data.conditional.count").value(1));
		send(put(vote).content("{\"choice\":\"NO\"}"), other).andExpect(status().isOk());
		send(put(vote).content("{\"choice\":\"BAD\"}"), other).andExpect(status().isBadRequest());
		// 인원·비율은 공개, 개인별 선택은 작성자·제3자에게 보이지 않는다
		String asAuthor = mvc.perform(get("/api/community/posts/" + id).with(as(author)))
			.andExpect(jsonPath("$.data.poll.total").value(2))
			.andExpect(jsonPath("$.data.poll.conditional.percent").value(50.0))
			.andExpect(jsonPath("$.data.poll.myChoice").isEmpty())
			.andReturn().getResponse().getContentAsString();
		assertThat(asAuthor).doesNotContain("cm_fan").doesNotContain("cm_other");
		mvc.perform(get("/api/community/posts/" + id)).andExpect(jsonPath("$.data.poll.myChoice").isEmpty());
		send(delete(vote), fan).andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
		// 투표는 To.제작자에서 할 수 없다
		long user = newPost(author, "USER", "사용자 글");
		send(put("/api/community/posts/" + user + "/vote").content("{\"choice\":\"YES\"}"), fan).andExpect(status().isConflict());
		// 투표 때문에 출시 알림이 자동 신청되지 않는다
		assertThat(count("select count(*) from community_launch_subscriptions")).isZero();
	}

	@Test
	void firstVoteLocksMainContentAndAuthorCanCloseButNotReopen() throws Exception {
		long id = newPost(author, "DEVELOPER", "제목");
		String url = "/api/community/posts/" + id;
		send(put(url).content("{\"title\":\"제목2\",\"body\":\"본문\"}"), author).andExpect(status().isOk());
		send(put(url + "/vote").content("{\"choice\":\"YES\"}"), fan).andExpect(status().isOk());
		send(put(url).content("{\"title\":\"제목3\",\"body\":\"본문\"}"), author).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_03"));
		// 같은 값 저장과 설문 링크 변경은 허용
		send(put(url).content("{\"title\":\"제목2\",\"body\":\"본문\",\"surveyUrl\":\"https://forms.example.com/s\"}"), author)
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.surveyUrl").value("https://forms.example.com/s"))
			.andExpect(jsonPath("$.data.editLocked").value(true));
		send(put(url).content("{\"title\":\"제목2\",\"body\":\"본문\",\"surveyUrl\":\"http://insecure.example.com\"}"), author)
			.andExpect(status().isBadRequest());
		// 종료: 작성자만, 종료 뒤에는 변경·취소·신규 투표 불가, 재개 없음
		send(post(url + "/poll/close"), fan).andExpect(status().isForbidden());
		send(post(url + "/poll/close"), author).andExpect(status().isOk()).andExpect(jsonPath("$.data.open").value(false));
		send(post(url + "/poll/close"), author).andExpect(status().isOk());
		send(put(url + "/vote").content("{\"choice\":\"NO\"}"), fan).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_04"));
		send(put(url + "/vote").content("{\"choice\":\"NO\"}"), other).andExpect(status().isConflict());
		send(delete(url + "/vote"), fan).andExpect(status().isConflict());
		mvc.perform(get(url)).andExpect(jsonPath("$.data.poll.open").value(false)).andExpect(jsonPath("$.data.poll.total").value(1));
	}

	// ---- 의견 ----

	@Test
	void opinionIsOnePerMemberUpToThreeHundredLatestFirstAndOwnerEditable() throws Exception {
		long id = newPost(author, "USER", "의견 글");
		String url = "/api/community/posts/" + id + "/opinions";
		send(put(url + "/mine").content("{\"content\":\"첫 의견\"}"), fan).andExpect(status().isOk());
		send(put(url + "/mine").content("{\"content\":\"고친 의견\"}"), fan).andExpect(status().isOk());
		send(put(url + "/mine").content("{\"content\":\"다른 회원 의견\"}"), other).andExpect(status().isOk());
		assertThat(count("select count(*) from community_opinions where post_id = ?", id)).isEqualTo(2);
		send(put(url + "/mine").content("{\"content\":\"" + "가".repeat(301) + "\"}"), fan).andExpect(status().isBadRequest());
		send(put(url + "/mine").content("{\"content\":\"" + "가".repeat(300) + "\"}"), fan).andExpect(status().isOk());
		send(put(url + "/mine").content("{\"content\":\"   \"}"), fan).andExpect(status().isBadRequest());
		mvc.perform(put(url + "/mine").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"x\"}"))
			.andExpect(status().isUnauthorized());
		// 최신순, 답글·좋아요 같은 항목이 없다
		String res = mvc.perform(get(url).with(as(fan)))
			.andExpect(jsonPath("$.data.items[0].content").value("다른 회원 의견"))
			.andExpect(jsonPath("$.data.items[1].mine").value(true))
			.andReturn().getResponse().getContentAsString();
		assertThat(res).doesNotContain("replies").doesNotContain("likes");
		mvc.perform(get("/api/community/posts").param("board", "USER")).andExpect(jsonPath("$.data.items[0].opinionCount").value(2));
		send(delete(url + "/mine"), other).andExpect(status().isOk());
		send(delete(url + "/mine"), other).andExpect(status().isNotFound());
		mvc.perform(get(url)).andExpect(jsonPath("$.data.items.length()").value(1));
	}

	@Test
	void authorOpinionSettingNoLongerBlocksOpinionsAndOwnOpinionsCanBeDeleted() throws Exception {
		long id = newPost(author, "DEVELOPER", "의견 끄기");
		String url = "/api/community/posts/" + id + "/opinions";
		send(put(url + "/mine").content("{\"content\":\"기존 의견\"}"), fan).andExpect(status().isOk());
		// 작성자 설정을 꺼 두어도(이전 데이터) 의견은 계속 받는다
		jdbc.update("update community_posts set opinion_enabled = false where post_id = ?", id);
		mvc.perform(get("/api/community/posts/" + id)).andExpect(jsonPath("$.data.opinionEnabled").value(true));
		send(put(url + "/mine").content("{\"content\":\"새 의견\"}"), other).andExpect(status().isOk());
		mvc.perform(get(url)).andExpect(jsonPath("$.data.items.length()").value(2));
		send(delete(url + "/mine"), fan).andExpect(status().isOk());
	}

	@Test
	void developerPostsCanSkipThePollAndThenNobodyCanVote() throws Exception {
		String body = send(post("/api/community/posts").content("{\"board\":\"DEVELOPER\",\"title\":\"투표 없음\",\"body\":\"\",\"pollEnabled\":false}"), author)
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(body, "$.data.id"));
		mvc.perform(get("/api/community/posts/" + id)).andExpect(jsonPath("$.data.poll").doesNotExist());
		send(put("/api/community/posts/" + id + "/vote").content("{\"choice\":\"YES\"}"), fan).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_14"));
		// 기본값은 투표가 붙는다
		long withPoll = newPost(author, "DEVELOPER", "투표 있음");
		mvc.perform(get("/api/community/posts/" + withPoll)).andExpect(jsonPath("$.data.poll").exists());
	}

	@Test
	void myOpinionsListOnlyMyPublicOpinionsWithTheirPost() throws Exception {
		long id = newPost(author, "USER", "내 의견 목록");
		send(put("/api/community/posts/" + id + "/opinions/mine").content("{\"content\":\"내 의견\"}"), fan).andExpect(status().isOk());
		send(put("/api/community/posts/" + id + "/opinions/mine").content("{\"content\":\"다른 의견\"}"), other).andExpect(status().isOk());
		mvc.perform(get("/api/community/my/opinions").with(as(fan))).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].content").value("내 의견"))
			.andExpect(jsonPath("$.data[0].postTitle").value("내 의견 목록")).andExpect(jsonPath("$.data[0].board").value("USER"));
		mvc.perform(get("/api/community/my/opinions")).andExpect(status().isUnauthorized());
	}

	@Test
	void opinionsCanAttachAPublicServiceAndTheCardCountsThem() throws Exception {
		long id = newPost(author, "USER", "이런 서비스 없나요");
		long service = createService(other, "https://opinion-attach.example.test").getId();
		em.flush();
		String url = "/api/community/posts/" + id + "/opinions/mine";
		send(put(url).content("{\"content\":\"여기 있어요\",\"serviceId\":" + service + "}"), fan)
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.service.id").value(String.valueOf(service)));
		mvc.perform(get("/api/community/posts/" + id + "/opinions")).andExpect(jsonPath("$.data.items[0].service.id").value(String.valueOf(service)))
			.andExpect(jsonPath("$.data.items[0].service.name").exists());
		mvc.perform(get("/api/community/posts").param("board", "USER")).andExpect(jsonPath("$.data.items[0].serviceCount").value(1));
		// 서비스 없이 고치면 첨부가 비워진다
		send(put(url).content("{\"content\":\"수정\"}"), fan).andExpect(status().isOk());
		mvc.perform(get("/api/community/posts/" + id + "/opinions")).andExpect(jsonPath("$.data.items[0].service").doesNotExist());
		// 공개가 아닌 서비스는 첨부할 수 없다
		jdbc.update("update services set visibility_status = 'TEMP_HIDDEN' where service_id = ?", service);
		send(put(url).content("{\"content\":\"숨김\",\"serviceId\":" + service + "}"), fan).andExpect(status().isBadRequest());
	}

	@Test
	void adminForceDisableOverridesAuthorSettingPerPostAndGlobally() throws Exception {
		long id = newPost(author, "USER", "강제 비활성화");
		String url = "/api/community/posts/" + id + "/opinions/mine";
		send(put("/api/admin/community/posts/" + id + "/opinions-disabled").content("{\"disabled\":true}"), fan)
			.andExpect(status().isForbidden());
		mvc.perform(put("/api/admin/community/posts/" + id + "/opinions-disabled").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"disabled\":true}")).andExpect(status().isOk());
		send(put("/api/community/posts/" + id + "/opinion-setting").content("{\"enabled\":true}"), author).andExpect(status().isOk());
		send(put(url).content("{\"content\":\"막힘\"}"), fan).andExpect(status().isConflict());
		mvc.perform(get("/api/community/posts/" + id)).andExpect(jsonPath("$.data.opinionEnabled").value(false))
			.andExpect(jsonPath("$.data.opinionBlockedByAdmin").value(true));
		mvc.perform(put("/api/admin/community/posts/" + id + "/opinions-disabled").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"disabled\":false}")).andExpect(status().isOk());
		send(put(url).content("{\"content\":\"열림\"}"), fan).andExpect(status().isOk());
		// 소통터 전체 차단
		mvc.perform(put("/api/admin/community/settings/opinions-disabled").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"disabled\":true}")).andExpect(status().isOk());
		send(put(url).content("{\"content\":\"전체 차단\"}"), other).andExpect(status().isConflict());
		mvc.perform(get("/api/community/posts/" + id + "/opinions")).andExpect(jsonPath("$.data.items.length()").value(1));
		assertThat(count("select count(*) from moderation_actions where action_type like '%OPINIONS%'")).isEqualTo(3);
	}

	@Test
	void adminCanHideAnOpinionAndHiddenOpinionCannotBeRewritten() throws Exception {
		long id = newPost(author, "USER", "숨김 의견 글");
		send(put("/api/community/posts/" + id + "/opinions/mine").content("{\"content\":\"문제 의견\"}"), fan).andExpect(status().isOk());
		long opinion = jdbc.queryForObject("select opinion_id from community_opinions", Long.class);
		mvc.perform(put("/api/admin/community/opinions/" + opinion + "/hidden").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"hidden\":true,\"reason\":\"부적절\"}")).andExpect(status().isOk());
		mvc.perform(get("/api/community/posts/" + id + "/opinions")).andExpect(jsonPath("$.data.items.length()").value(0));
		mvc.perform(get("/api/community/posts").param("board", "USER")).andExpect(jsonPath("$.data.items[0].opinionCount").value(0));
		send(put("/api/community/posts/" + id + "/opinions/mine").content("{\"content\":\"다시\"}"), fan).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_13"));
		send(delete("/api/community/posts/" + id + "/opinions/mine"), fan).andExpect(status().isConflict());
		mvc.perform(put("/api/admin/community/opinions/" + opinion + "/hidden").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"hidden\":false,\"reason\":\"복구\"}")).andExpect(status().isOk());
		mvc.perform(get("/api/community/posts/" + id + "/opinions")).andExpect(jsonPath("$.data.items.length()").value(1));
	}

	@Test
	void newOpinionNotifiesPostAuthorOnceAndHonorsPreferenceAndSelf() throws Exception {
		long id = newPost(author, "USER", "알림 글");
		String url = "/api/community/posts/" + id + "/opinions/mine";
		send(put(url).content("{\"content\":\"하나\"}"), fan).andExpect(status().isOk());
		send(put(url).content("{\"content\":\"고침\"}"), fan).andExpect(status().isOk());
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'POST_NEW_OPINION'",
				author.getId())).isEqualTo(1);
		var row = jdbc.queryForMap("select target_kind, target_ref_id, title from notifications where recipient_id = ?", author.getId());
		assertThat(row).containsEntry("target_kind", "POST").containsEntry("target_ref_id", id).containsEntry("title", "알림 글");
		// 작성자가 선택형 알림을 끄면 새 의견 알림을 받지 않는다
		jdbc.update("insert into notification_preferences (user_id, notification_type, enabled) values (?, 'POST_NEW_OPINION', false)", author.getId());
		send(put(url).content("{\"content\":\"둘\"}"), other).andExpect(status().isOk());
		assertThat(count("select count(*) from notifications where recipient_id = ?", author.getId())).isEqualTo(1);
		// 자기 글에 쓴 의견은 자기에게 알리지 않는다
		jdbc.update("delete from notification_preferences");
		send(put(url).content("{\"content\":\"내 글\"}"), author).andExpect(status().isOk());
		assertThat(count("select count(*) from notifications where recipient_id = ?", author.getId())).isEqualTo(1);
		// 알림 클릭 접근 검증: 작성자 본인만
		long notification = jdbc.queryForObject("select notification_id from notifications where recipient_id = ?", Long.class, author.getId());
		mvc.perform(get("/api/notifications/" + notification + "/access").with(as(author)))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.accessible").value(true));
	}

	// ---- 수동 출시 알림 ----

	@Test
	void launchSubscriptionIsExplicitAndSelfCannotSubscribe() throws Exception {
		long id = newPost(author, "DEVELOPER", "출시 예정");
		String sub = "/api/community/posts/" + id + "/launch-subscription";
		send(put(sub), author).andExpect(status().isConflict());
		send(put(sub), fan).andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(1));
		send(put(sub), fan).andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(1));
		mvc.perform(get("/api/community/posts").param("board", "DEVELOPER").with(as(fan)))
			.andExpect(jsonPath("$.data.items[0].viewerReacted").value(true))
			.andExpect(jsonPath("$.data.items[0].reactionCount").value(1));
		mvc.perform(get("/api/community/posts").param("board", "DEVELOPER").param("sort", "reactions"))
			.andExpect(jsonPath("$.data.items[0].reactionCount").value(1));
		send(delete(sub), fan).andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(0));
		long user = newPost(author, "USER", "사용자 글");
		send(put("/api/community/posts/" + user + "/launch-subscription"), fan).andExpect(status().isConflict());
	}

	@Test
	void manualLaunchSendsOnceToValidSubscribersWithSettingsAndRetryNeverDuplicates() throws Exception {
		User s1 = createUser("cm_s1");
		User s2 = createUser("cm_s2");
		User s3 = createUser("cm_s3");
		User s4 = createUser("cm_s4");
		var service = createService(author, "https://cm-launch.example.com");
		var otherService = createService(other, "https://cm-launch2.example.com");
		var ownSecond = createService(author, "https://cm-launch3.example.com");
		em.flush();
		long id = newPost(author, "DEVELOPER", "곧 출시");
		for (User u : List.of(s1, s2, s3, s4)) {
			send(put("/api/community/posts/" + id + "/launch-subscription"), u).andExpect(status().isOk());
		}
		// s2는 출시 알림을 껐고, s3는 이후 정지됐다
		jdbc.update("insert into notification_preferences (user_id, notification_type, enabled) values (?, 'COMMUNITY_LAUNCH', false)", s2.getId());
		jdbc.update("update users set account_status = 'SUSPENDED' where user_id = ?", s3.getId());

		mvc.perform(get("/api/community/my/launch-services").with(as(author)))
			.andExpect(jsonPath("$.data.length()").value(2));
		mvc.perform(get("/api/community/my/launch-preview").param("postId", String.valueOf(id)).with(as(author)))
			.andExpect(jsonPath("$.data.recipientCount").value(2)).andExpect(jsonPath("$.data.alreadySent").value(false));
		mvc.perform(get("/api/community/my/launch-preview").param("postId", String.valueOf(id)).with(as(fan)))
			.andExpect(status().isForbidden());

		String launch = "/api/community/posts/" + id + "/launch";
		// 작성자가 아니면 보낼 수 없다
		send(post(launch).content("{\"serviceId\":" + service.getId() + ",\"expectedRecipients\":2}"), fan)
			.andExpect(status().isForbidden());
		// 내가 관리하지 않는 서비스, 숨겨진 서비스, 운영 중지 서비스는 고를 수 없다
		send(post(launch).content("{\"serviceId\":" + otherService.getId() + ",\"expectedRecipients\":2}"), author)
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMUNITY_400_04"));
		jdbc.update("update services set availability_status = 'UNAVAILABLE', unavailable_reason = '점검' where service_id = ?", ownSecond.getId());
		send(post(launch).content("{\"serviceId\":" + ownSecond.getId() + ",\"expectedRecipients\":2}"), author)
			.andExpect(status().isBadRequest());
		// 확인한 인원과 다르면 다시 확인해야 한다
		send(post(launch).content("{\"serviceId\":" + service.getId() + ",\"expectedRecipients\":3}"), author)
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMUNITY_409_11"));
		assertThat(count("select count(*) from community_launches")).isZero();

		String sendBody = "{\"serviceId\":" + service.getId() + ",\"message\":\"드디어 출시했어요\",\"expectedRecipients\":2}";
		send(post(launch).content(sendBody), author).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.recipientCount").value(2)).andExpect(jsonPath("$.data.delivered").value(2))
			.andExpect(jsonPath("$.data.launch.service.id").value(String.valueOf(service.getId())));
		assertThat(count("select count(*) from notifications where notification_type = 'COMMUNITY_LAUNCH'")).isEqualTo(2);
		assertThat(count("select count(*) from notifications where notification_type = 'COMMUNITY_LAUNCH' and recipient_id in (?, ?)",
				s2.getId(), s3.getId())).isZero();
		var n = jdbc.queryForMap("select target_service_id, target_kind, target_ref_id, reason from notifications where recipient_id = ?", s1.getId());
		assertThat(n).containsEntry("target_service_id", service.getId()).containsEntry("target_kind", "POST")
			.containsEntry("reason", "드디어 출시했어요");

		// 동일 논리 발송 재시도는 허용하되 수신자 중복은 없다
		send(post(launch).content(sendBody), author).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.recipientCount").value(2)).andExpect(jsonPath("$.data.delivered").value(0));
		assertThat(count("select count(*) from notifications where notification_type = 'COMMUNITY_LAUNCH'")).isEqualTo(2);
		// 다른 서비스·메시지로 다시 보내는 것(재발송)은 불가
		send(post(launch).content("{\"serviceId\":" + service.getId() + ",\"message\":\"또\",\"expectedRecipients\":2}"), author)
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMUNITY_409_09"));
		assertThat(count("select count(*) from community_launches")).isEqualTo(1);

		// 발송 뒤 신규 신청은 종료, 카드는 상세에 표시, 투표 결과는 유지
		send(put("/api/community/posts/" + id + "/vote").content("{\"choice\":\"YES\"}"), other).andExpect(status().isOk());
		send(put("/api/community/posts/" + id + "/launch-subscription"), other).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_10"));
		mvc.perform(get("/api/community/posts/" + id))
			.andExpect(jsonPath("$.data.launched").value(true))
			.andExpect(jsonPath("$.data.launch.service.name").value("테스트 서비스"))
			.andExpect(jsonPath("$.data.launch.message").value("드디어 출시했어요"))
			.andExpect(jsonPath("$.data.poll.total").value(1));
		// 출시 서비스가 나중에 비공개되면 카드 내용은 내려가지 않는다
		jdbc.update("update services set visibility_status = 'HIDDEN' where service_id = ?", service.getId());
		mvc.perform(get("/api/community/posts/" + id))
			.andExpect(jsonPath("$.data.launched").value(true)).andExpect(jsonPath("$.data.launch.service").isEmpty());
		// 알림 클릭 접근: 글이 공개인 동안 열린다
		long notification = jdbc.queryForObject("select notification_id from notifications where recipient_id = ?", Long.class, s1.getId());
		mvc.perform(get("/api/notifications/" + notification + "/access").with(as(s1))).andExpect(jsonPath("$.data.accessible").value(true));
		jdbc.update("update community_posts set visibility_status = 'HIDDEN' where post_id = ?", id);
		mvc.perform(get("/api/notifications/" + notification + "/access").with(as(s1))).andExpect(jsonPath("$.data.accessible").value(false));
	}

	@Test
	void launchOnlyOnDeveloperBoardAndNoAutomaticSendOnServiceChanges() throws Exception {
		var service = createService(author, "https://cm-launch4.example.com");
		em.flush();
		long user = newPost(author, "USER", "사용자 글");
		send(post("/api/community/posts/" + user + "/launch").content("{\"serviceId\":" + service.getId() + ",\"expectedRecipients\":0}"), author)
			.andExpect(status().isConflict());
		long dev = newPost(author, "DEVELOPER", "개발자 글");
		send(put("/api/community/posts/" + dev + "/launch-subscription"), fan).andExpect(status().isOk());
		// 서비스 상태가 바뀌거나 글에 의견이 달려도 알림은 만들어지지 않는다
		jdbc.update("update services set availability_status = 'UNAVAILABLE', unavailable_reason = 'x' where service_id = ?", service.getId());
		jdbc.update("update services set availability_status = 'AVAILABLE', unavailable_reason = null where service_id = ?", service.getId());
		assertThat(count("select count(*) from notifications where notification_type = 'COMMUNITY_LAUNCH'")).isZero();
	}

	// ---- 웹터 공개 건의 ----

	@Test
	void suggestionHasStatusOfficialAnswerAndOpinionsOnByDefault() throws Exception {
		long id = newPost(fan, "SUGGESTION", "다크 모드 지원");
		mvc.perform(get("/api/community/posts/" + id)).andExpect(jsonPath("$.data.suggestionStatus").value("RECEIVED"))
			.andExpect(jsonPath("$.data.opinionEnabled").value(true));
		// 공감과 의견
		send(put("/api/community/posts/" + id + "/empathy"), other).andExpect(status().isOk());
		send(put("/api/community/posts/" + id + "/opinions/mine").content("{\"content\":\"저도요\"}"), other).andExpect(status().isOk());
		// 상태 변경은 운영진만
		send(put("/api/admin/community/suggestions/" + id + "/status").content("{\"status\":\"PLANNED\"}"), fan)
			.andExpect(status().isForbidden());
		send(put("/api/admin/community/suggestions/" + id + "/status").content("{\"status\":\"PLANNED\"}"), author)
			.andExpect(status().isForbidden());
		mvc.perform(put("/api/admin/community/suggestions/" + id + "/status").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BAD\"}")).andExpect(status().isBadRequest());
		mvc.perform(put("/api/admin/community/suggestions/" + id + "/status").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PLANNED\"}")).andExpect(status().isOk());
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'SUGGESTION_STATUS'", fan.getId()))
			.isEqualTo(1);
		// 같은 상태로 다시 바꿔도 알림은 늘지 않고, 다른 상태로 바뀌면 새 알림이 생긴다
		mvc.perform(put("/api/admin/community/suggestions/" + id + "/status").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PLANNED\"}")).andExpect(status().isOk());
		mvc.perform(put("/api/admin/community/suggestions/" + id + "/status").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}")).andExpect(status().isOk());
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'SUGGESTION_STATUS'", fan.getId()))
			.isEqualTo(2);
		// 사용자·To.사용자 글의 상태는 바꿀 수 없다
		long user = newPost(author, "USER", "사용자");
		mvc.perform(put("/api/admin/community/suggestions/" + user + "/status").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}")).andExpect(status().isNotFound());
		// 의견을 꺼도 공식 답변은 가능하고 답변 이후 삭제는 막힌다
		send(put("/api/community/posts/" + id + "/opinion-setting").content("{\"enabled\":false}"), fan).andExpect(status().isOk());
		mvc.perform(put("/api/admin/community/suggestions/" + id + "/answer").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"다음 분기에 반영할게요.\"}")).andExpect(status().isOk());
		mvc.perform(get("/api/community/posts/" + id))
			.andExpect(jsonPath("$.data.officialAnswer").value("다음 분기에 반영할게요."))
			.andExpect(jsonPath("$.data.suggestionStatus").value("DONE"));
		send(delete("/api/community/posts/" + id), fan).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("COMMUNITY_409_12"));
		// 알림 접근: 건의 작성자만
		long notification = jdbc.queryForObject("select notification_id from notifications where recipient_id = ? order by notification_id limit 1", Long.class, fan.getId());
		mvc.perform(get("/api/notifications/" + notification + "/access").with(as(fan))).andExpect(jsonPath("$.data.accessible").value(true));
	}

	// ---- 신고 ----

	@Test
	void reportsCoverPostsOpinionsAndAttachmentsWithoutAutoHideAndAdminCanAct() throws Exception {
		var service = createService(createUser("cm_maker3"), "https://cm-report.example.com");
		em.flush();
		long id = newPost(author, "USER", "신고 대상 글");
		send(put("/api/community/posts/" + id + "/opinions/mine").content("{\"content\":\"신고 대상 의견\"}"), fan).andExpect(status().isOk());
		send(post("/api/community/posts/" + id + "/services").content("{\"serviceId\":" + service.getId() + "}"), fan)
			.andExpect(status().isCreated());
		long opinion = jdbc.queryForObject("select opinion_id from community_opinions", Long.class);
		long attachment = jdbc.queryForObject("select attachment_id from community_post_services", Long.class);

		List<User> reporters = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			reporters.add(createUser("cm_rep" + i));
		}
		em.flush();
		for (User reporter : reporters) {
			report(reporter, "COMMUNITY_POST", id, "SPAM_ADVERTISING").andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.temporarilyHidden").value(false));
			report(reporter, "COMMUNITY_OPINION", opinion, "ABUSE").andExpect(status().isCreated());
			report(reporter, "POST_SERVICE", attachment, "INAPPROPRIATE_CONTENT").andExpect(status().isCreated());
		}
		// 자동 임시 비공개는 하지 않는다(운영진 검토 대기열로만 간다)
		assertThat(count("select count(*) from community_posts where visibility_status <> 'PUBLIC'")).isZero();
		assertThat(count("select count(*) from community_opinions where visibility_status <> 'PUBLIC'")).isZero();
		// 한 회원은 같은 대상을 한 번만 신고하고, 사유는 대상 종류에 맞아야 한다
		report(reporters.get(0), "COMMUNITY_POST", id, "SPAM_ADVERTISING").andExpect(status().isConflict());
		report(fan, "COMMUNITY_POST", id, "PHISHING_MALWARE").andExpect(status().isBadRequest());
		mvc.perform(post("/api/reports").with(as(fan)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"targetType\":\"COMMUNITY_POST\",\"targetId\":\"999999\",\"reason\":\"ABUSE\"}")).andExpect(status().isNotFound());

		mvc.perform(get("/api/admin/reports").with(asAdmin())).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.groups.items.length()").value(3));
		// 운영진: 의견 숨김, 첨부 삭제(연결만), 글 숨김
		mvc.perform(post("/api/admin/reports/COMMUNITY_OPINION/" + opinion + "/actions").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"HIDE\",\"reason\":\"욕설\"}")).andExpect(status().isOk());
		mvc.perform(get("/api/community/posts/" + id + "/opinions")).andExpect(jsonPath("$.data.items.length()").value(0));
		mvc.perform(post("/api/admin/reports/POST_SERVICE/" + attachment + "/actions").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"DELETE\",\"reason\":\"부적절\",\"confirmed\":true}")).andExpect(status().isOk());
		assertThat(count("select count(*) from community_post_services")).isZero();
		assertThat(count("select count(*) from services where service_id = ? and visibility_status = 'PUBLIC'", service.getId())).isEqualTo(1);
		mvc.perform(post("/api/admin/reports/COMMUNITY_POST/" + id + "/actions").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"HIDE\",\"reason\":\"스팸\"}")).andExpect(status().isOk());
		mvc.perform(get("/api/community/posts/" + id)).andExpect(status().isNotFound());
		mvc.perform(post("/api/admin/reports/COMMUNITY_POST/" + id + "/actions").with(asAdmin()).with(csrf())
			.contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"RESTORE\",\"reason\":\"오신고\"}")).andExpect(status().isOk());
		mvc.perform(get("/api/community/posts/" + id)).andExpect(status().isOk());
	}

	ResultActions report(User by, String type, long id, String reason) throws Exception {
		return mvc.perform(post("/api/reports").with(as(by)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"targetType\":\"" + type + "\",\"targetId\":\"" + id + "\",\"reason\":\"" + reason + "\"}"));
	}

	@Test
	void dbRejectsSuggestionStatusOutsideSuggestionBoard() {
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
				"insert into community_posts (board, author_id, title, suggestion_status) values ('USER', ?, 't', 'RECEIVED')", author.getId()))
			.isInstanceOf(org.springframework.dao.DataAccessException.class);
	}

	@Test
	void dbRejectsSurveyLinkOutsideDeveloperBoardAndInsecureLinks() {
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
				"insert into community_posts (board, author_id, title, survey_url) values ('USER', ?, 't', 'https://x.example.com')", author.getId()))
			.isInstanceOf(org.springframework.dao.DataAccessException.class);
	}

	@Test
	void dbAllowsOnlyOneOpinionPerMemberAndPost() {
		long id = jdbc.queryForObject(
				"insert into community_posts (board, author_id, title) values ('USER', ?, 't') returning post_id", Long.class, author.getId());
		jdbc.update("insert into community_opinions (post_id, author_id, content) values (?, ?, 'a')", id, fan.getId());
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
				"insert into community_opinions (post_id, author_id, content) values (?, ?, 'b')", id, fan.getId()))
			.isInstanceOf(org.springframework.dao.DataAccessException.class);
	}

}
