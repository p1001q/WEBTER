package com.webter.domain.collection.controller;

import static com.webter.global.security.CurrentViewer.admin;
import static com.webter.global.security.CurrentViewer.id;
import static com.webter.global.security.CurrentViewer.require;

import com.webter.domain.collection.dto.CollectionDtos.Detail;
import com.webter.domain.collection.dto.CollectionDtos.Item;
import com.webter.domain.collection.dto.CollectionDtos.LikeResult;
import com.webter.domain.collection.dto.CollectionDtos.Mine;
import com.webter.domain.collection.dto.CollectionDtos.Node;
import com.webter.domain.collection.dto.CollectionDtos.SaveResult;
import com.webter.domain.collection.dto.CollectionDtos.SavedCollection;
import com.webter.domain.collection.dto.CollectionDtos.NodeImpact;
import com.webter.domain.collection.dto.CollectionDtos.Summary;
import com.webter.domain.collection.dto.CollectionRequests;
import com.webter.domain.collection.service.CollectionService;
import com.webter.global.response.ApiResponse;
import com.webter.global.response.PageResult;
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

/** 모음터 탐색·상세와 관리(분류·포함 서비스·공개 설정)·좋아요. 조회는 로그인 없이 가능하고 공개 범위는 서비스 계층이 검사한다. */
@RestController
@RequiredArgsConstructor
public class CollectionController {

	private final CollectionService collections;

	@PostMapping("/api/collections")
	public ResponseEntity<ApiResponse<Detail>> create(@Valid @RequestBody CollectionRequests.Create body,
			Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(collections.create(require(authentication), body)));
	}

	@GetMapping("/api/collections")
	public ApiResponse<PageResult<Summary>> explore(@RequestParam(required = false) String sort,
			@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, Authentication authentication) {
		return ApiResponse.ok(collections.explore(sort, q, page, size, id(authentication)));
	}

	@GetMapping("/api/collections/{id}")
	public ApiResponse<Detail> detail(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(collections.detail(id, id(authentication), admin(authentication)));
	}

	@PutMapping("/api/collections/{id}")
	public ApiResponse<Detail> update(@PathVariable long id, @Valid @RequestBody CollectionRequests.Update body,
			Authentication authentication) {
		return ApiResponse.ok(collections.update(id, require(authentication), body));
	}

	@PutMapping("/api/collections/{id}/visibility")
	public ApiResponse<Detail> visibility(@PathVariable long id, @Valid @RequestBody CollectionRequests.VisibilityChange body,
			Authentication authentication) {
		return ApiResponse.ok(collections.setVisibility(id, require(authentication), body.visibility()));
	}

	@DeleteMapping("/api/collections/{id}")
	public ApiResponse<Void> delete(@PathVariable long id, Authentication authentication) {
		collections.delete(id, require(authentication));
		return ApiResponse.ok();
	}

	// ---------- 분류 ----------

	@PostMapping("/api/collections/{id}/nodes")
	public ResponseEntity<ApiResponse<Node>> createNode(@PathVariable long id,
			@Valid @RequestBody CollectionRequests.NodeCreate body, Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(collections.createNode(id, require(authentication), body)));
	}

	@PutMapping("/api/collections/{id}/nodes/{nodeId}")
	public ApiResponse<Node> renameNode(@PathVariable long id, @PathVariable long nodeId,
			@Valid @RequestBody CollectionRequests.NodeRename body, Authentication authentication) {
		return ApiResponse.ok(collections.renameNode(id, nodeId, require(authentication), body.name()));
	}

	@PostMapping("/api/collections/{id}/nodes/{nodeId}/move")
	public ApiResponse<Detail> moveNode(@PathVariable long id, @PathVariable long nodeId,
			@Valid @RequestBody CollectionRequests.NodeMove body, Authentication authentication) {
		return ApiResponse.ok(collections.moveNode(id, nodeId, require(authentication), body));
	}

	@GetMapping("/api/collections/{id}/nodes/{nodeId}/impact")
	public ApiResponse<NodeImpact> impact(@PathVariable long id, @PathVariable long nodeId, Authentication authentication) {
		return ApiResponse.ok(collections.impact(id, nodeId, require(authentication)));
	}

	@DeleteMapping("/api/collections/{id}/nodes/{nodeId}")
	public ApiResponse<Void> deleteNode(@PathVariable long id, @PathVariable long nodeId, Authentication authentication) {
		collections.deleteNode(id, nodeId, require(authentication));
		return ApiResponse.ok();
	}

	// ---------- 포함 서비스 ----------

	@PostMapping("/api/collections/{id}/items")
	public ResponseEntity<ApiResponse<Item>> addItem(@PathVariable long id,
			@Valid @RequestBody CollectionRequests.ItemCreate body, Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(collections.addItem(id, require(authentication), body)));
	}

	@PostMapping("/api/collections/{id}/items/{itemId}/move")
	public ApiResponse<Detail> moveItem(@PathVariable long id, @PathVariable long itemId,
			@Valid @RequestBody CollectionRequests.ItemMove body, Authentication authentication) {
		return ApiResponse.ok(collections.moveItem(id, itemId, require(authentication), body));
	}

	@DeleteMapping("/api/collections/{id}/items/{itemId}")
	public ApiResponse<Void> removeItem(@PathVariable long id, @PathVariable long itemId, Authentication authentication) {
		collections.removeItem(id, itemId, require(authentication));
		return ApiResponse.ok();
	}

	// ---------- 좋아요 ----------

	@PutMapping("/api/collections/{id}/like")
	public ApiResponse<LikeResult> like(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(collections.like(id, require(authentication), true));
	}

	@DeleteMapping("/api/collections/{id}/like")
	public ApiResponse<LikeResult> unlike(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(collections.like(id, require(authentication), false));
	}

	// ---------- 저장 ----------

	@PutMapping("/api/collections/{id}/save")
	public ApiResponse<SaveResult> save(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(collections.save(id, require(authentication), true));
	}

	@DeleteMapping("/api/collections/{id}/save")
	public ApiResponse<SaveResult> unsave(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(collections.save(id, require(authentication), false));
	}

	/** 내가 저장한 모음터(서비스 저장 목록과 별개). */
	@GetMapping("/api/users/me/saved-collections")
	public ApiResponse<List<SavedCollection>> savedCollections(Authentication authentication) {
		return ApiResponse.ok(collections.savedBy(require(authentication)));
	}

	// ---------- 목록 ----------

	@GetMapping("/api/teams/{teamId}/collections")
	public ApiResponse<PageResult<Summary>> ofTeam(@PathVariable long teamId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, Authentication authentication) {
		return ApiResponse.ok(collections.ofTeam(teamId, page, size, id(authentication)));
	}

	@GetMapping("/api/users/me/collections")
	public ApiResponse<Mine> mine(Authentication authentication) {
		return ApiResponse.ok(collections.mine(require(authentication)));
	}

	@GetMapping("/api/users/{userId}/collections")
	public ApiResponse<PageResult<Summary>> ofUser(@PathVariable UUID userId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, Authentication authentication) {
		return ApiResponse.ok(collections.ofUser(userId, page, size, id(authentication)));
	}

	@GetMapping("/api/services/{serviceId}/collections")
	public ApiResponse<PageResult<Summary>> ofService(@PathVariable long serviceId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
			Authentication authentication) {
		return ApiResponse.ok(collections.ofService(serviceId, page, size, id(authentication)));
	}

}
