package com.webter.domain.category.controller;

import com.webter.domain.category.dto.CategoryResponse;
import com.webter.domain.category.repository.CategoryRepository;
import com.webter.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 서비스 용도 카테고리 목록. 로그인 없이 조회한다. */
@Tag(name = "카테고리", description = "카테고리 관련 API")
@RestController
@RequestMapping("/api/categories")
@RequiredArgsConstructor
public class CategoryController {

	private final CategoryRepository categories;

	@GetMapping
	@Operation(operationId = "Category_list",
		summary = "활성 카테고리 목록 조회",
		description = "로그인 없이 호출할 수 있다. 활성 카테고리 목록을 조회한다.")
	@Transactional(readOnly = true)
	public ApiResponse<List<CategoryResponse>> list() {
		return ApiResponse.ok(categories.findByActiveTrueOrderBySortOrderAsc().stream().map(CategoryResponse::of).toList());
	}

}
