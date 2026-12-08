package com.webter.domain.campaign.controller;

import com.webter.domain.analytics.service.CampaignMetricsService;
import com.webter.domain.campaign.dto.CampaignDtos.Active;
import com.webter.domain.campaign.dto.CampaignDtos.AdminView;
import com.webter.domain.campaign.dto.CampaignDtos.CampaignView;
import com.webter.domain.campaign.dto.CampaignDtos.Create;
import com.webter.domain.campaign.dto.CampaignDtos.Qr;
import com.webter.domain.campaign.dto.CampaignDtos.Reason;
import com.webter.domain.campaign.dto.CampaignDtos.Resolution;
import com.webter.domain.campaign.dto.CampaignDtos.ShortLinkCreate;
import com.webter.domain.campaign.dto.CampaignDtos.ShortLinkView;
import com.webter.domain.campaign.dto.CampaignDtos.Update;
import com.webter.domain.campaign.service.CampaignService;
import com.webter.domain.campaign.service.ShortLinkService;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 캠페인(제작자)·단축 링크(공개 해석)·관리자 조치 API. 상태 변경은 모두 소유자 또는 운영진만 가능하다. */
@Tag(name = "홍보 캠페인·단축 링크", description = "홍보 캠페인·단축 링크 관련 API")
@RestController
@RequiredArgsConstructor
public class CampaignController {

	private final CampaignService campaigns;
	private final ShortLinkService shortLinks;
	private final CampaignMetricsService metrics;

	// ---- 제작자 ----

