package com.webter.domain.notice.controller;

import com.webter.domain.notice.dto.NoticeDto.AdminSummary;
import com.webter.domain.notice.dto.NoticeDto.Create;
import com.webter.domain.notice.dto.NoticeDto.Detail;
import com.webter.domain.notice.dto.NoticeDto.Page;
import com.webter.domain.notice.dto.NoticeDto.Pin;
import com.webter.domain.notice.dto.NoticeDto.Reason;
import com.webter.domain.notice.dto.NoticeDto.Summary;
import com.webter.domain.notice.dto.NoticeDto.Update;
import com.webter.domain.notice.service.NoticeService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 공지사항. 목록·상세는 누구나 읽고(비로그인 포함), 작성·수정·고정·삭제는 운영진만 한다. */
@Tag(name = "공지사항", description = "공지사항 관련 API")
@RestController
@RequiredArgsConstructor
public class NoticeController {

	private final NoticeService notices;

	@GetMapping("/api/notices")
	@Operation(operationId = "Notice_list",
		summary = "공개 공지 목록 조회",
		description = "로그인 없이 호출할 수 있다. 공개 공지를 페이지 단위로 조회한다. page는 0부터 시작한다.")
	public ApiResponse<Page<Summary>> list(@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(notices.list(page));
	}

	@GetMapping("/api/notices/{id}")
	@Operation(operationId = "Notice_detail",
		summary = "공개 공지 상세 조회",
		description = "로그인 없이 호출할 수 있다. 공개 공지 상세를 조회한다.")
	public ApiResponse<Detail> detail(@PathVariable long id) {
		return ApiResponse.ok(notices.detail(id));
	}

	@GetMapping("/api/admin/notices")
	@Operation(operationId = "Notice_adminList",
		summary = "운영진 공지 목록 조회",
		description = "운영진 전용. 운영진 공지 목록을 조회한다.",
		tags = { "운영진 - 공지사항" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Page<AdminSummary>> adminList(Authentication auth, @RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(notices.adminList(CurrentViewer.id(auth), page));
	}

	@PostMapping("/api/admin/notices")
	@Operation(operationId = "Notice_create",
		summary = "공지 작성",
		description = "운영진 전용. 운영진이 공지를 작성한다. 알림 발송 방식은 생성 요청에서 선택한다.",
		tags = { "운영진 - 공지사항" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminSummary> create(Authentication auth, @Valid @RequestBody Create body) {
		return ApiResponse.ok(notices.create(CurrentViewer.id(auth), body));
	}

	@PutMapping("/api/admin/notices/{id}")
	@Operation(operationId = "Notice_update",
		summary = "공지 수정",
		description = "운영진 전용. 운영진이 공지 내용을 수정한다. 수정 요청에서는 알림 발송 방식을 변경하지 않는다.",
		tags = { "운영진 - 공지사항" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminSummary> update(Authentication auth, @PathVariable long id, @Valid @RequestBody Update body) {
		return ApiResponse.ok(notices.update(CurrentViewer.id(auth), id, body));
	}

	@PutMapping("/api/admin/notices/{id}/pin")
	@Operation(operationId = "Notice_pin",
		summary = "공지 고정 상태 변경",
		description = "운영진 전용. 공지 고정 상태를 변경한다.",
		tags = { "운영진 - 공지사항" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminSummary> pin(Authentication auth, @PathVariable long id, @Valid @RequestBody Pin body) {
		return ApiResponse.ok(notices.pin(CurrentViewer.id(auth), id, body.pinned()));
	}

	@PostMapping("/api/admin/notices/{id}/delete")
	@Operation(operationId = "Notice_delete",
		summary = "공지 삭제",
		description = "운영진 전용. 공지를 삭제한다.",
		tags = { "운영진 - 공지사항" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(Authentication auth, @PathVariable long id, @Valid @RequestBody Reason body) {
		notices.delete(CurrentViewer.id(auth), id, body.reason());
		return ApiResponse.ok();
	}

}
