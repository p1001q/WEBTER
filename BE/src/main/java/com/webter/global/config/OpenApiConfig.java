package com.webter.global.config;

import com.webter.global.exception.CommonErrorCode;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.ArrayList;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 실제 API 계약에 브라우저 세션·CSRF 사용법과 필터 처리 로그아웃을 보완한다. */
@Configuration
public class OpenApiConfig {

	private static final String GUIDE = """
			### 프론트 연동·Swagger 사용 순서
			- 현재 구현된 API를 기능별로 묶었다. 각 항목에서 요청 파라미터·본문과 응답 Schema를 확인할 수 있다.
			- 인증은 JWT가 아닌 `WEBTER_SESSION` 세션 쿠키다. Swagger와 같은 백엔드에서 브라우저로 로그인하면 쿠키가 자동 전송된다. 쿠키를 Authorize에 직접 입력하지 않는다.
			- 구글 로그인은 새 탭에서 `/api/auth/login/google`로 이동한다. OAuth 리다이렉트는 Try it out으로 완료할 수 없다. 구글 로그인 환경 설정이 필요하다.
			- `GET /api/auth/session`으로 로그인 상태를 확인한다.
			- `GET /api/auth/csrf`를 실행하고 응답의 `data.token`을 상단 **Authorize → csrfToken**에 입력한다. 변경 요청에는 `X-CSRF-TOKEN`이 전송된다. 비회원 변경 요청에도 필요하며 로그인·로그아웃 후에는 새로 발급한다.
			- 가입 대기(SIGNUP_PENDING)이면 CSRF 설정 후 회원가입 완료 API를 호출한다. 가입 완료 후에도 새 CSRF 토큰을 발급해 설정한다.
			- 일반 JSON 응답은 `{success, code, message, data}`다. 입력 오류의 data에는 필드별 오류가 들어갈 수 있다. 리다이렉트·첨부 다운로드·리포트는 개별 API 설명을 따른다.
			- 권한이 없는 비공개 대상은 404로 응답할 수 있다. 목록의 page는 0부터 시작하고 커서 목록은 응답의 `nextCursor`를 요청의 `cursor`로 전달한다.
			- 이용 제한 계정은 일반 쓰기가 차단된다. 본인 알림 읽음 처리와 이의 제기 등 구현된 예외는 허용된다.
			- 기본 설정에서 문서는 비활성이고 local 프로파일에서 활성화된다. 이 화면의 개수는 HTTP 메서드와 경로 조합 기준이다.
			""";

	@Bean
	OpenAPI openApi() {
		return new OpenAPI().info(new Info().title("WEBTER API").version("v1").description(GUIDE))
			.components(new Components()
				.addSecuritySchemes("sessionCookie", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
					.in(SecurityScheme.In.COOKIE).name("WEBTER_SESSION")
					.description("브라우저 로그인으로 설정되는 HttpOnly 세션 쿠키. 직접 입력하지 않는다."))
				.addSecuritySchemes("csrfToken", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
					.in(SecurityScheme.In.HEADER).name("X-CSRF-TOKEN")
					.description("GET /api/auth/csrf 응답의 data.token. 로그인·로그아웃 후 다시 발급한다.")));
	}

