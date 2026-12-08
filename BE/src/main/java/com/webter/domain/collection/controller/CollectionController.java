package com.webter.domain.collection.controller;

import static com.webter.global.security.CurrentViewer.admin;
import static com.webter.global.security.CurrentViewer.id;
import static com.webter.global.security.CurrentViewer.require;

import com.webter.domain.collection.dto.CollectionDtos.Detail;
import com.webter.domain.collection.dto.CollectionDtos.Item;
import com.webter.domain.collection.dto.CollectionDtos.LikeResult;
import com.webter.domain.collection.dto.CollectionDtos.Mine;
import com.webter.domain.collection.dto.CollectionDtos.Node;
import com.webter.domain.collection.dto.CollectionDtos.NodeImpact;
import com.webter.domain.collection.dto.CollectionDtos.SaveResult;
import com.webter.domain.collection.dto.CollectionDtos.SavedCollection;
import com.webter.domain.collection.dto.CollectionDtos.Summary;
import com.webter.domain.collection.dto.CollectionRequests;
import com.webter.domain.collection.service.CollectionService;
import com.webter.global.response.ApiResponse;
import com.webter.global.response.PageResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 컬렉션 탐색·상세와 관리(분류·포함 서비스·공개 설정)·좋아요. 조회는 로그인 없이 가능하고 공개 설정는 서비스 계층이 검사한다. */
@Tag(name = "컬렉션", description = "컬렉션 관련 API")
@RestController
@RequiredArgsConstructor
public class CollectionController {

	private final CollectionService collections;

	@PostMapping("/api/collections")
	@Operation(operationId = "Collection_create",
		summary = "컬렉션 생성",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. title·summary·visibility와 개인 또는 팀 ownership을 전달해 컬렉션을 생성한다. 팀 소유이면 teamId를 함께 전달한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	public ResponseEntity<ApiResponse<Detail>> create(@Valid @RequestBody CollectionRequests.Create body,
			Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(collections.create(require(authentication), body)));
	}

	@GetMapping("/api/collections")
	@Operation(operationId = "Collection_explore",
		summary = "공개 컬렉션 탐색",
		description = "로그인 없이 호출할 수 있다. 검색어 q와 정렬 조건으로 공개 컬렉션을 탐색한다. page는 0부터 시작하며 size 기본값은 20이다.")
	public ApiResponse<PageResult<Summary>> explore(@RequestParam(required = false) String sort,
			@RequestParam(required = false) String q, @RequestParam(required = false) String owner,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
			Authentication authentication) {
		return ApiResponse.ok(collections.explore(sort, q, owner, page, size, id(authentication)));
	}

	@GetMapping("/api/collections/{id}")
	@Operation(operationId = "Collection_detail",
		summary = "컬렉션 상세 조회",
		description = "로그인 없이 호출할 수 있다. 분류 트리와 포함 서비스를 함께 조회한다. 비공개 컬렉션은 조회자의 소유·팀 권한을 확인한다.")
	public ApiResponse<Detail> detail(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(collections.detail(id, id(authentication), admin(authentication)));
	}

	@PutMapping("/api/collections/{id}")
	@Operation(operationId = "Collection_update",
		summary = "컬렉션 정보 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 제목·한 줄 소개·상세 설명·커버 이미지를 수정한다. 컬렉션 관리 권한이 필요하다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> update(@PathVariable long id, @Valid @RequestBody CollectionRequests.Update body,
			Authentication authentication) {
		return ApiResponse.ok(collections.update(id, require(authentication), body));
	}

	@PutMapping("/api/collections/{id}/visibility")
	@Operation(operationId = "Collection_visibility",
		summary = "컬렉션 공개 설정 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. visibility를 PUBLIC 또는 PRIVATE로 변경한다. 컬렉션 관리 권한이 필요하다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> visibility(@PathVariable long id, @Valid @RequestBody CollectionRequests.VisibilityChange body,
			Authentication authentication) {
		return ApiResponse.ok(collections.setVisibility(id, require(authentication), body.visibility()));
	}

