package com.webter.domain.webservice.controller;

import com.webter.domain.webservice.dto.AvailabilityRequest;
import com.webter.domain.webservice.dto.ServiceRequest;
import com.webter.domain.webservice.dto.ServiceResponse;
import com.webter.domain.webservice.dto.UrlCheckRequest;
import com.webter.domain.webservice.dto.UrlCheckResponse;
import com.webter.domain.webservice.dto.VersionRequest;
import com.webter.domain.webservice.service.ServiceCommandService;
import com.webter.domain.webservice.service.ServiceQueryService.Viewer;
import com.webter.domain.webservice.service.ServiceQueryService;
import com.webter.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 서비스 등록·수정·삭제와 운영 상태·버전 기록 관리. 가입을 완료한 회원만 쓸 수 있고 수정·삭제는 등록자와 관리자만 한다. */
@Tag(name = "서비스 관리", description = "서비스 관리 관련 API")
@RestController
@RequiredArgsConstructor
public class ServiceCommandController {

	private final ServiceCommandService commands;

	private final ServiceQueryService queries;

	@PostMapping("/api/services")
	@Operation(operationId = "ServiceCommand_create",
		summary = "서비스 등록",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 로그인한 제작자가 개인 또는 팀 소유 서비스를 등록한다. 성공 시 201과 등록한 서비스 정보를 반환한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	public ResponseEntity<ApiResponse<ServiceResponse>> create(@Valid @RequestBody ServiceRequest body,
			Authentication authentication) {
		Viewer viewer = Viewers.require(authentication);
		long id = commands.create(viewer.userId(), body);
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(queries.detail(id, viewer)));
	}

	@PutMapping("/api/services/{id}")
	@Operation(operationId = "ServiceCommand_update",
		summary = "서비스 정보 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 서비스 정보를 수정한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ServiceResponse> update(@PathVariable long id, @Valid @RequestBody ServiceRequest body,
			Authentication authentication) {
		Viewer viewer = Viewers.require(authentication);
		commands.update(id, viewer, body);
		return ApiResponse.ok(queries.detail(id, viewer));
	}

	@DeleteMapping("/api/services/{id}")
	@Operation(operationId = "ServiceCommand_delete",
		summary = "서비스 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 서비스를 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(@PathVariable long id, Authentication authentication) {
		commands.delete(id, Viewers.require(authentication));
		return ApiResponse.ok();
	}

	/** 운영 중/운영 중지 전환. 운영 중지는 사유가 필요하다. */
	@PutMapping("/api/services/{id}/availability")
	@Operation(operationId = "ServiceCommand_availability",
		summary = "서비스 운영 상태 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 서비스를 운영 중 또는 운영 중지로 변경한다. 운영 중지 시 사유를 함께 전달한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ServiceResponse> availability(@PathVariable long id,
			@Valid @RequestBody AvailabilityRequest body, Authentication authentication) {
		Viewer viewer = Viewers.require(authentication);
		commands.changeAvailability(id, viewer, body);
		return ApiResponse.ok(queries.detail(id, viewer));
	}

	/** 버전 기록을 보낸 목록으로 맞춘다(id가 있으면 수정, 없으면 추가, 빠진 기록은 삭제). */
	@PutMapping("/api/services/{id}/versions")
	@Operation(operationId = "ServiceCommand_versions",
		summary = "서비스 버전 기록 일괄 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 전달한 목록으로 버전 기록 전체를 맞춘다. id가 있으면 수정, 없으면 추가하며 목록에서 빠진 기존 기록은 삭제된다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ServiceResponse> versions(@PathVariable long id,
			@RequestBody List<@Valid VersionRequest> body, Authentication authentication) {
		Viewer viewer = Viewers.require(authentication);
		commands.replaceVersions(id, viewer, body);
		return ApiResponse.ok(queries.detail(id, viewer));
	}

	/** 서비스 주소 검사(형식·중복·접속). 결과는 항상 200이고 state로 구분한다. */
	@PostMapping("/api/services/url-check")
	@Operation(operationId = "ServiceCommand_checkUrl",
		summary = "서비스 URL 검사",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 서비스 URL의 형식·중복·접속 가능 여부를 검사한다. 검사 결과는 HTTP 200 응답의 data.state로 구분한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<UrlCheckResponse> checkUrl(@Valid @RequestBody UrlCheckRequest body,
			Authentication authentication) {
		Viewers.require(authentication);
		return ApiResponse.ok(commands.checkUrl(body));
	}

	/** 내가 등록한 서비스 전체(비공개·운영 중지 포함, 최신순). */
	@GetMapping("/api/users/me/services")
	@Operation(operationId = "ServiceCommand_mine",
		summary = "내가 등록한 서비스 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내가 등록한 서비스를 최신순으로 조회한다. 비공개 및 운영 중지 서비스도 포함한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<ServiceResponse>> mine(Authentication authentication) {
		return ApiResponse.ok(queries.mine(Viewers.require(authentication)));
	}

}
