package com.webter.domain.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.webter.DomainFixtureTest;
import com.webter.domain.inquiry.service.InquiryAttachmentStore;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

// 비공개 운영 문의·비공개 첨부(AUD-06)·제재 회원 이의 제기(Q356). S3 호환 저장소(S3Mock) 컨테이너를 쓴다(Docker 필요).
class InquiryApiTests extends DomainFixtureTest {

	static final String BUCKET = "webter-inquiry-test";

	static final GenericContainer<?> STORAGE = new GenericContainer<>(DockerImageName.parse("adobe/s3mock:5.2.3"))
		.withExposedPorts(9090)
		.withEnv("COM_ADOBE_TESTING_S3MOCK_STORE_INITIAL_BUCKETS", BUCKET)
		.waitingFor(Wait.forListeningPort());

	static {
		STORAGE.start();
	}

	static String endpoint() {
		return "http://" + STORAGE.getHost() + ":" + STORAGE.getMappedPort(9090);
	}

	@DynamicPropertySource
	static void storage(DynamicPropertyRegistry registry) {
		registry.add("app.image.bucket", () -> BUCKET);
		registry.add("app.image.endpoint", InquiryApiTests::endpoint);
		registry.add("app.image.public-endpoint", InquiryApiTests::endpoint);
		registry.add("app.image.public-base-url", () -> endpoint() + "/" + BUCKET);
		registry.add("app.image.access-key", () -> "test-access-key");
		registry.add("app.image.secret-key", () -> "test-secret-key");
	}

