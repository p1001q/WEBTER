package com.webter.domain.inquiry.controller;

import com.webter.domain.community.service.CommunityMembers;
import com.webter.domain.inquiry.dto.InquiryDto.AppealWrite;
import com.webter.domain.inquiry.dto.InquiryDto.Answer;
import com.webter.domain.inquiry.dto.InquiryDto.AttachmentView;
import com.webter.domain.inquiry.dto.InquiryDto.Detail;
import com.webter.domain.inquiry.dto.InquiryDto.SanctionOverview;
import com.webter.domain.inquiry.dto.InquiryDto.Summary;
import com.webter.domain.inquiry.dto.InquiryDto.Write;
import com.webter.domain.inquiry.service.InquiryAttachmentStore;
import com.webter.domain.inquiry.service.InquiryService;
import com.webter.domain.inquiry.service.SanctionAppealService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 비공개 운영 문의와 제재 이의 제기. 모두 로그인한 회원 본인(또는 운영진) 전용이며 비회원은 접근할 수 없다. 첨부는 이 컨트롤러의
 * 다운로드 API로만 내려가고 공개 이미지 주소로는 노출되지 않는다.
 */
@RestController
@RequiredArgsConstructor
public class InquiryController {

	private final InquiryService inquiries;

	private final InquiryAttachmentStore attachments;

	private final SanctionAppealService appeals;

	private final CommunityMembers members;

	@PostMapping("/api/inquiries")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<Detail> create(Authentication auth, @Valid @RequestBody Write body) {
		return ApiResponse.ok(inquiries.create(CurrentViewer.require(auth), body));
	}

	@GetMapping("/api/inquiries")
	public ApiResponse<List<Summary>> mine(Authentication auth) {
		return ApiResponse.ok(inquiries.mine(CurrentViewer.require(auth)));
	}

	@GetMapping("/api/inquiries/{id}")
	public ApiResponse<Detail> detail(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(inquiries.detail(CurrentViewer.require(auth), id));
	}

	@PutMapping("/api/inquiries/{id}")
	public ApiResponse<Detail> update(Authentication auth, @PathVariable long id, @Valid @RequestBody Write body) {
		return ApiResponse.ok(inquiries.update(CurrentViewer.require(auth), id, body));
	}

	@DeleteMapping("/api/inquiries/{id}")
	public ApiResponse<Void> cancel(Authentication auth, @PathVariable long id) {
		inquiries.cancel(CurrentViewer.require(auth), id);
		return ApiResponse.ok();
	}

	/** 첨부 이미지를 비공개 경로에 올린다(multipart, 파트 이름 file). 응답의 id를 문의 등록·수정에 넘긴다. */
	@PostMapping(path = "/api/inquiries/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AttachmentView> upload(Authentication auth, @RequestParam("file") MultipartFile file) {
		UUID me = CurrentViewer.require(auth);
		members.requireWriter(me);
		return ApiResponse.ok(attachments.upload(me, file));
	}

	@GetMapping("/api/inquiries/{id}/attachments/{attachmentId}")
	public ResponseEntity<byte[]> download(Authentication auth, @PathVariable long id, @PathVariable long attachmentId) {
		return file(inquiries.attachment(CurrentViewer.require(auth), id, attachmentId));
	}

	// ---- 제재 이의 제기(제재 회원도 본인 인증 뒤에 쓸 수 있는 제한 경로) ----

	@GetMapping("/api/me/sanction")
	public ApiResponse<SanctionOverview> sanction(Authentication auth) {
		return ApiResponse.ok(appeals.overview(CurrentViewer.require(auth)));
	}

	@PostMapping("/api/me/sanction/appeals")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<Detail> appeal(Authentication auth, @Valid @RequestBody AppealWrite body) {
		return ApiResponse.ok(appeals.appeal(CurrentViewer.require(auth), body.body()));
	}

	@GetMapping("/api/me/sanction/appeals/{id}")
	public ApiResponse<Detail> appealDetail(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(appeals.appealDetail(CurrentViewer.require(auth), id));
	}

	// ---- 운영진 ----

	@GetMapping("/api/admin/inquiries")
	public ApiResponse<List<Summary>> queue(Authentication auth, @RequestParam(required = false) String status,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(inquiries.queue(CurrentViewer.id(auth), status, page));
	}

	@GetMapping("/api/admin/inquiries/{id}")
	public ApiResponse<Detail> adminDetail(Authentication auth, @PathVariable long id) {
		members.requireAdmin(CurrentViewer.id(auth));
		return ApiResponse.ok(inquiries.detail(CurrentViewer.id(auth), id));
	}

	@PostMapping("/api/admin/inquiries/{id}/start")
	public ApiResponse<Void> start(Authentication auth, @PathVariable long id) {
		inquiries.startProcessing(CurrentViewer.id(auth), id);
		return ApiResponse.ok();
	}

	@PostMapping("/api/admin/inquiries/{id}/answer")
	public ApiResponse<Void> answer(Authentication auth, @PathVariable long id, @Valid @RequestBody Answer body) {
		inquiries.answer(CurrentViewer.id(auth), id, body.content());
		return ApiResponse.ok();
	}

	@GetMapping("/api/admin/inquiries/{id}/attachments/{attachmentId}")
	public ResponseEntity<byte[]> adminDownload(Authentication auth, @PathVariable long id,
			@PathVariable long attachmentId) {
		members.requireAdmin(CurrentViewer.id(auth));
		return file(inquiries.attachment(CurrentViewer.id(auth), id, attachmentId));
	}

	private static ResponseEntity<byte[]> file(InquiryAttachmentStore.Content content) {
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(content.contentType()))
			.cacheControl(CacheControl.noStore().cachePrivate())
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.inline().filename(content.filename()).build().toString())
			.header("X-Content-Type-Options", "nosniff")
			.body(content.bytes());
	}

}