	@PostMapping("/api/campaigns")
	@Operation(operationId = "Campaign_create",
		summary = "캠페인 생성",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 소유한 대상의 targetType·targetId와 캠페인 정보를 전달해 홍보 캠페인을 만든다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	public ResponseEntity<ApiResponse<CampaignView>> create(@jakarta.validation.Valid @RequestBody Create body, Authentication auth) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(campaigns.create(CurrentViewer.require(auth), body)));
	}

	@GetMapping("/api/campaigns")
	@Operation(operationId = "Campaign_list",
		summary = "내 캠페인 목록 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 캠페인 목록을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<CampaignView>> list(@RequestParam(required = false) String targetType,
			@RequestParam(required = false) String targetId, Authentication auth) {
		return ApiResponse.ok(campaigns.list(CurrentViewer.require(auth), targetType, targetId));
	}

	@GetMapping("/api/campaigns/{id}")
	@Operation(operationId = "Campaign_get",
		summary = "캠페인 상세 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 캠페인 상세를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CampaignView> get(@PathVariable long id, Authentication auth) {
		return ApiResponse.ok(campaigns.get(CurrentViewer.require(auth), id));
	}

	@PutMapping("/api/campaigns/{id}")
	@Operation(operationId = "Campaign_update",
		summary = "캠페인 정보 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 캠페인 정보를 수정한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CampaignView> update(@PathVariable long id, @jakarta.validation.Valid @RequestBody Update body, Authentication auth) {
		if (body == null) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return ApiResponse.ok(campaigns.update(CurrentViewer.require(auth), id, body.name(), body.channel()));
	}

	@PutMapping("/api/campaigns/{id}/active")
	@Operation(operationId = "Campaign_active",
		summary = "캠페인 활성 상태 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. active 값으로 소유한 캠페인의 활성 상태를 변경한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CampaignView> active(@PathVariable long id, @RequestBody Active body, Authentication auth) {
		if (body == null || body.active() == null) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return ApiResponse.ok(campaigns.setActive(CurrentViewer.require(auth), id, body.active()));
	}

	@PostMapping("/api/campaigns/{id}/end")
	@Operation(operationId = "Campaign_end",
		summary = "캠페인 종료",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인 캠페인을 종료한다. 실제 상태 전환 가능 여부는 서버에서 확인한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CampaignView> end(@PathVariable long id, Authentication auth) {
		return ApiResponse.ok(campaigns.end(CurrentViewer.require(auth), id));
	}

	@PutMapping("/api/campaigns/{id}/qr")
	@Operation(operationId = "Campaign_qr",
		summary = "캠페인 QR 코드 설정 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. active·expiresAt으로 캠페인 QR 코드의 사용 여부와 만료 시각을 설정한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CampaignView> qr(@PathVariable long id, @RequestBody Qr body, Authentication auth) {
		if (body == null) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return ApiResponse.ok(campaigns.setQr(CurrentViewer.require(auth), id, body.active(), body.expiresAt()));
	}

	/** 소유자 전용 성과. 팀 소속원·다른 회원은 캠페인이 없는 것과 같은 응답을 받는다. */
	@GetMapping("/api/campaigns/{id}/metrics")
	@Operation(operationId = "Campaign_metrics",
		summary = "캠페인 성과 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 캠페인 소유자만 from·to 기간의 성과를 조회할 수 있다. 타인 및 팀 소속원에게는 404로 응답한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<CampaignMetricsService.Metrics> metrics(@PathVariable long id, @RequestParam LocalDate from,
			@RequestParam LocalDate to, Authentication auth) {
		return ApiResponse.ok(metrics.read(CurrentViewer.require(auth), id, from, to));
	}

	// ---- 단축 링크 ----

	/** 공개 중인 내부 대상의 기본 단축 링크 발급(멱등). 외부 주소는 받지 않는다. */
	@PostMapping("/api/short-links")
	@Operation(operationId = "Campaign_createShortLink",
		summary = "기본 단축 링크 발급",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 공개 중인 내부 대상의 기본 단축 링크를 발급한다. 같은 대상의 반복 요청은 같은 링크를 사용하며 외부 URL은 받지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ShortLinkView> createShortLink(@RequestBody ShortLinkCreate body, Authentication auth) {
		CurrentViewer.require(auth);
		if (body == null) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return ApiResponse.ok(shortLinks.createDefault(body.targetType(), body.targetId()));
	}

	/** 공개 해석. 상태가 OK일 때만 서버가 만든 내부 경로를 돌려준다. */
	@GetMapping("/api/short-links/{code}/resolve")
	@Operation(operationId = "Campaign_resolve",
		summary = "단축 링크 이동 대상 확인",
		description = "로그인 없이 호출할 수 있다. 로그인 없이 단축 코드의 현재 상태를 확인한다. 상태가 OK일 때만 응답의 내부 경로로를 이동한다.")
	public ApiResponse<Resolution> resolve(@PathVariable String code) {
		return ApiResponse.ok(shortLinks.resolve(code));
	}

	// ---- 운영진(/api/admin/** 은 ADMIN 권한 필요) ----

	@GetMapping("/api/admin/campaigns")
	@Operation(operationId = "Campaign_adminList",
		summary = "운영진 캠페인 목록 조회",
		description = "운영진 전용. 운영진 캠페인 목록을 조회한다.",
		tags = { "운영진 - 홍보 캠페인·단축 링크" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<AdminView>> adminList(@RequestParam(required = false) Long campaignId,
			@RequestParam(required = false) String ownerId, @RequestParam(defaultValue = "50") int limit) {
		return ApiResponse.ok(campaigns.adminList(campaignId, ownerId, limit));
	}

	@PostMapping("/api/admin/campaigns/{id}/disable")
	@Operation(operationId = "Campaign_adminDisable",
		summary = "운영진 캠페인 비활성화",
		description = "운영진 전용. 사유와 함께 캠페인을 운영 비활성화한다.",
		tags = { "운영진 - 홍보 캠페인·단축 링크" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminView> adminDisable(@PathVariable long id, @RequestBody(required = false) Reason body, Authentication auth) {
		return ApiResponse.ok(campaigns.adminSet(adminId(auth), id, "CAMPAIGN", true, body == null ? null : body.reason()));
	}

	@PostMapping("/api/admin/campaigns/{id}/enable")
	@Operation(operationId = "Campaign_adminEnable",
		summary = "운영진 캠페인 활성화",
		description = "운영진 전용. 운영 조치로 비활성화한 캠페인을 다시 활성화한다.",
		tags = { "운영진 - 홍보 캠페인·단축 링크" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminView> adminEnable(@PathVariable long id, Authentication auth) {
		return ApiResponse.ok(campaigns.adminSet(adminId(auth), id, "CAMPAIGN", false, null));
	}

	@PostMapping("/api/admin/campaigns/{id}/qr/disable")
	@Operation(operationId = "Campaign_adminQrDisable",
		summary = "운영진 QR 코드 비활성화",
		description = "운영진 전용. 사유와 함께 캠페인 QR 코드를 운영 비활성화한다.",
		tags = { "운영진 - 홍보 캠페인·단축 링크" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminView> adminQrDisable(@PathVariable long id, @RequestBody(required = false) Reason body, Authentication auth) {
		return ApiResponse.ok(campaigns.adminSet(adminId(auth), id, "QR", true, body == null ? null : body.reason()));
	}

	@PostMapping("/api/admin/campaigns/{id}/qr/enable")
	@Operation(operationId = "Campaign_adminQrEnable",
		summary = "운영진 QR 코드 활성화",
		description = "운영진 전용. 운영 조치로 비활성화한 QR 코드를 다시 활성화한다.",
		tags = { "운영진 - 홍보 캠페인·단축 링크" },
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<AdminView> adminQrEnable(@PathVariable long id, Authentication auth) {
		return ApiResponse.ok(campaigns.adminSet(adminId(auth), id, "QR", false, null));
	}

	private static UUID adminId(Authentication auth) {
		if (!CurrentViewer.admin(auth)) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		return CurrentViewer.require(auth);
	}

}
