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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 개인 저장 폴더: 로그인 회원 본인만 쓴다(공개·공유 없음). 모든 경로는 SecurityConfig에서 회원 인증을 요구한다. */
@Tag(name = "개인 저장 폴더", description = "개인 저장 폴더 관련 API")
@RestController
@RequiredArgsConstructor
public class SavedFolderController {

	private final SavedFolderService folders;

	/** 폴더 트리와 전체·미분류 수. */
	@GetMapping("/api/users/me/folders")
	@Operation(operationId = "SavedFolder_overview",
		summary = "내 저장 폴더 트리 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인의 비공개 저장 폴더 트리와 전체·미분류 서비스 수를을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Overview> overview(Authentication authentication) {
		return ApiResponse.ok(folders.overview(require(authentication)));
	}

	/** 저장한 서비스 목록. scope=ALL|UNCLASSIFIED|FOLDER(+folderId), sort=LATEST|OLDEST|MANUAL. */
	@GetMapping("/api/users/me/folders/items")
	@Operation(operationId = "SavedFolder_items",
		summary = "저장한 서비스 목록 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. scope는 ALL·UNCLASSIFIED·FOLDER이며 FOLDER에는 folderId가 필요하다. sort는 LATEST·OLDEST·MANUAL을 사용한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<Item>> items(@RequestParam(required = false) String scope,
			@RequestParam(required = false) Long folderId, @RequestParam(required = false) String sort,
			Authentication authentication) {
		return ApiResponse.ok(folders.items(require(authentication), scope, folderId, sort));
	}

	@PostMapping("/api/users/me/folders")
	@Operation(operationId = "SavedFolder_create",
		summary = "저장 폴더 생성",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 이름과 상위 폴더를 전달해 본인의 비공개 저장 폴더를 생성한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	public ResponseEntity<ApiResponse<Folder>> create(@Valid @RequestBody FolderRequests.Create body,
			Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(folders.create(require(authentication), body)));
	}

	@PutMapping("/api/users/me/folders/{id}")
	@Operation(operationId = "SavedFolder_rename",
		summary = "저장 폴더 이름 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 저장 폴더 이름을 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Folder> rename(@PathVariable long id, @Valid @RequestBody FolderRequests.Rename body,
			Authentication authentication) {
		return ApiResponse.ok(folders.rename(require(authentication), id, body.name()));
	}

	@PostMapping("/api/users/me/folders/{id}/move")
	@Operation(operationId = "SavedFolder_move",
		summary = "저장 폴더 이동",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 상위 폴더와 순서를 지정해 본인의 저장 폴더를 이동한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Overview> move(@PathVariable long id, @Valid @RequestBody FolderRequests.Move body,
			Authentication authentication) {
		return ApiResponse.ok(folders.move(require(authentication), id, body));
	}

	@GetMapping("/api/users/me/folders/{id}/impact")
	@Operation(operationId = "SavedFolder_impact",
		summary = "저장 폴더 삭제 영향 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 폴더를 삭제하기 전에 영향을 받는 하위 폴더와 서비스를 확인한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Impact> impact(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(folders.impact(require(authentication), id));
	}

	@DeleteMapping("/api/users/me/folders/{id}")
	@Operation(operationId = "SavedFolder_delete",
		summary = "저장 폴더 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 저장 폴더를 삭제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(@PathVariable long id, Authentication authentication) {
		folders.delete(require(authentication), id);
		return ApiResponse.ok();
	}

	@PostMapping("/api/users/me/folders/{id}/items")
	@Operation(operationId = "SavedFolder_addItem",
		summary = "폴더에 서비스 추가",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 폴더에 서비스를 추가한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	public ResponseEntity<ApiResponse<Void>> addItem(@PathVariable long id, @Valid @RequestBody FolderRequests.ItemAdd body,
			Authentication authentication) {
		folders.addItem(require(authentication), id, body.serviceId());
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok());
	}

	@DeleteMapping("/api/users/me/folders/{id}/items/{serviceId}")
	@Operation(operationId = "SavedFolder_removeItem",
		summary = "폴더에서 서비스 제거",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 지정한 서비스의 폴더 소속을 해제한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> removeItem(@PathVariable long id, @PathVariable long serviceId, Authentication authentication) {
		folders.removeItem(require(authentication), id, serviceId);
		return ApiResponse.ok();
	}

	@PostMapping("/api/users/me/folders/{id}/items/{serviceId}/move")
	@Operation(operationId = "SavedFolder_moveItem",
		summary = "폴더 내 서비스 순서 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 폴더 내 서비스 순서를 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> moveItem(@PathVariable long id, @PathVariable long serviceId,
			@Valid @RequestBody FolderRequests.ItemMove body, Authentication authentication) {
		folders.moveItem(require(authentication), id, serviceId, body.index());
		return ApiResponse.ok();
	}

	/** 저장한 서비스가 속할 폴더를 한 번에 지정한다(빈 목록이면 미분류). */
	@PutMapping("/api/users/me/folders/services/{serviceId}")
	@Operation(operationId = "SavedFolder_assign",
		summary = "서비스 저장 폴더 일괄 지정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 서비스가 속할 폴더 ID 목록을 한 번에 지정한다. 빈 목록이면 미분류로 둔다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<String>> assign(@PathVariable long serviceId, @Valid @RequestBody FolderRequests.Assign body,
			Authentication authentication) {
		return ApiResponse.ok(folders.assign(require(authentication), serviceId, body.folderIds()));
	}

	/** 컬렉션 복사 전 점검: 포함·제외 수와 한도 위반. */
	@GetMapping("/api/users/me/folders/{id}/copy-preview")
	@Operation(operationId = "SavedFolder_preview",
		summary = "컬렉션 복사 미리보기",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 폴더를 컬렉션으로 복사하기 전에 포함·제외 서비스 수와 한도 위반을 확인한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CopyPreview> preview(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(folders.preview(require(authentication), id));
	}

	/** 폴더를 개인 컬렉션으로 복사한다. */
	@PostMapping("/api/users/me/folders/{id}/copy-to-collection")
	@Operation(operationId = "SavedFolder_copy",
		summary = "저장 폴더를 컬렉션으로 복사",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인의 저장 폴더를 개인 컬렉션으로 복사한다. 원본 폴더는 유지한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	public ResponseEntity<ApiResponse<CopyResult>> copy(@PathVariable long id, @Valid @RequestBody FolderRequests.Copy body,
			Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(folders.copy(require(authentication), id, body)));
	}

}
