package com.webter.domain.webservice.controller;

import com.webter.domain.webservice.dto.ScorePeriod;
import com.webter.domain.webservice.dto.ServicePageResponse;
import com.webter.domain.webservice.dto.ServiceResponse;
import com.webter.domain.webservice.dto.ServiceSearchCondition;
import com.webter.domain.webservice.dto.ServiceSort;
import com.webter.domain.webservice.entity.AvailabilityStatus;
import com.webter.domain.webservice.entity.DeviceCode;
import com.webter.domain.webservice.entity.LanguageCode;
import com.webter.domain.webservice.entity.PriceType;
import com.webter.domain.webservice.entity.ProjectType;
import com.webter.domain.webservice.service.ServiceQueryService;
import com.webter.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 서비스 목록·상세 조회. 로그인 없이 쓸 수 있다(공개 서비스만). */
@Tag(name = "서비스 탐색", description = "서비스 탐색 관련 API")
@RestController
@RequestMapping("/api/services")
@RequiredArgsConstructor
public class WebServiceController {

	private final ServiceQueryService queries;

	/**
	 * 공개 서비스 목록. 필터는 여러 값을 쉼표로 보내며(같은 항목 안은 OR, 항목 사이는 AND), 정렬은
	 * LATEST·TRENDING·POPULAR(period로 기간 선택)·RELEVANCE(검색어 필요)이다. page는 0부터 시작한다.
	 */
	@GetMapping
	@Operation(operationId = "WebService_list",
		summary = "공개 서비스 검색·필터·정렬",
		description = "로그인 없이 호출할 수 있다. 검색어·카테고리·태그·기기·가격 등으로 공개 서비스를 검색한다. 다중 필터는 쉼표로 전달하며 같은 항목은 OR, 항목 사이는 AND이다. page는 0부터 시작한다. RELEVANCE 정렬에는 검색어가 필요하다. ownerKind(SOLO·TEAM)로 등록 주체를 거르고, reverse=true는 정렬 방향을 뒤집으며, preferCategory의 서비스를 먼저 보여 준다(reverse이면 나중에).")
	public ApiResponse<ServicePageResponse> list(@RequestParam(required = false) String q,
			@RequestParam(required = false) List<String> category, @RequestParam(required = false) String tag,
			@RequestParam(required = false) List<ProjectType> type,
			@RequestParam(required = false) List<DeviceCode> device,
			@RequestParam(required = false) List<PriceType> price,
			@RequestParam(required = false) Long team, @RequestParam(required = false) java.util.UUID ownerUser,
			@RequestParam(required = false) List<LanguageCode> language,
			@RequestParam(required = false) List<AvailabilityStatus> availability,
			@RequestParam(required = false) ServiceSort sort, @RequestParam(required = false) ScorePeriod period,
			@RequestParam(required = false) com.webter.domain.webservice.dto.OwnerKind ownerKind,
			@RequestParam(defaultValue = "false") boolean reverse,
			@RequestParam(required = false) List<String> preferCategory,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "0") int size) {
		return ApiResponse.ok(queries.list(new ServiceSearchCondition(q, category, tag, type, device, price, team, ownerUser,
				language, availability, sort, period, ownerKind, reverse, preferCategory, page, size)));
	}

	@GetMapping("/category-counts")
	@Operation(operationId = "WebService_categoryCounts",
		summary = "카테고리별 운영 중 서비스 수",
		description = "로그인 없이 호출할 수 있다. 운영 중인 공개 서비스의 전체 수와 카테고리 코드별 수를 돌려준다. 한 서비스가 여러 카테고리에 속하면 각각에 센다.")
	public ApiResponse<com.webter.domain.webservice.repository.ServiceQueryRepository.CategoryCounts> categoryCounts() {
		return ApiResponse.ok(queries.categoryCounts());
	}

	@GetMapping("/{id}")
	@Operation(operationId = "WebService_detail",
		summary = "서비스 상세 조회",
		description = "로그인 없이 호출할 수 있다. 서비스 상세 정보를 조회한다. 비공개·제재 상태 및 조회자 권한에 따라 접근이 제한된다.")
	public ApiResponse<ServiceResponse> detail(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(queries.detail(id, Viewers.of(authentication)));
	}

}
