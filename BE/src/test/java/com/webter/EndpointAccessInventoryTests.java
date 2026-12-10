package com.webter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.webter.domain.user.entity.User;
import com.webter.global.security.SessionPrincipal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * 모든 API 엔드포인트의 접근 통제 목록 검사. 실제 등록된 매핑을 모두 순회해
 * (1) 비로그인 요청이 401로 막히지 않는 엔드포인트는 아래 공개 허용 목록에 있어야 하고(새 엔드포인트가 실수로 열리면 실패),
 * (2) 운영진 API(/api/admin/**)는 일반 회원에게 403이어야 한다.
 * 공개 허용 목록의 각 항목은 컨트롤러에서 공개 상태·소유·역할을 따로 검사한다(항목별 시험은 도메인 시험에 있다).
 */
class EndpointAccessInventoryTests extends DomainFixtureTest {

	static final Pattern VAR = Pattern.compile("\\{([^}/:]+)(?::[^}]*)?}");

	/** 비로그인으로 접근할 수 있게 의도된 엔드포인트(컨트롤러가 공개 여부를 판단하거나 비회원 수집·공개 조회). */
	static final Set<String> PUBLIC = Set.of(
			"GET /api/auth/csrf", "GET /api/auth/session", "GET /api/auth/login/google",
			"GET /api/policies/current", "GET /api/policies/{documentType}", "GET /api/categories",
			"GET /api/services", "GET /api/services/{id}", "GET /api/services/tags/popular", "GET /api/services/random",
			"GET /api/services/{id}/similar", "GET /api/services/{id}/launch", "GET /api/services/{id}/news-subscription",
			"GET /api/services/category-counts", "GET /api/services/{serviceId}/comments", "GET /api/services/{serviceId}/comments/{commentId}",
			"GET /api/services/{serviceId}/reviews", "GET /api/services/{serviceId}/reviews/{reviewId}",
			"GET /api/services/{serviceId}/reviews/me", "GET /api/services/{serviceId}/reactions",
			"GET /api/services/{serviceId}/reflections", "GET /api/services/{serviceId}/reflections/{id}",
			"GET /api/services/{id}/redeploy-requests", "GET /api/services/{serviceId}/collections",
			"POST /api/services/{serviceId}/events/{type}", "POST /api/services/{serviceId}/reviews/guest",
			"GET /api/users/search", "GET /api/users/search/service-owner", "GET /api/users/{id}", "GET /api/users/{userId}/teams",
			"GET /api/users/{userId}/services", "GET /api/users/{userId}/collections",
			"GET /api/users/{userId}/follow-summary", "GET /api/users/{userId}/followers",
			"GET /api/users/{userId}/following",
			"GET /api/teams", "GET /api/teams/{id}", "GET /api/teams/by-handle/{publicId}", "GET /api/teams/handle-available",
			"GET /api/teams/{id}/members", "GET /api/teams/{teamId}/collections", "GET /api/teams/{teamId}/services",
			"GET /api/teams/{teamId}/follow-summary", "GET /api/teams/{teamId}/followers",
			"GET /api/collections", "GET /api/collections/{id}", "POST /api/collections/{id}/service-clicks",
			"GET /api/community/posts", "GET /api/community/posts/{id}", "GET /api/community/posts/{id}/opinions",
			"GET /api/short-links/{code}/resolve", "GET /api/seo/sitemap/counts", "GET /api/seo/sitemap/{kind}",
			"GET /api/notices", "GET /api/notices/{id}",
			"POST /api/analytics/events", "GET /api/hype/carousel", "POST /api/hype/events");

	@Autowired
	MockMvc mvc;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping mappings;

	record Endpoint(String method, String pattern) {
		String key() {
			return method + " " + pattern;
		}

		String path() {
			var m = VAR.matcher(pattern);
			StringBuilder out = new StringBuilder();
			while (m.find()) {
				String name = m.group(1);
				String value = name.toLowerCase().contains("user") || (name.equals("id") && pattern.startsWith("/api/users/"))
						|| name.equals("id") && pattern.matches("/api/admin/users/\\{id}.*")
								? "00000000-0000-4000-8000-000000000001"
								: name.equals("type") ? "SERVICE" : name.equals("code") || name.equals("publicId") ? "abc123" : "1";
				m.appendReplacement(out, value);
			}
			m.appendTail(out);
			return out.toString();
		}
	}

	List<Endpoint> endpoints() {
		List<Endpoint> out = new ArrayList<>();
		for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
			if (info.getPathPatternsCondition() == null) {
				continue;
			}
			for (var p : info.getPathPatternsCondition().getPatternValues()) {
				if (!p.startsWith("/api/")) {
					continue;
				}
				for (var m : info.getMethodsCondition().getMethods()) {
					out.add(new Endpoint(m.name(), p));
				}
			}
		}
		return out;
	}

	@Test
	void everyEndpointIsLoginProtectedUnlessExplicitlyPublic() throws Exception {
		List<Endpoint> all = endpoints();
		assertThat(all.size()).isGreaterThan(200);
		Set<String> exposed = new TreeSet<>();
		Set<String> seen = new TreeSet<>();
		for (Endpoint e : all) {
			seen.add(e.key());
			var b = request(HttpMethod.valueOf(e.method()), e.path()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
				.content("{}").param("q", "abc").header("User-Agent", "Mozilla/5.0");
			int status = mvc.perform(b).andReturn().getResponse().getStatus();
			if (status != 401) {
				exposed.add(e.key());
			}
		}
		// 비로그인이 닿는 엔드포인트는 모두 의도된 공개 목록 안에 있어야 한다
		Set<String> unexpected = new TreeSet<>(exposed);
		unexpected.removeAll(PUBLIC);
		assertThat(unexpected).as("비로그인으로 401이 아닌데 공개 허용 목록에 없는 엔드포인트").isEmpty();
		// 공개 목록이 낡지 않았는지(없는 엔드포인트가 남아 있지 않은지)
		Set<String> missing = new TreeSet<>(PUBLIC);
		missing.removeAll(seen);
		assertThat(missing).as("공개 허용 목록에만 있고 실제로는 없는 항목").isEmpty();
	}

	@Test
	void everyAdminEndpointRejectsOrdinaryMembers() throws Exception {
		User member = createUser("inv_plain_member");
		flushAndClear();
		var auth = authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(member.getId()),
				null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
		int checked = 0;
		for (Endpoint e : endpoints()) {
			if (!e.pattern().startsWith("/api/admin/")) {
				continue;
			}
			var b = request(HttpMethod.valueOf(e.method()), e.path()).with(auth).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{}");
			assertThat(mvc.perform(b).andReturn().getResponse().getStatus()).as(e.key()).isEqualTo(403);
			checked++;
		}
		assertThat(checked).isGreaterThan(20);
	}

	@Test
	void everyStateChangingEndpointRequiresCsrfToken() throws Exception {
		User member = createUser("inv_csrf_member");
		flushAndClear();
		var auth = authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(member.getId()),
				null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
		int checked = 0;
		for (Endpoint e : endpoints()) {
			if (e.method().equals("GET") || e.method().equals("HEAD") || e.method().equals("OPTIONS")) {
				continue;
			}
			// 로그인했어도, 비로그인이어도 CSRF 토큰이 없으면 본문 처리 전에 403
			for (boolean login : new boolean[] { true, false }) {
				var b = request(HttpMethod.valueOf(e.method()), e.path()).contentType(MediaType.APPLICATION_JSON).content("{}");
				if (login) {
					b = b.with(auth);
				}
				assertThat(mvc.perform(b).andReturn().getResponse().getStatus()).as(e.key() + (login ? " (로그인)" : " (비로그인)"))
					.isEqualTo(403);
			}
			checked++;
		}
		assertThat(checked).isGreaterThan(100);
	}

}
