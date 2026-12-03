package com.webter.domain.savedfolder.controller;

import static com.webter.global.security.CurrentViewer.require;

import com.webter.domain.savedfolder.dto.FolderDtos.CopyPreview;
import com.webter.domain.savedfolder.dto.FolderDtos.CopyResult;
import com.webter.domain.savedfolder.dto.FolderDtos.Folder;
import com.webter.domain.savedfolder.dto.FolderDtos.Impact;
import com.webter.domain.savedfolder.dto.FolderDtos.Item;
import com.webter.domain.savedfolder.dto.FolderDtos.Overview;
import com.webter.domain.savedfolder.dto.FolderRequests;
import com.webter.domain.savedfolder.service.SavedFolderService;
import com.webter.global.response.ApiResponse;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 개인 저장 폴더: 로그인 회원 본인만 쓴다(공개·공유 없음). 모든 경로는 SecurityConfig에서 회원 인증을 요구한다. */
@RestController
@RequiredArgsConstructor
public class SavedFolderController {

	private final SavedFolderService folders;

	/** 폴더 트리와 전체·미분류 수. */
	@GetMapping("/api/users/me/folders")
	public ApiResponse<Overview> overview(Authentication authentication) {
		return ApiResponse.ok(folders.overview(require(authentication)));
	}

	/** 저장한 서비스 목록. scope=ALL|UNCLASSIFIED|FOLDER(+folderId), sort=LATEST|OLDEST|MANUAL. */
	@GetMapping("/api/users/me/folders/items")
	public ApiResponse<List<Item>> items(@RequestParam(required = false) String scope,
			@RequestParam(required = false) Long folderId, @RequestParam(required = false) String sort,
			Authentication authentication) {
		return ApiResponse.ok(folders.items(require(authentication), scope, folderId, sort));
	}

	@PostMapping("/api/users/me/folders")
	public ResponseEntity<ApiResponse<Folder>> create(@Valid @RequestBody FolderRequests.Create body,
			Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(folders.create(require(authentication), body)));
	}

	@PutMapping("/api/users/me/folders/{id}")
	public ApiResponse<Folder> rename(@PathVariable long id, @Valid @RequestBody FolderRequests.Rename body,
			Authentication authentication) {
		return ApiResponse.ok(folders.rename(require(authentication), id, body.name()));
	}

	@PostMapping("/api/users/me/folders/{id}/move")
	public ApiResponse<Overview> move(@PathVariable long id, @Valid @RequestBody FolderRequests.Move body,
			Authentication authentication) {
		return ApiResponse.ok(folders.move(require(authentication), id, body));
	}

	@GetMapping("/api/users/me/folders/{id}/impact")
	public ApiResponse<Impact> impact(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(folders.impact(require(authentication), id));
	}

	@DeleteMapping("/api/users/me/folders/{id}")
	public ApiResponse<Void> delete(@PathVariable long id, Authentication authentication) {
		folders.delete(require(authentication), id);
		return ApiResponse.ok();
	}

	@PostMapping("/api/users/me/folders/{id}/items")
	public ResponseEntity<ApiResponse<Void>> addItem(@PathVariable long id, @Valid @RequestBody FolderRequests.ItemAdd body,
			Authentication authentication) {
		folders.addItem(require(authentication), id, body.serviceId());
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok());
	}

	@DeleteMapping("/api/users/me/folders/{id}/items/{serviceId}")
	public ApiResponse<Void> removeItem(@PathVariable long id, @PathVariable long serviceId, Authentication authentication) {
		folders.removeItem(require(authentication), id, serviceId);
		return ApiResponse.ok();
	}

	@PostMapping("/api/users/me/folders/{id}/items/{serviceId}/move")
	public ApiResponse<Void> moveItem(@PathVariable long id, @PathVariable long serviceId,
			@Valid @RequestBody FolderRequests.ItemMove body, Authentication authentication) {
		folders.moveItem(require(authentication), id, serviceId, body.index());
		return ApiResponse.ok();
	}

	/** 저장한 서비스가 속할 폴더를 한 번에 지정한다(빈 목록이면 미분류). */
	@PutMapping("/api/users/me/folders/services/{serviceId}")
	public ApiResponse<List<String>> assign(@PathVariable long serviceId, @Valid @RequestBody FolderRequests.Assign body,
			Authentication authentication) {
		return ApiResponse.ok(folders.assign(require(authentication), serviceId, body.folderIds()));
	}

	/** 모음터 복사 전 점검: 포함·제외 수와 한도 위반. */
	@GetMapping("/api/users/me/folders/{id}/copy-preview")
	public ApiResponse<CopyPreview> preview(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(folders.preview(require(authentication), id));
	}

	/** 폴더를 개인 모음터로 복사한다. */
	@PostMapping("/api/users/me/folders/{id}/copy-to-collection")
	public ResponseEntity<ApiResponse<CopyResult>> copy(@PathVariable long id, @Valid @RequestBody FolderRequests.Copy body,
			Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(folders.copy(require(authentication), id, body)));
	}

}
