package com.webter.domain.user.controller;

import com.webter.domain.user.service.ReflectionService;
import com.webter.domain.user.service.ReflectionService.PublicEntry;
import com.webter.domain.user.service.ReflectionService.PublicPage;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "개발 일지", description = "개발 일지 관련 API")
@RestController
@RequestMapping("/api/services/{serviceId}/reflections")
@RequiredArgsConstructor
public class ServiceReflectionController {

	private final ReflectionService reflections;

	@GetMapping
	@Operation(operationId = "ServiceReflection_list",
		summary = "서비스의 제작 일지 목록 조회",
		description = "로그인 없이 조회한다. 공개 서비스에 연결된 공개(PUBLIC) 일지만 최근 수정순으로 돌려준다. 비공개 일지는 작성자도 이 목록에서는 보이지 않으며 내 일지 API로 본다. 응답의 canWrite는 로그인한 사용자가 이 서비스에 일지를 쓸 수 있는 제작자(개인 서비스 소유자, 팀 서비스의 팀 소유자·관리자)인지를 나타낸다. 조회 수와 반응 정보는 없다.")
	public ApiResponse<PublicPage> list(@PathVariable long serviceId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, Authentication authentication) {
		return ApiResponse.ok(reflections.publicList(serviceId, CurrentViewer.id(authentication), page, size));
	}

	@GetMapping("/{id}")
	@Operation(operationId = "ServiceReflection_get",
		summary = "서비스의 제작 일지 본문 조회",
		description = "로그인 없이 공개(PUBLIC) 일지 본문을 조회한다. 비공개 일지는 작성자와 팀 서비스의 팀 소유자·관리자에게만 열리고, 그 밖에는 404를 돌려준다. 응답의 canManage는 수정·삭제·공개 전환 권한이 있는지를 나타낸다.")
	public ApiResponse<PublicEntry> get(@PathVariable long serviceId, @PathVariable UUID id, Authentication authentication) {
		return ApiResponse.ok(reflections.publicGet(serviceId, id, CurrentViewer.id(authentication)));
	}

}