	@DeleteMapping("/api/collections/{id}")
	@Operation(operationId = "Collection_delete",
		summary = "컬렉션 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 컬렉션을 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(@PathVariable long id, Authentication authentication) {
		collections.delete(id, require(authentication));
		return ApiResponse.ok();
	}

	// ---------- 분류 ----------

	@PostMapping("/api/collections/{id}/nodes")
	@Operation(operationId = "Collection_createNode",
		summary = "컬렉션 분류 추가",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. parentId와 name으로 분류를 추가한다. parentId가 없으면 최상위 분류에 추가한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	public ResponseEntity<ApiResponse<Node>> createNode(@PathVariable long id,
			@Valid @RequestBody CollectionRequests.NodeCreate body, Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(collections.createNode(id, require(authentication), body)));
	}

	@PutMapping("/api/collections/{id}/nodes/{nodeId}")
	@Operation(operationId = "Collection_renameNode",
		summary = "컬렉션 분류 이름 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 컬렉션 분류 이름을 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Node> renameNode(@PathVariable long id, @PathVariable long nodeId,
			@Valid @RequestBody CollectionRequests.NodeRename body, Authentication authentication) {
		return ApiResponse.ok(collections.renameNode(id, nodeId, require(authentication), body.name()));
	}

	@PostMapping("/api/collections/{id}/nodes/{nodeId}/move")
	@Operation(operationId = "Collection_moveNode",
		summary = "컬렉션 분류 이동",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. parentId와 index로 분류의 상위 위치와 순서를 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> moveNode(@PathVariable long id, @PathVariable long nodeId,
			@Valid @RequestBody CollectionRequests.NodeMove body, Authentication authentication) {
		return ApiResponse.ok(collections.moveNode(id, nodeId, require(authentication), body));
	}

	@GetMapping("/api/collections/{id}/nodes/{nodeId}/impact")
	@Operation(operationId = "Collection_impact",
		summary = "컬렉션 분류 삭제 영향 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 분류를 삭제하기 전에 영향을 받는 하위 분류와 포함 서비스를 확인한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<NodeImpact> impact(@PathVariable long id, @PathVariable long nodeId, Authentication authentication) {
		return ApiResponse.ok(collections.impact(id, nodeId, require(authentication)));
	}

	@DeleteMapping("/api/collections/{id}/nodes/{nodeId}")
	@Operation(operationId = "Collection_deleteNode",
		summary = "컬렉션 분류 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 컬렉션 분류를 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> deleteNode(@PathVariable long id, @PathVariable long nodeId, Authentication authentication) {
		collections.deleteNode(id, nodeId, require(authentication));
		return ApiResponse.ok();
	}

	// ---------- 포함 서비스 ----------

	@PostMapping("/api/collections/{id}/items")
	@Operation(operationId = "Collection_addItem",
		summary = "컬렉션 서비스 추가",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. serviceId와 선택한 nodeId로 컬렉션에 서비스를 포함한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	public ResponseEntity<ApiResponse<Item>> addItem(@PathVariable long id,
			@Valid @RequestBody CollectionRequests.ItemCreate body, Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(collections.addItem(id, require(authentication), body)));
	}

	@PostMapping("/api/collections/{id}/items/{itemId}/move")
	@Operation(operationId = "Collection_moveItem",
		summary = "컬렉션 서비스 이동",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. nodeId와 index로 포함 서비스의 분류와 순서를 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> moveItem(@PathVariable long id, @PathVariable long itemId,
			@Valid @RequestBody CollectionRequests.ItemMove body, Authentication authentication) {
		return ApiResponse.ok(collections.moveItem(id, itemId, require(authentication), body));
	}

	@DeleteMapping("/api/collections/{id}/items/{itemId}")
	@Operation(operationId = "Collection_removeItem",
		summary = "컬렉션 서비스 제거",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 컬렉션에서 포함 서비스를 제거한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> removeItem(@PathVariable long id, @PathVariable long itemId, Authentication authentication) {
		collections.removeItem(id, itemId, require(authentication));
		return ApiResponse.ok();
	}

	// ---------- 좋아요 ----------

	@PutMapping("/api/collections/{id}/like")
	@Operation(operationId = "Collection_like",
		summary = "컬렉션 좋아요",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 컬렉션을 좋아요한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<LikeResult> like(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(collections.like(id, require(authentication), true));
	}

	@DeleteMapping("/api/collections/{id}/like")
	@Operation(operationId = "Collection_unlike",
		summary = "컬렉션 좋아요 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 컬렉션 좋아요를 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<LikeResult> unlike(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(collections.like(id, require(authentication), false));
	}

	// ---------- 저장 ----------

	@PutMapping("/api/collections/{id}/save")
	@Operation(operationId = "Collection_save",
		summary = "컬렉션 저장",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 공개 컬렉션을 본인 저장 목록에 추가한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<SaveResult> save(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(collections.save(id, require(authentication), true));
	}

	@DeleteMapping("/api/collections/{id}/save")
	@Operation(operationId = "Collection_unsave",
		summary = "컬렉션 저장 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 컬렉션 저장을 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<SaveResult> unsave(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(collections.save(id, require(authentication), false));
	}

	/** 내가 저장한 컬렉션(서비스 저장 목록과 별개). */
	@GetMapping("/api/users/me/saved-collections")
	@Operation(operationId = "Collection_savedCollections",
		summary = "내가 저장한 컬렉션 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인이 저장한 컬렉션 목록을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<SavedCollection>> savedCollections(Authentication authentication) {
		return ApiResponse.ok(collections.savedBy(require(authentication)));
	}

	// ---------- 목록 ----------

	@GetMapping("/api/teams/{teamId}/collections")
	@Operation(operationId = "Collection_ofTeam",
		summary = "팀 컬렉션 목록 조회",
		description = "로그인 없이 호출할 수 있다. 팀 컬렉션 목록을 조회한다.")
	public ApiResponse<PageResult<Summary>> ofTeam(@PathVariable long teamId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, Authentication authentication) {
		return ApiResponse.ok(collections.ofTeam(teamId, page, size, id(authentication)));
	}

	@GetMapping("/api/users/me/collections")
	@Operation(operationId = "Collection_mine",
		summary = "내 컬렉션 목록 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 컬렉션 목록을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Mine> mine(Authentication authentication) {
		return ApiResponse.ok(collections.mine(require(authentication)));
	}

	@GetMapping("/api/users/{userId}/collections")
	@Operation(operationId = "Collection_ofUser",
		summary = "회원 컬렉션 목록 조회",
		description = "로그인 없이 호출할 수 있다. relation이 비어 있거나 made이면 회원이 만든 컬렉션(개인·소유자/관리자인 팀), included이면 그 회원의 공개 서비스가 담긴 다른 쪽의 공개 컬렉션을 조회한다.")
	public ApiResponse<PageResult<Summary>> ofUser(@PathVariable UUID userId, @RequestParam(required = false) String relation,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
			Authentication authentication) {
		return ApiResponse.ok(collections.ofUser(userId, relation, page, size, id(authentication)));
	}

	@GetMapping("/api/services/{serviceId}/collections")
	@Operation(operationId = "Collection_ofService",
		summary = "서비스가 포함된 컬렉션 조회",
		description = "로그인 없이 호출할 수 있다. 서비스가 포함된 컬렉션을 조회한다.")
	public ApiResponse<PageResult<Summary>> ofService(@PathVariable long serviceId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
			Authentication authentication) {
		return ApiResponse.ok(collections.ofService(serviceId, page, size, id(authentication)));
	}

}
