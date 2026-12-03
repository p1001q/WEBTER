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

/** 캠페인(제작자)·단축 주소(공개 해석)·관리자 조치 API. 상태 변경은 모두 소유자 또는 운영진만 가능하다. */
@RestController
@RequiredArgsConstructor
public class CampaignController {

	private final CampaignService campaigns;
	private final ShortLinkService shortLinks;
	private final CampaignMetricsService metrics;

	// ---- 제작자 ----

	@PostMapping("/api/campaigns")
	public ResponseEntity<ApiResponse<CampaignView>> create(@RequestBody Create body, Authentication auth) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(campaigns.create(CurrentViewer.require(auth), body)));
	}

	@GetMapping("/api/campaigns")
	public ApiResponse<List<CampaignView>> list(@RequestParam(required = false) String targetType,
			@RequestParam(required = false) String targetId, Authentication auth) {
		return ApiResponse.ok(campaigns.list(CurrentViewer.require(auth), targetType, targetId));
	}

	@GetMapping("/api/campaigns/{id}")
	public ApiResponse<CampaignView> get(@PathVariable long id, Authentication auth) {
		return ApiResponse.ok(campaigns.get(CurrentViewer.require(auth), id));
	}

	@PutMapping("/api/campaigns/{id}")
	public ApiResponse<CampaignView> update(@PathVariable long id, @RequestBody Update body, Authentication auth) {
		if (body == null) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return ApiResponse.ok(campaigns.update(CurrentViewer.require(auth), id, body.name(), body.channel()));
	}

	@PutMapping("/api/campaigns/{id}/active")
	public ApiResponse<CampaignView> active(@PathVariable long id, @RequestBody Active body, Authentication auth) {
		if (body == null || body.active() == null) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return ApiResponse.ok(campaigns.setActive(CurrentViewer.require(auth), id, body.active()));
	}

	@PostMapping("/api/campaigns/{id}/end")
	public ApiResponse<CampaignView> end(@PathVariable long id, Authentication auth) {
		return ApiResponse.ok(campaigns.end(CurrentViewer.require(auth), id));
	}

	@PutMapping("/api/campaigns/{id}/qr")
	public ApiResponse<CampaignView> qr(@PathVariable long id, @RequestBody Qr body, Authentication auth) {
		if (body == null) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return ApiResponse.ok(campaigns.setQr(CurrentViewer.require(auth), id, body.active(), body.expiresAt()));
	}

	/** 소유자 전용 성과. 팀 소속원·다른 회원은 캠페인이 없는 것과 같은 응답을 받는다. */
	@GetMapping("/api/campaigns/{id}/metrics")
	public ApiResponse<CampaignMetricsService.Metrics> metrics(@PathVariable long id, @RequestParam LocalDate from,
			@RequestParam LocalDate to, Authentication auth) {
		return ApiResponse.ok(metrics.read(CurrentViewer.require(auth), id, from, to));
	}

	// ---- 단축 주소 ----

	/** 공개 중인 내부 대상의 기본 단축 링크 발급(멱등). 외부 주소는 받지 않는다. */
	@PostMapping("/api/short-links")
	public ApiResponse<ShortLinkView> createShortLink(@RequestBody ShortLinkCreate body, Authentication auth) {
		CurrentViewer.require(auth);
		if (body == null) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return ApiResponse.ok(shortLinks.createDefault(body.targetType(), body.targetId()));
	}

	/** 공개 해석. 상태가 OK일 때만 서버가 만든 내부 경로를 돌려준다. */
	@GetMapping("/api/short-links/{code}/resolve")
	public ApiResponse<Resolution> resolve(@PathVariable String code) {
		return ApiResponse.ok(shortLinks.resolve(code));
	}

	// ---- 운영진(/api/admin/** 은 ADMIN 권한 필요) ----

	@GetMapping("/api/admin/campaigns")
	public ApiResponse<List<AdminView>> adminList(@RequestParam(required = false) Long campaignId,
			@RequestParam(required = false) String ownerId, @RequestParam(defaultValue = "50") int limit) {
		return ApiResponse.ok(campaigns.adminList(campaignId, ownerId, limit));
	}

	@PostMapping("/api/admin/campaigns/{id}/disable")
	public ApiResponse<AdminView> adminDisable(@PathVariable long id, @RequestBody(required = false) Reason body, Authentication auth) {
		return ApiResponse.ok(campaigns.adminSet(adminId(auth), id, "CAMPAIGN", true, body == null ? null : body.reason()));
	}

	@PostMapping("/api/admin/campaigns/{id}/enable")
	public ApiResponse<AdminView> adminEnable(@PathVariable long id, Authentication auth) {
		return ApiResponse.ok(campaigns.adminSet(adminId(auth), id, "CAMPAIGN", false, null));
	}

	@PostMapping("/api/admin/campaigns/{id}/qr/disable")
	public ApiResponse<AdminView> adminQrDisable(@PathVariable long id, @RequestBody(required = false) Reason body, Authentication auth) {
		return ApiResponse.ok(campaigns.adminSet(adminId(auth), id, "QR", true, body == null ? null : body.reason()));
	}

	@PostMapping("/api/admin/campaigns/{id}/qr/enable")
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
