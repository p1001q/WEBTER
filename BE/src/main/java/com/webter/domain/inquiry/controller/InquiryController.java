package com.webter.domain.inquiry.controller;

import com.webter.domain.community.service.CommunityMembers;
import com.webter.domain.inquiry.dto.InquiryDto.Answer;
import com.webter.domain.inquiry.dto.InquiryDto.AppealWrite;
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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "1:1 문의·이의 제기", description = "1:1 문의·이의 제기 관련 API")
@RestController
@RequiredArgsConstructor
public class InquiryController {

	private final InquiryService inquiries;

	private final InquiryAttachmentStore attachments;

	private final SanctionAppealService appeals;

	private final CommunityMembers members;

	@PostMapping("/api/inquiries")
	@Operation(operationId = "Inquiry_create",
		summary = "1:1 문의 작성",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 문의 내용과 선택한 첨부 ID로 비공개 운영 문의를 작성한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<Detail> create(Authentication auth, @Valid @RequestBody Write body) {
		return ApiResponse.ok(inquiries.create(CurrentViewer.require(auth), body));
	}

	@GetMapping("/api/inquiries")
	@Operation(operationId = "Inquiry_mine",
		summary = "내 문의 목록 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인이 작성한 비공개 문의 목록을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<Summary>> mine(Authentication auth) {
		return ApiResponse.ok(inquiries.mine(CurrentViewer.require(auth)));
	}

	@GetMapping("/api/inquiries/{id}")
	@Operation(operationId = "Inquiry_detail",
		summary = "내 문의 상세 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인이 작성한 문의의 내용과 처리 상태를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> detail(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(inquiries.detail(CurrentViewer.require(auth), id));
	}

	@PutMapping("/api/inquiries/{id}")
	@Operation(operationId = "Inquiry_update",
		summary = "내 문의 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 답변 전의 본인 문의 내용을 수정한다. 이용 제한 계정은 이의 제기 문의만 수정할 수 있다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> update(Authentication auth, @PathVariable long id, @Valid @RequestBody Write body) {
		return ApiResponse.ok(inquiries.update(CurrentViewer.require(auth), id, body));
	}

	@DeleteMapping("/api/inquiries/{id}")
	@Operation(operationId = "Inquiry_cancel",
		summary = "내 문의 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인의 문의를 취소한다. 이용 제한 계정은 이의 제기 문의만 취소할 수 있다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> cancel(Authentication auth, @PathVariable long id) {
		inquiries.cancel(CurrentViewer.require(auth), id);
		return ApiResponse.ok();
	}

	/** 첨부 이미지를 비공개 경로에 올린다(multipart, 파트 이름 file). 응답의 id를 문의 등록·수정에 넘긴다. */
	@PostMapping(path = "/api/inquiries/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@Operation(operationId = "Inquiry_upload",
		summary = "문의 첨부 이미지 업로드",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. multipart/form-data의 file 파트로 비공개 첨부 이미지를 업로드한다. 응답 ID를 문의 작성·수정에 전달한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AttachmentView> upload(Authentication auth, @RequestParam("file") MultipartFile file) {
		UUID me = CurrentViewer.require(auth);
		members.requireWriter(me);
		return ApiResponse.ok(attachments.upload(me, file));
	}

	@GetMapping("/api/inquiries/{id}/attachments/{attachmentId}")
	@Operation(operationId = "Inquiry_download",
		summary = "내 문의 첨부 다운로드",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인 문의의 비공개 첨부 파일을 인증된 다운로드 응답으로 받는다. 공개 이미지 URL로 제공하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ResponseEntity<byte[]> download(Authentication auth, @PathVariable long id, @PathVariable long attachmentId) {
		return file(inquiries.attachment(CurrentViewer.require(auth), id, attachmentId));
	}

	// ---- 제재 이의 제기(제재 회원도 본인 인증 뒤에 쓸 수 있는 제한 경로) ----

	@GetMapping("/api/me/sanction")
	@Operation(operationId = "Inquiry_sanction",
		summary = "내 제재 현황 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 제재 현황을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<SanctionOverview> sanction(Authentication auth) {
		return ApiResponse.ok(appeals.overview(CurrentViewer.require(auth)));
	}

	@PostMapping("/api/me/sanction/appeals")
	@Operation(operationId = "Inquiry_appeal",
		summary = "제재 이의 제기",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인의 현재 제재에 대해 이의를 제기한다. 이용 제한 계정도 로그인 후 호출할 수 있다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<Detail> appeal(Authentication auth, @Valid @RequestBody AppealWrite body) {
		return ApiResponse.ok(appeals.appeal(CurrentViewer.require(auth), body.body()));
	}

	@GetMapping("/api/me/sanction/appeals/{id}")
	@Operation(operationId = "Inquiry_appealDetail",
		summary = "내 이의 제기 상세 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 이의 제기 상세를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> appealDetail(Authentication auth, @PathVariable long id) {
		return ApiResponse.ok(appeals.appealDetail(CurrentViewer.require(auth), id));
	}

	// ---- 운영진 ----

	@GetMapping("/api/admin/inquiries")
	@Operation(operationId = "Inquiry_queue",
		summary = "운영진 문의 목록 조회",
		description = "운영진 전용. 운영진 문의 목록을 조회한다.",
		tags = { "운영진 - 문의·이의 제기" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<Summary>> queue(Authentication auth, @RequestParam(required = false) String status,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.ok(inquiries.queue(CurrentViewer.id(auth), status, page));
	}

	@GetMapping("/api/admin/inquiries/{id}")
	@Operation(operationId = "Inquiry_adminDetail",
		summary = "운영진 문의 상세 조회",
		description = "운영진 전용. 운영진 문의 상세를 조회한다.",
		tags = { "운영진 - 문의·이의 제기" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Detail> adminDetail(Authentication auth, @PathVariable long id) {
		members.requireAdmin(CurrentViewer.id(auth));
		return ApiResponse.ok(inquiries.detail(CurrentViewer.id(auth), id));
	}

	@PostMapping("/api/admin/inquiries/{id}/start")
	@Operation(operationId = "Inquiry_start",
		summary = "문의 처리 시작",
		description = "운영진 전용. 문의 처리를 시작하고 처리 상태를 갱신한다.",
		tags = { "운영진 - 문의·이의 제기" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> start(Authentication auth, @PathVariable long id) {
		inquiries.startProcessing(CurrentViewer.id(auth), id);
		return ApiResponse.ok();
	}

	@PostMapping("/api/admin/inquiries/{id}/answer")
	@Operation(operationId = "Inquiry_answer",
		summary = "문의 답변 등록",
		description = "운영진 전용. 문의에 운영진 답변을 등록한다.",
		tags = { "운영진 - 문의·이의 제기" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> answer(Authentication auth, @PathVariable long id, @Valid @RequestBody Answer body) {
		inquiries.answer(CurrentViewer.id(auth), id, body.content());
		return ApiResponse.ok();
	}

	@GetMapping("/api/admin/inquiries/{id}/attachments/{attachmentId}")
	@Operation(operationId = "Inquiry_adminDownload",
		summary = "운영진 문의 첨부 다운로드",
		description = "운영진 전용. 운영진 권한으로 문의 첨부 이미지를 다운로드한다. 공개 이미지 URL은 제공하지 않는다.",
		tags = { "운영진 - 문의·이의 제기" },
		security = @SecurityRequirement(name = "sessionCookie"))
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
