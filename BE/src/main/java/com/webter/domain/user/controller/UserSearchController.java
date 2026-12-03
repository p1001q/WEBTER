package com.webter.domain.user.controller;

import com.webter.domain.user.dto.UserSearchResponse;
import com.webter.domain.user.dto.UserSearchResponse.Item;
import com.webter.domain.user.service.UserSearchService;
import com.webter.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "회원 탐색", description = "회원 탐색 관련 API")
@RestController
@RequestMapping("/api/users/search")
@RequiredArgsConstructor
public class UserSearchController {

	private final UserSearchService search;

	@GetMapping
	@Operation(operationId = "UserSearch_search",
		summary = "회원 검색",
		description = "로그인 없이 호출할 수 있다. 검색어 q로 회원을 검색한다. page는 0부터 시작하고 size 기본값은 20이다.")
	public ApiResponse<UserSearchResponse> search(@RequestParam(defaultValue = "") String q,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(search.search(q, page, size));
	}

	public record ServiceOwner(Item user) {
	}

	@GetMapping("/service-owner")
	@Operation(operationId = "UserSearch_serviceOwner",
		summary = "서비스 검색에서 먼저 보여 줄 회원 조회",
		description = "로그인 없이 호출할 수 있다. 서비스 검색어 q와 가장 잘 맞는 회원 한 명을 돌려주고, 없으면 user가 null이다. 우선순위는 공개 아이디 완전 일치, 닉네임 완전 일치, 부분 일치 순이다. 같은 닉네임의 회원이 여럿이거나 부분 일치 비율이 같은 회원이 여럿이면 한 명을 고르지 않는다. 이 회원의 서비스는 /api/users/{id}/services로 이어서 조회한다.")
	public ApiResponse<ServiceOwner> serviceOwner(@RequestParam(defaultValue = "") String q) {
		return ApiResponse.ok(new ServiceOwner(search.bestServiceOwner(q)));
	}

}