	@Bean
	OpenApiCustomizer frontendApiDocs() {
		return api -> {
			addCommonSchemas(api);
			// 로그아웃은 컨트롤러가 아닌 Spring Security 필터에서 처리하므로 문서에 명시한다.
			api.getPaths().addPathItem("/api/auth/logout", new PathItem().post(new Operation()
				.operationId("Auth_logout").addTagsItem("인증·가입").summary("로그아웃")
				.description("현재 브라우저 세션을 종료하고 WEBTER_SESSION 쿠키를 삭제한다. CSRF 토큰이 필요하며 로그아웃 뒤에는 새 토큰을 발급받는다.")
				.responses(new ApiResponses().addApiResponse("200", new ApiResponse().description("로그아웃 완료")
					.content(new Content().addMediaType("application/json", new MediaType()
						.schema(new Schema<>().$ref("#/components/schemas/EmptySuccessResponse"))
						.example(responseExample(true, "COMMON_200", "요청에 성공했습니다."))))))));
			api.getPaths().get("/api/auth/login/google").getGet().setResponses(new ApiResponses()
				.addApiResponse("302", redirect("구글 인증 경로로 이동"))
				.addApiResponse("400", errorResponse("returnTo 형식 오류", CommonErrorCode.INVALID_INPUT_VALUE))
				.addApiResponse("503", new ApiResponse().description("구글 로그인 미설정 (AUTH_503_01)")
					.content(new Content().addMediaType("application/json", new MediaType()
						.schema(new Schema<>().$ref("#/components/schemas/CommonErrorResponse"))
						.example(responseExample(false, "AUTH_503_01", "구글 로그인이 설정되지 않았습니다."))))));
			api.getPaths().get("/api/services/{id}/launch").getGet().setResponses(new ApiResponses()
				.addApiResponse("302", redirect("검증된 서비스 외부 URL로 이동"))
				.addApiResponse("default", new ApiResponse().description("이동 불가 시 오류 HTTP 상태와 안내 HTML")
					.content(new Content().addMediaType("text/html", new MediaType().schema(new StringSchema())))));
			api.getPaths().get("/api/creator-analytics/report").getGet().getResponses()
				.put("200", download("PDF 또는 CSV 리포트", "attachment", "application/pdf", "text/csv"));
			for (String path : new String[] { "/api/inquiries/{id}/attachments/{attachmentId}",
					"/api/admin/inquiries/{id}/attachments/{attachmentId}" }) {
				api.getPaths().get(path).getGet().getResponses()
					.put("200", download("권한 확인 후 비공개 첨부 다운로드", "inline", "image/jpeg", "image/png", "image/webp"));
			}
			api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
				if (method != PathItem.HttpMethod.GET && method != PathItem.HttpMethod.HEAD
						&& method != PathItem.HttpMethod.OPTIONS) {
					// 세션과 CSRF는 OR가 아닌 AND 조건이다. 공개 쓰기에도 CSRF만은 필요하다.
					if (operation.getSecurity() == null || operation.getSecurity().isEmpty()) {
						operation.setSecurity(new ArrayList<>());
						operation.addSecurityItem(new SecurityRequirement());
					}
					operation.getSecurity().forEach(requirement -> requirement.addList("csrfToken"));
					operation.getResponses().putIfAbsent("403", errorResponse(
						"CSRF 토큰 누락·불일치 또는 요청 권한 없음", CommonErrorCode.FORBIDDEN));
				}
				if (operation.getSecurity() != null && operation.getSecurity().stream()
					.anyMatch(requirement -> requirement.containsKey("sessionCookie"))) {
					operation.getResponses().putIfAbsent("401", errorResponse("로그인 세션 필요", CommonErrorCode.UNAUTHORIZED));
					operation.getResponses().putIfAbsent("403", errorResponse("요청 권한 없음", CommonErrorCode.FORBIDDEN));
				}
			}));
			int count = api.getPaths().values().stream().mapToInt(item -> item.readOperations().size()).sum();
			api.addExtension("x-api-count", count);
			api.getInfo().setDescription("**현재 문서화된 API: " + count + "개** (보안 필터의 로그아웃 1개 포함)\n\n" + GUIDE);
		};
	}

	private static void addCommonSchemas(OpenAPI api) {
		Schema<?> envelope = new ObjectSchema()
			.addProperty("success", new BooleanSchema().description("성공 여부").example(true))
			.addProperty("code", new StringSchema().description("업무 응답 코드").example("COMMON_200"))
			.addProperty("message", new StringSchema().description("안내 문구").example("요청에 성공했습니다."))
			.addProperty("data", new Schema<>().types(Set.of("null")).description("데이터가 없는 성공은 null"));
		Schema<?> error = new ObjectSchema()
			.addProperty("success", new BooleanSchema().example(false))
			.addProperty("code", new StringSchema().example("COMMON_403_01"))
			.addProperty("message", new StringSchema().example("접근 권한이 없습니다."))
			.addProperty("data", new Schema<>().types(Set.of("object", "null")).description("보통 null. 입력 검증 오류는 필드별 오류를 포함할 수 있다"));
		api.getComponents().addSchemas("EmptySuccessResponse", envelope).addSchemas("CommonErrorResponse", error);
	}

	private static com.fasterxml.jackson.databind.node.ObjectNode responseExample(boolean success, String code, String message) {
		return com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode()
			.put("success", success).put("code", code).put("message", message).putNull("data");
	}

	private static ApiResponse jsonContent(String schema) {
		return new ApiResponse().content(new Content().addMediaType("application/json", new MediaType()
			.schema(new Schema<>().$ref("#/components/schemas/" + schema))));
	}

	private static ApiResponse errorResponse(String description, CommonErrorCode code) {
		ApiResponse response = jsonContent("CommonErrorResponse").description(description);
		response.getContent().get("application/json").setExample(responseExample(false, code.getCode(), code.getMessage()));
		return response;
	}

	private static ApiResponse redirect(String description) {
		return new ApiResponse().description(description).addHeaderObject("Location",
			new Header().description("이동할 URL").schema(new StringSchema()));
	}

	private static ApiResponse download(String description, String disposition, String... mediaTypes) {
		Content content = new Content();
		for (String type : mediaTypes) {
			content.addMediaType(type, new MediaType().schema(new StringSchema().format("binary")));
		}
		return new ApiResponse().description(description).content(content).addHeaderObject("Content-Disposition",
			new Header().description(disposition + "과 파일 이름").schema(new StringSchema()));
	}

}