	static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4, 5, 6, 7, 8 };

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	S3Client s3;

	@Autowired
	ImageVerifier verifier;

	@Autowired
	InquiryAttachmentStore store;

	User member;

	User other;

	User admin;

	@BeforeEach
	void setUp() {
		member = createUser("iq_member");
		other = createUser("iq_other");
		admin = createUser("iq_admin");
		em.flush();
		jdbc.update("update users set role = 'ADMIN' where user_id = ?", admin.getId());
		em.clear();
	}

	static RequestPostProcessor as(User user, String role) {
		return authentication(new UsernamePasswordAuthenticationToken(new SessionPrincipal.Member(user.getId()), null,
				AuthorityUtils.createAuthorityList(role)));
	}

	ResultActions send(MockHttpServletRequestBuilder builder, User by) throws Exception {
		return mvc.perform(builder.with(as(by, "ROLE_USER")).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	ResultActions sendAdmin(MockHttpServletRequestBuilder builder) throws Exception {
		return mvc.perform(builder.with(as(admin, "ROLE_ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	long count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	String inquiryBody(String title, String kind, List<Long> attachments) {
		return "{\"kind\":\"" + kind + "\",\"title\":\"" + title + "\",\"body\":\"문의 내용\",\"attachmentIds\":"
				+ attachments + "}";
	}

	long newInquiry(User by, String title) throws Exception {
		String res = send(post("/api/inquiries").content(inquiryBody(title, "BUG", List.of())), by)
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return Long.parseLong(JsonPath.read(res, "$.data.id"));
	}

	long upload(User by, byte[] bytes) throws Exception {
		String res = mvc.perform(multipart("/api/inquiries/attachments")
			.file(new MockMultipartFile("file", "x.png", "image/png", bytes))
			.with(as(by, "ROLE_USER")).with(csrf())).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return Long.parseLong(JsonPath.read(res, "$.data.id"));
	}

	boolean exists(String key) {
		try {
			s3.headObject(HeadObjectRequest.builder().bucket(BUCKET).key(key).build());
			return true;
		}
		catch (S3Exception ex) {
			return false;
		}
	}

	// ---- 문의 ----

	@Test
	void inquiryIsPrivateToAuthorAndAdminWithStatusAndRequiredAnswerNotification() throws Exception {
		long id = newInquiry(member, "로그인이 안 돼요");
		// 목록·상세는 작성자만
		mvc.perform(get("/api/inquiries").with(as(member, "ROLE_USER")))
			.andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].status").value("RECEIVED"));
		mvc.perform(get("/api/inquiries").with(as(other, "ROLE_USER"))).andExpect(jsonPath("$.data.length()").value(0));
		mvc.perform(get("/api/inquiries/" + id).with(as(other, "ROLE_USER"))).andExpect(status().isNotFound());
		mvc.perform(get("/api/inquiries/" + id)).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/inquiries/" + id).with(as(member, "ROLE_USER")))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.requester").isEmpty());
		// 운영진 접수 목록은 운영진만
		mvc.perform(get("/api/admin/inquiries").with(as(member, "ROLE_USER"))).andExpect(status().isForbidden());
		mvc.perform(get("/api/admin/inquiries").with(as(admin, "ROLE_ADMIN")))
			.andExpect(jsonPath("$.data[0].requester.username").value("iq_member"));
		sendAdmin(post("/api/admin/inquiries/" + id + "/start")).andExpect(status().isOk());
		mvc.perform(get("/api/inquiries/" + id).with(as(member, "ROLE_USER"))).andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));
		// 답변 전에는 수정·취소 가능
		send(put("/api/inquiries/" + id).content(inquiryBody("고친 제목", "ACCOUNT", List.of())), member)
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("고친 제목"))
			.andExpect(jsonPath("$.data.kind").value("ACCOUNT"));
		send(put("/api/inquiries/" + id).content(inquiryBody("남의 문의", "ACCOUNT", List.of())), other).andExpect(status().isNotFound());
		// 답변: 운영진만, 필수 알림 전송
		send(post("/api/admin/inquiries/" + id + "/answer").content("{\"content\":\"확인했어요\"}"), member).andExpect(status().isForbidden());
		sendAdmin(post("/api/admin/inquiries/" + id + "/answer").content("{\"content\":\"확인했어요\"}")).andExpect(status().isOk());
		sendAdmin(post("/api/admin/inquiries/" + id + "/answer").content("{\"content\":\"또\"}")).andExpect(status().isConflict());
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'INQUIRY_ANSWER' and target_kind = 'INQUIRY'",
				member.getId())).isEqualTo(1);
		mvc.perform(get("/api/inquiries/" + id).with(as(member, "ROLE_USER")))
			.andExpect(jsonPath("$.data.status").value("ANSWERED")).andExpect(jsonPath("$.data.answer").value("확인했어요"));
		// 답변 후에는 수정·취소 불가, 추가 문의는 새 문의
		send(put("/api/inquiries/" + id).content(inquiryBody("또 고침", "BUG", List.of())), member).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("INQUIRY_409_01"));
		send(delete("/api/inquiries/" + id), member).andExpect(status().isConflict());
		newInquiry(member, "추가 문의");
		long second = newInquiry(member, "취소할 문의");
		send(delete("/api/inquiries/" + second), member).andExpect(status().isOk());
		mvc.perform(get("/api/inquiries/" + second).with(as(member, "ROLE_USER"))).andExpect(status().isNotFound());
	}

	@Test
	void requiredAnswerNotificationIgnoresSelectiveSettingsAndSuspension() throws Exception {
		long id = newInquiry(member, "문의");
		jdbc.update("update users set account_status = 'SUSPENDED' where user_id = ?", member.getId());
		sendAdmin(post("/api/admin/inquiries/" + id + "/answer").content("{\"content\":\"답변\"}")).andExpect(status().isOk());
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'INQUIRY_ANSWER'", member.getId()))
			.isEqualTo(1);
	}

	@Test
	void inquiryInputIsValidatedAndLimitedPerDay() throws Exception {
		send(post("/api/inquiries").content(inquiryBody("가".repeat(61), "BUG", List.of())), member).andExpect(status().isBadRequest());
		send(post("/api/inquiries").content("{\"kind\":\"EMAIL\",\"title\":\"x\",\"body\":\"y\"}"), member).andExpect(status().isBadRequest());
		send(post("/api/inquiries").content("{\"kind\":\"BUG\",\"title\":\"x\",\"body\":\"" + "a".repeat(2001) + "\"}"), member)
			.andExpect(status().isBadRequest());
		for (int i = 0; i < 5; i++) {
			newInquiry(member, "문의 " + i);
		}
		send(post("/api/inquiries").content(inquiryBody("여섯째", "BUG", List.of())), member).andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.code").value("INQUIRY_429_01"));
		mvc.perform(post("/api/inquiries").with(csrf()).contentType(MediaType.APPLICATION_JSON)
			.content(inquiryBody("비회원", "BUG", List.of()))).andExpect(status().isUnauthorized());
	}

	// ---- 비공개 첨부(AUD-06) ----

	@Test
	void attachmentsAreStoredPrivatelyAndDownloadedOnlyThroughAuthorizedApi() throws Exception {
		long a = upload(member, PNG);
		String key = jdbc.queryForObject("select object_key from inquiry_attachments where attachment_id = ?", String.class, a);
		// 공개 이미지 경로(uploads/)와 분리된 private/ 경로, 공개 이미지 검증기는 이 경로를 인정하지 않는다
		assertThat(key).startsWith("private/inquiries/");
		assertThat(exists(key)).isTrue();
		assertThat(verifier.isOwnUrl(endpoint() + "/" + BUCKET + "/" + key)).isFalse();
		String res = send(post("/api/inquiries").content(inquiryBody("첨부 문의", "BUG", List.of(a))), member)
			.andExpect(status().isCreated()).andExpect(jsonPath("$.data.attachments.length()").value(1))
			.andReturn().getResponse().getContentAsString();
		assertThat(res).doesNotContain("private/inquiries").doesNotContain(BUCKET);
		long id = Long.parseLong(JsonPath.read(res, "$.data.id"));
		String url = "/api/inquiries/" + id + "/attachments/" + a;
		// 작성자·운영진은 받을 수 있고 서버가 바이트를 내려준다(캐시·형식 추측 금지)
		mvc.perform(get(url).with(as(member, "ROLE_USER")))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Type", "image/png"))
			.andExpect(header().string("X-Content-Type-Options", "nosniff"))
			.andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
			.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().bytes(PNG));
		mvc.perform(get("/api/admin/inquiries/" + id + "/attachments/" + a).with(as(admin, "ROLE_ADMIN"))).andExpect(status().isOk());
		// 비회원·다른 회원·일반 회원의 관리자 경로는 접근 불가
		mvc.perform(get(url)).andExpect(status().isUnauthorized());
		mvc.perform(get(url).with(as(other, "ROLE_USER"))).andExpect(status().isNotFound());
		mvc.perform(get("/api/admin/inquiries/" + id + "/attachments/" + a).with(as(other, "ROLE_USER"))).andExpect(status().isForbidden());
		// 다른 문의의 첨부 번호로는 받을 수 없다
		long otherInquiry = newInquiry(member, "다른 문의");
		mvc.perform(get("/api/inquiries/" + otherInquiry + "/attachments/" + a).with(as(member, "ROLE_USER"))).andExpect(status().isNotFound());
	}

	@Test
	void attachmentUploadValidatesContentSizeCountAndOwnership() throws Exception {
		// 형식은 확장자·Content-Type이 아니라 파일 내용으로 판정한다
		mvc.perform(multipart("/api/inquiries/attachments")
			.file(new MockMultipartFile("file", "x.png", "image/png", "not an image at all".getBytes()))
			.with(as(member, "ROLE_USER")).with(csrf())).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("UPLOAD_400_03"));
		mvc.perform(multipart("/api/inquiries/attachments")
			.file(new MockMultipartFile("file", "x.png", "image/png", new byte[0]))
			.with(as(member, "ROLE_USER")).with(csrf())).andExpect(status().isBadRequest());
		byte[] big = new byte[5 * 1024 * 1024 + 1];
		System.arraycopy(PNG, 0, big, 0, PNG.length);
		mvc.perform(multipart("/api/inquiries/attachments")
			.file(new MockMultipartFile("file", "x.png", "image/png", big))
			.with(as(member, "ROLE_USER")).with(csrf())).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("UPLOAD_400_02"));
		mvc.perform(multipart("/api/inquiries/attachments")
			.file(new MockMultipartFile("file", "x.png", "image/png", PNG)).with(csrf())).andExpect(status().isUnauthorized());

		List<Long> four = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			four.add(upload(member, PNG));
		}
		send(post("/api/inquiries").content(inquiryBody("4장", "BUG", four)), member).andExpect(status().isBadRequest());
		send(post("/api/inquiries").content(inquiryBody("3장", "BUG", four.subList(0, 3))), member).andExpect(status().isCreated());
		// 이미 문의에 붙은 첨부, 다른 회원이 올린 첨부는 쓸 수 없다
		send(post("/api/inquiries").content(inquiryBody("재사용", "BUG", List.of(four.get(0)))), member).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INQUIRY_400_02"));
		send(post("/api/inquiries").content(inquiryBody("남의 첨부", "BUG", List.of(four.get(3)))), other).andExpect(status().isBadRequest());
	}

	@Test
	void unattachedAndCanceledAttachmentsAreCleanedFromStorageAndDb() throws Exception {
		long staged = upload(member, PNG);
		long linked = upload(member, PNG);
		String stagedKey = jdbc.queryForObject("select object_key from inquiry_attachments where attachment_id = ?", String.class, staged);
		String linkedKey = jdbc.queryForObject("select object_key from inquiry_attachments where attachment_id = ?", String.class, linked);
		String res = send(post("/api/inquiries").content(inquiryBody("취소할 문의", "BUG", List.of(linked))), member)
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		long id = Long.parseLong(JsonPath.read(res, "$.data.id"));
		// 아직 하루가 안 지났으면 정리하지 않는다
		assertThat(store.cleanupOrphans()).isZero();
		assertThat(exists(stagedKey)).isTrue();
		// 취소하면 첨부 연결이 끊긴다(다운로드 불가)
		send(delete("/api/inquiries/" + id), member).andExpect(status().isOk());
		assertThat(count("select count(*) from inquiry_attachments where attachment_id = ? and inquiry_id is null", linked)).isEqualTo(1);
		jdbc.update("update inquiry_attachments set created_at = now() - interval '2 days'");
		assertThat(store.cleanupOrphans()).isEqualTo(2);
		assertThat(exists(stagedKey)).isFalse();
		assertThat(exists(linkedKey)).isFalse();
		assertThat(count("select count(*) from inquiry_attachments")).isZero();
	}

	@Test
	void attachmentsOfAnsweredInquiryAreKeptAndEditReplacesTheSet() throws Exception {
		long a = upload(member, PNG);
		long b = upload(member, PNG);
		String res = send(post("/api/inquiries").content(inquiryBody("문의", "BUG", List.of(a))), member)
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		long id = Long.parseLong(JsonPath.read(res, "$.data.id"));
		send(put("/api/inquiries/" + id).content(inquiryBody("문의", "BUG", List.of(b))), member).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.attachments.length()").value(1)).andExpect(jsonPath("$.data.attachments[0].id").value(String.valueOf(b)));
		assertThat(count("select count(*) from inquiry_attachments where attachment_id = ? and inquiry_id is null", a)).isEqualTo(1);
	}

	// ---- 제재 회원 제한적 이의 제기(Q356) ----

	@Test
	void suspendedMemberCanOnlySeeOwnSanctionAndAppealAndReadAnswers() throws Exception {
		// 제재 이력(운영진 조치) 기록과 정지
		jdbc.update("update users set account_status = 'SUSPENDED', restriction_reason = '반복 욕설' where user_id = ?", member.getId());
		jdbc.update("insert into moderation_actions (target_type, target_key, actor_id, action_type, reason) values ('PROFILE', ?, ?, 'SUSPENDED', '반복 욕설')",
				member.getId().toString(), admin.getId());
		jdbc.update("insert into moderation_actions (target_type, target_key, actor_id, action_type, reason) values ('PROFILE', ?, ?, 'WARNING', '다른 회원')",
				other.getId().toString(), admin.getId());
		mvc.perform(get("/api/me/sanction").with(as(member, "ROLE_USER")))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.accountStatus").value("SUSPENDED"))
			.andExpect(jsonPath("$.data.restrictionReason").value("반복 욕설"))
			.andExpect(jsonPath("$.data.history.length()").value(1)).andExpect(jsonPath("$.data.history[0].type").value("SUSPENDED"));
		mvc.perform(get("/api/me/sanction")).andExpect(status().isUnauthorized());
		// 일반 문의·소통터 글쓰기는 여전히 막혀 있다(이 경로가 일반 권한을 우회하지 않는다)
		send(post("/api/inquiries").content(inquiryBody("일반 문의", "BUG", List.of())), member).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("INQUIRY_403_01"));
		send(post("/api/community/posts").content("{\"board\":\"USER\",\"title\":\"글\"}"), member).andExpect(status().isForbidden());
		mvc.perform(multipart("/api/inquiries/attachments").file(new MockMultipartFile("file", "x.png", "image/png", PNG))
			.with(as(member, "ROLE_USER")).with(csrf())).andExpect(status().isForbidden());
		// 이의 제기 등록 → 한 번에 한 건
		String res = send(post("/api/me/sanction/appeals").content("{\"body\":\"억울합니다\"}"), member)
			.andExpect(status().isCreated()).andExpect(jsonPath("$.data.appeal").value(true))
			.andExpect(jsonPath("$.data.kind").value("SANCTION")).andExpect(jsonPath("$.data.appealAccountStatus").value("SUSPENDED"))
			.andReturn().getResponse().getContentAsString();
		long id = Long.parseLong(JsonPath.read(res, "$.data.id"));
		send(post("/api/me/sanction/appeals").content("{\"body\":\"또\"}"), member).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("INQUIRY_409_04"));
		send(post("/api/me/sanction/appeals").content("{\"body\":\"" + "가".repeat(2001) + "\"}"), member).andExpect(status().isBadRequest());
		// 다른 회원의 이의 제기는 볼 수 없다
		mvc.perform(get("/api/me/sanction/appeals/" + id).with(as(other, "ROLE_USER"))).andExpect(status().isNotFound());
		mvc.perform(get("/api/inquiries/" + id).with(as(other, "ROLE_USER"))).andExpect(status().isNotFound());
		// 운영진 답변 → 정지 회원에게도 필수 알림, 본인은 답변 확인
		sendAdmin(post("/api/admin/inquiries/" + id + "/answer").content("{\"content\":\"검토 후 연락드릴게요\"}")).andExpect(status().isOk());
		mvc.perform(get("/api/me/sanction/appeals/" + id).with(as(member, "ROLE_USER")))
			.andExpect(jsonPath("$.data.answer").value("검토 후 연락드릴게요"));
		mvc.perform(get("/api/me/sanction").with(as(member, "ROLE_USER"))).andExpect(jsonPath("$.data.appeals[0].status").value("ANSWERED"));
		assertThat(count("select count(*) from notifications where recipient_id = ? and notification_type = 'INQUIRY_ANSWER'", member.getId()))
			.isEqualTo(1);
		// 이의 제기만으로 계정 제한이 풀리지 않는다
		assertThat(jdbc.queryForObject("select account_status from users where user_id = ?", String.class, member.getId())).isEqualTo("SUSPENDED");
	}

	@Test
	void appealsAreLimitedPerDayAndRequireASanctionHistory() throws Exception {
		send(post("/api/me/sanction/appeals").content("{\"body\":\"제재 없음\"}"), other).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("INQUIRY_409_03"));
		jdbc.update("update users set account_status = 'SUSPENDED' where user_id = ?", member.getId());
		for (int i = 0; i < 3; i++) {
			long id = Long.parseLong(JsonPath.read(send(post("/api/me/sanction/appeals").content("{\"body\":\"이의 " + i + "\"}"), member)
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.id"));
			sendAdmin(post("/api/admin/inquiries/" + id + "/answer").content("{\"content\":\"답\"}")).andExpect(status().isOk());
		}
		send(post("/api/me/sanction/appeals").content("{\"body\":\"넷째\"}"), member).andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.code").value("INQUIRY_429_03"));
	}

	@Test
	void dbRejectsAnswerStatusMismatch() {
		long id = jdbc.queryForObject("insert into inquiries (author_id, kind, title, body) values (?, 'BUG', 't', 'b') returning inquiry_id",
				Long.class, member.getId());
		assertThatThrownBy(() -> jdbc.update("update inquiries set status = 'ANSWERED' where inquiry_id = ?", id))
			.isInstanceOf(org.springframework.dao.DataAccessException.class);
	}

}
