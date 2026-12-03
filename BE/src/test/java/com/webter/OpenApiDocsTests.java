package com.webter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** 실제 생성 문서의 누락·인증 계약·스키마 충돌과 Swagger UI 제공 여부를 검사한다. */
@TestPropertySource(properties = { "springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true" })
class OpenApiDocsTests extends IntegrationTest {

	@Autowired
	MockMvc mockMvc;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping mappings;

	private OpenAPI docs() throws Exception {
		String json = mockMvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.info.title").value("WEBTER API"))
			.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		return Json31.mapper().readValue(json, OpenAPI.class);
	}

	@Test
	void everyBusinessEndpointAndFilterLogoutHaveKoreanDocumentation() throws Exception {
		OpenAPI api = docs();
		Set<String> expected = new HashSet<>();
		mappings.getHandlerMethods().forEach((mapping, handler) -> {
			if (handler.getBeanType().getPackageName().startsWith("com.webter.domain.")) {
				mapping.getPatternValues().forEach(path -> mapping.getMethodsCondition().getMethods()
					.forEach(method -> expected.add(method.name() + " " + path)));
			}
		});
		expected.add("POST /api/auth/logout");
		Set<String> actual = new HashSet<>();
		Set<String> operationIds = new HashSet<>();
		api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
			actual.add(method.name() + " " + path);
			assertThat(operation.getSummary()).as(method + " " + path).containsPattern("[가-힣]");
			assertThat(operation.getDescription()).isNotBlank();
			assertThat(operation.getTags()).isNotEmpty();
			assertThat(operationIds.add(operation.getOperationId())).as("중복 operationId").isTrue();
			if (operation.getParameters() != null) {
				assertThat(operation.getParameters()).noneMatch(p ->
					Set.of("principal", "authentication", "member", "token").contains(p.getName()));
			}
		}));
		assertThat(actual).containsExactlyInAnyOrderElementsOf(expected);
		assertThat(((Number) api.getExtensions().get("x-api-count")).intValue()).isEqualTo(actual.size());
		assertThat(api.getInfo().getDescription()).contains(actual.size() + "개");
		Path output = Path.of("build/reports/openapi/openapi.json");
		Files.createDirectories(output.getParent());
		assertReferences(Json31.mapper().valueToTree(api), Json31.mapper().valueToTree(api));
		Files.writeString(output, Json31.pretty(api));
	}

	@Test
	void sessionAndCsrfRequirementsMatchBrowserAuthentication() throws Exception {
		OpenAPI api = docs();
		assertThat(api.getComponents().getSecuritySchemes().get("sessionCookie").getName()).isEqualTo("WEBTER_SESSION");
		assertThat(api.getComponents().getSecuritySchemes().get("csrfToken").getName()).isEqualTo("X-CSRF-TOKEN");
		assertThat(api.getPaths().get("/api/auth/session").getGet().getSecurity()).isNullOrEmpty();
		assertThat(api.getPaths().get("/api/users/me").getPut().getSecurity())
			.anySatisfy(requirement -> assertThat(requirement).containsKeys("sessionCookie", "csrfToken"));
		assertThat(api.getPaths().get("/api/services/{serviceId}/reviews/guest").getPost().getSecurity())
			.isNotEmpty().allSatisfy(requirement -> assertThat(requirement)
				.containsKey("csrfToken").doesNotContainKey("sessionCookie"));
		api.getPaths().values().forEach(item -> item.readOperationsMap().forEach((method, operation) -> {
			if (method != PathItem.HttpMethod.GET) {
				assertThat(operation.getSecurity()).isNotEmpty()
					.allSatisfy(requirement -> assertThat(requirement).containsKey("csrfToken"));
			}
		}));
		assertThat(api.getPaths().get("/api/auth/logout").getPost().getResponses()).containsKey("200");
	}

	@Test
	void nestedDtosWithSameSimpleNameKeepDistinctRequestSchemas() throws Exception {
		OpenAPI api = docs();
		String collection = requestSchema(api.getPaths().get("/api/collections").getPost());
		String reflection = requestSchema(api.getPaths().get("/api/users/me/reflections").getPost());
		String campaign = requestSchema(api.getPaths().get("/api/campaigns").getPost());
		assertThat(Set.of(collection, reflection, campaign)).hasSize(3);
		assertThat(api.getComponents().getSchemas().get(reflection.substring(reflection.lastIndexOf('/') + 1)).getProperties())
			.containsKeys("serviceId", "title", "body");
		assertThat(api.getComponents().getSchemas().get(collection.substring(collection.lastIndexOf('/') + 1)).getProperties())
			.doesNotContainKey("body");
	}

	@Test
	void swaggerUiAndConfigAreServedWhenEnabled() throws Exception {
		mockMvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
		mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk())
			.andExpect(content().string(org.hamcrest.Matchers.containsString("Swagger UI")));
		mockMvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk())
			.andExpect(jsonPath("$.filter").value("true"))
			.andExpect(jsonPath("$.withCredentials").value(true));
	}

	@Test
	void creatorAnalyticsComparisonLaunchAndReportDocumentTheirParametersAndValueMeanings() throws Exception {
		OpenAPI api = docs();
		var compare = api.getPaths().get("/api/creator-analytics/compare").getGet();
		assertThat(compare.getOperationId()).isEqualTo("CreatorAnalytics_compare");
		assertThat(compare.getSecurity()).anySatisfy(r -> assertThat(r).containsKey("sessionCookie"));
		assertThat(compare.getDescription()).contains("로그인 세션").contains("baseFrom").contains("equalDays").contains("trendMonths")
			.contains("진행 중").contains("BASE_ZERO").contains("OUT_OF_RETENTION").contains("insights").contains("observation")
			.contains("단정하지 않");
		assertThat(compare.getParameters()).extracting(p -> p.getName()).contains("scope", "serviceIds", "collectionId", "from", "to",
				"baseFrom", "baseTo", "equalDays", "trendMonths");
		var launch = api.getPaths().get("/api/creator-analytics/launch-performance").getGet();
		assertThat(launch.getOperationId()).isEqualTo("CreatorAnalytics_launchPerformance");
		assertThat(launch.getSecurity()).anySatisfy(r -> assertThat(r).containsKey("sessionCookie"));
		assertThat(launch.getDescription()).contains("NOT_RECORDED").contains("실제 배포 시각이 아니다").contains("추적하지 않는다");
		var report = api.getPaths().get("/api/creator-analytics/report").getGet();
		assertThat(report.getDescription()).contains("baseFrom").contains("equalDays").contains("인사이트");
		assertThat(report.getParameters()).extracting(p -> p.getName()).contains("baseFrom", "baseTo", "equalDays");
		var dash = api.getPaths().get("/api/creator-analytics/dashboard").getGet();
		assertThat(dash.getDescription()).contains("groups").contains("AI 검색").contains("compare");
		assertThat(api.getPaths().get("/api/services/{serviceId}/events/{type}").getPost().getDescription()).contains("검색로봇");
	}

	@Test
	void redirectsDownloadsAndEmptyResponsesKeepTheirActualFormats() throws Exception {
		OpenAPI api = docs();
		assertThat(api.getPaths().get("/api/auth/login/google").getGet().getResponses())
			.containsKeys("302", "400", "503").doesNotContainKey("200");
		assertThat(api.getPaths().get("/api/services/{id}/launch").getGet().getResponses().get("302").getHeaders())
			.containsKey("Location");
		assertThat(api.getPaths().get("/api/creator-analytics/report").getGet().getResponses().get("200").getContent())
			.containsOnlyKeys("application/pdf", "text/csv");
		assertThat(api.getPaths().get("/api/creator-analytics/report").getGet().getResponses().get("200")
			.getHeaders().get("Content-Disposition").getDescription()).contains("attachment");
		for (String path : new String[] { "/api/inquiries/{id}/attachments/{attachmentId}",
				"/api/admin/inquiries/{id}/attachments/{attachmentId}" }) {
			assertThat(api.getPaths().get(path).getGet().getResponses().get("200")
				.getHeaders().get("Content-Disposition").getDescription()).contains("inline");
		}
		assertThat(api.getPaths().get("/api/inquiries/attachments").getPost().getRequestBody().getContent())
			.containsKey("multipart/form-data");
		var example = (java.util.Map<?, ?>) api.getPaths().get("/api/auth/logout").getPost()
			.getResponses().get("200").getContent().get("application/json").getExample();
		assertThat(example.containsKey("data")).isTrue();
		assertThat(example.get("data")).isNull();
	}

	private static void assertReferences(JsonNode root, JsonNode node) {
		if (node.has("$ref")) {
			String ref = node.get("$ref").asText();
			if (ref.startsWith("#/")) {
				assertThat(root.at(ref.substring(1)).isMissingNode()).as(ref).isFalse();
			}
		}
		node.forEach(child -> assertReferences(root, child));
	}

	private static String requestSchema(Operation operation) {
		return operation.getRequestBody().getContent().get("application/json").getSchema().get$ref();
	}
}
