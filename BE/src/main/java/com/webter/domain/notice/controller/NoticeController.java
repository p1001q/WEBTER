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
@RestController
@RequiredArgsConstructor
public class NoticeController {

	private final NoticeService notices;

	@GetMapping("/api/notices")
	public ApiResponse<Page<Summary>> list(@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(notices.list(page));
	}

	@GetMapping("/api/notices/{id}")
	public ApiResponse<Detail> detail(@PathVariable long id) {
		return ApiResponse.ok(notices.detail(id));
	}

	@GetMapping("/api/admin/notices")
	public ApiResponse<Page<AdminSummary>> adminList(Authentication auth, @RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(notices.adminList(CurrentViewer.id(auth), page));
	}

	@PostMapping("/api/admin/notices")
	public ApiResponse<AdminSummary> create(Authentication auth, @Valid @RequestBody Create body) {
		return ApiResponse.ok(notices.create(CurrentViewer.id(auth), body));
	}

	@PutMapping("/api/admin/notices/{id}")
	public ApiResponse<AdminSummary> update(Authentication auth, @PathVariable long id, @Valid @RequestBody Update body) {
		return ApiResponse.ok(notices.update(CurrentViewer.id(auth), id, body));
	}

	@PutMapping("/api/admin/notices/{id}/pin")
	public ApiResponse<AdminSummary> pin(Authentication auth, @PathVariable long id, @Valid @RequestBody Pin body) {
		return ApiResponse.ok(notices.pin(CurrentViewer.id(auth), id, body.pinned()));
	}

	@PostMapping("/api/admin/notices/{id}/delete")
	public ApiResponse<Void> delete(Authentication auth, @PathVariable long id, @Valid @RequestBody Reason body) {
		notices.delete(CurrentViewer.id(auth), id, body.reason());
		return ApiResponse.ok();
	}

}
