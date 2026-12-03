package com.webter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.jayway.jsonpath.JsonPath;
import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 계정 정지(SUSPENDED) 회원의 쓰기 API 감사. 정지 전에 만들어 둔 자기 자산에 대해 정지 뒤 쓰기를 호출하고 응답 코드를 기록한다.
 * 이용 제한 계정의 상태 변경 요청은 중앙 인터셉터가 모두 403으로 막고, 제재 이의 제기·공개 수집·본인 탈퇴만 예외다.
 */
class SuspendedAccountWriteAuditTests extends DomainFixtureTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@MockitoBean
	com.webter.domain.webservice.service.UrlProbe probe;

	@MockitoBean
	com.webter.domain.webservice.service.WebRiskClient webRisk;

	@MockitoBean
	com.webter.domain.upload.service.ImageVerifier images;

	static final String DRAFT = """
			{"name":"작성 중","tagline":"","url":"","cats":[],"type":"","devices":[],"price":"",
			"owner":"","team":"","desc":"## 미완성","tags":[],"github":"","langs":["ko"],
			"iconImg":null,"thumbImg":null,"pv":[],"pvRatio":"land","pvFit":"cover",
			"allowGuest":false,"allowAnon":false,"allowAnonComment":false,"tagInput":"입력 중","scrollY":350}
			""";

	final Map<String, Integer> results = new LinkedHashMap<>();

	int call(User user, MockHttpServletRequestBuilder b, String body) throws Exception {
		b = b.with(csrf()).contentType(MediaType.APPLICATION_JSON).with(authentication(
				UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()), null,
						List.of(new SimpleGrantedAuthority("ROLE_USER")))));
		if (body != null) {
			b = b.content(body);
		}
		return mvc.perform(b).andReturn().getResponse().getStatus();
	}

	int callAs(User user, String role, MockHttpServletRequestBuilder b, String body) throws Exception {
		b = b.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body).with(authentication(
				UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()), null,
						List.of(new SimpleGrantedAuthority(role)))));
		return mvc.perform(b).andReturn().getResponse().getStatus();
	}

	void probe(String label, User user, MockHttpServletRequestBuilder b, String body) throws Exception {
		results.put(label, call(user, b, body));
	}

	long id(String json) {
		return Long.parseLong(String.valueOf((Object) JsonPath.read(json, "$.data.id")));
	}

	String create(User user, MockHttpServletRequestBuilder b, String body) throws Exception {
		b = b.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body).with(authentication(
				UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(user.getId()), null,
						List.of(new SimpleGrantedAuthority("ROLE_USER")))));
		return mvc.perform(b).andReturn().getResponse().getContentAsString();
	}

	@Test
	void suspendedAccountWriteApiMatrix() throws Exception {
		User s = createUser("sus_owner");
		User member = createUser("sus_member");
		User other = createUser("sus_other");
		long team = createTeam(s, "sus_team");
		addTeamMember(team, member, "MEMBER");
		long otherTeam = createTeam(other, "sus_other_team");
		var service = createService(s, "https://sus.example.test");
		em.flush();
		jdbc.update("update services set visibility_status = 'PUBLIC' where service_id = ?", service.getId());
		long collection = id(create(s, post("/api/collections"),
				"{\"title\":\"정지 전 컬렉션\",\"summary\":\"요약\",\"visibility\":\"PRIVATE\",\"ownership\":{\"type\":\"PERSONAL\"}}"));
		long campaign = id(create(s, post("/api/campaigns"),
				"{\"targetType\":\"SERVICE\",\"targetId\":\"" + service.getId() + "\",\"name\":\"정지 전\",\"channel\":\"SNS\"}"));
		String joinCode = JsonPath.read(create(other, post("/api/teams/" + otherTeam + "/join-code"), "{}"), "$.data.code");
		jdbc.update("update users set account_status = 'SUSPENDED' where user_id = ?", s.getId());
		em.clear();

		String t = "/api/teams/" + team;
		String c = "/api/collections/" + collection;
		// 컬렉션
		probe("컬렉션 생성", s, post("/api/collections"),
				"{\"title\":\"새 컬렉션\",\"summary\":\"요약\",\"visibility\":\"PRIVATE\",\"ownership\":{\"type\":\"PERSONAL\"}}");
		probe("컬렉션 수정", s, put(c), "{\"title\":\"변경\",\"summary\":\"요약\"}");
		probe("컬렉션 공개 전환", s, put(c + "/visibility"), "{\"visibility\":\"PRIVATE\"}");
		probe("컬렉션 분류 생성", s, post(c + "/nodes"), "{\"name\":\"분류\"}");
		probe("컬렉션 서비스 추가", s, post(c + "/items"), "{\"serviceId\":" + service.getId() + "}");
		// 팀
		probe("팀 프로필 수정", s, put(t),
				"{\"name\":\"변경\",\"publicId\":\"sus_team\",\"bio\":\"소개\",\"links\":[],\"contactEmail\":null}");
		probe("팀 공개 아이디 변경", s, put(t + "/public-id"), "{\"publicId\":\"sus_team_2\"}");
		probe("팀 역할 변경", s, put(t + "/members/" + member.getId() + "/role"), "{\"role\":\"ADMIN\"}");
		probe("팀 구성원 퇴출", s, delete(t + "/members/" + member.getId()), null);
		probe("팀 초대 보내기", s, post(t + "/invitations"), "{\"username\":\"" + other.getUsername() + "\"}");
		probe("팀 가입 코드 발급", s, post(t + "/join-code"), "{}");
		probe("팀 가입 코드 비활성화", s, delete(t + "/join-code"), null);
		probe("다른 팀 생성", s, post("/api/teams"),
				"{\"name\":\"새 팀\",\"publicId\":\"sus_new_team\",\"bio\":\"소개\",\"links\":[],\"contactEmail\":null}");
		// 캠페인·단축 링크
		probe("캠페인 생성", s, post("/api/campaigns"),
				"{\"targetType\":\"SERVICE\",\"targetId\":\"" + service.getId() + "\",\"name\":\"정지 뒤\",\"channel\":\"SNS\"}");
		probe("캠페인 이름 수정", s, put("/api/campaigns/" + campaign), "{\"name\":\"변경\",\"channel\":\"SNS\"}");
		probe("캠페인 켜기/끄기", s, put("/api/campaigns/" + campaign + "/active"), "{\"active\":false}");
		probe("캠페인 QR 코드 설정", s, put("/api/campaigns/" + campaign + "/qr"), "{\"active\":true,\"expiresAt\":null}");
		probe("캠페인 종료", s, post("/api/campaigns/" + campaign + "/end"), null);
		probe("단축 링크 생성", s, post("/api/short-links"),
				"{\"targetType\":\"SERVICE\",\"targetId\":\"" + service.getId() + "\"}");
		// 개인 기록·프로필·업로드·임시저장·서비스
		probe("프로필 수정", s, put("/api/users/me"),
				"{\"username\":\"sus_owner\",\"nickname\":\"새 닉네임\",\"bio\":\"소개\",\"links\":[],\"interests\":[]}");
		probe("이미지 업로드 발급", s, post("/api/uploads/images"), "{\"contentType\":\"image/png\",\"size\":1024}");
		probe("서비스 임시저장", s, put("/api/users/me/registration-draft"), "{\"expectedRevision\":null,\"payload\":" + DRAFT + "}");
		probe("서비스 운영 상태 변경", s, put("/api/services/" + service.getId() + "/availability"),
				"{\"status\":\"UNAVAILABLE\",\"reason\":\"점검\"}");
		// 그 밖의 쓰기
		probe("저장 폴더 컬렉션 복사", s, post("/api/users/me/folders/1/copy-to-collection"), "{\"title\":\"복사\",\"visibility\":\"PRIVATE\"}");
		probe("회원 팔로우", s, post("/api/users/" + other.getId() + "/follow"), null);
		probe("소통터 글 작성", s, post("/api/community/posts"), "{\"board\":\"USER\",\"title\":\"제목\",\"body\":\"본문\"}");
		probe("다른 팀 가입 코드 입력", s, post("/api/teams/join"), "{\"code\":\"" + joinCode + "\"}");

		StringBuilder table = new StringBuilder("\n[정지 계정 쓰기 감사]\n");
		results.forEach((k, v) -> table.append(String.format("%-24s %d%n", k, v)));
		System.out.println(table);
		java.nio.file.Files.writeString(java.nio.file.Path.of("build", "suspended-write-audit.txt"), table.toString());

		// 개인 식별 정보를 만드는 쓰기는 모두 403이다(이미지 업로드는 저장소 검사보다 앞서 막힌다)
		results.forEach((label, status) -> assertThat(status).as(label).isEqualTo(403));
		// 개인 식별 정보를 만들지 않는 동작은 이용 제한 중에도 허용된다
		var otherService = createService(other, "https://sus-other.example.test");
		em.flush();
		jdbc.update("update services set visibility_status = 'PUBLIC' where service_id = ?", otherService.getId());
		em.clear();
		String os = "/api/services/" + otherService.getId();
		assertThat(call(s, post(os + "/events/VIEW"), null)).as("서비스 조회 집계").isEqualTo(200);
		assertThat(call(s, post(os + "/events/LAUNCH"), null)).as("이용하기 집계").isEqualTo(200);
		assertThat(call(s, put(os + "/reactions/SAVE"), null)).as("서비스 저장").isIn(200, 204);
		long othersCollection = id(create(other, post("/api/collections"),
				"{\"title\":\"타인 컬렉션\",\"summary\":\"요약\",\"visibility\":\"PRIVATE\",\"ownership\":{\"type\":\"PERSONAL\"}}"));
		jdbc.update("update collections set visibility = 'PUBLIC' where collection_id = ?", othersCollection);
		assertThat(call(s, put("/api/collections/" + othersCollection + "/like"), null)).as("컬렉션 좋아요").isIn(200, 204);
		assertThat(call(s, put("/api/collections/" + othersCollection + "/save"), null)).as("컬렉션 저장").isIn(200, 204);
		assertThat(call(s, post("/api/users/me/folders"), "{\"name\":\"폴더\"}")).as("저장 폴더 생성").isIn(200, 201);
		assertThat(call(s, post("/api/users/me/reflections"),
				"{\"serviceId\":" + service.getId() + ",\"title\":\"기록\",\"body\":\"본문\",\"visibility\":\"PRIVATE\"}")).as("개인 기록").isIn(200, 201);
		assertThat(call(s, put("/api/users/me/analytics-consent"), "{\"granted\":true}")).as("분석 동의 변경").isEqualTo(200);
		// 읽기는 막지 않는다
		assertThat(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/me/sanction")
				.with(authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(s.getId()), null,
						List.of(new SimpleGrantedAuthority("ROLE_USER"))))))
			.andReturn().getResponse().getStatus()).isEqualTo(200);
		// 제재 이의 제기 경로와 공개 수집은 계속 동작한다
		jdbc.update("insert into moderation_actions (target_type, target_key, actor_id, action_type, reason) values ('PROFILE', ?, ?, 'SUSPENDED', '시험')",
				s.getId().toString(), other.getId());
		assertThat(call(s, post("/api/me/sanction/appeals"), "{\"body\":\"이의 제기\"}")).isEqualTo(201);
		// 공개 수집 경로는 이용 제한 검사에 걸리지 않는다
		assertThat(call(s, post("/api/analytics/events"), "{\"events\":[]}")).isNotEqualTo(403);
		// 정상 회원은 같은 쓰기가 막히지 않고, 제한이 풀리면 다음 요청부터 바로 쓸 수 있다
		String newCollection = "{\"title\":\"정상\",\"summary\":\"요약\",\"visibility\":\"PRIVATE\",\"ownership\":{\"type\":\"PERSONAL\"}}";
		assertThat(call(member, post("/api/collections"), newCollection)).isIn(200, 201);
		jdbc.update("update users set account_status = 'ACTIVE' where user_id = ?", s.getId());
		assertThat(call(s, post("/api/collections"), newCollection)).isIn(200, 201);
		// 운영진은 제한되지 않은 상태에서 쓰기가 막히지 않는다
		jdbc.update("update users set role = 'ADMIN' where user_id = ?", other.getId());
		assertThat(callAs(other, "ROLE_ADMIN", post("/api/collections"), newCollection)).isIn(200, 201);
		assertThat(otherTeam).isPositive();
	}

}
