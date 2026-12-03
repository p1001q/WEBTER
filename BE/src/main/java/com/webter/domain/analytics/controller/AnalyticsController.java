package com.webter.domain.analytics.controller;

import com.webter.domain.analytics.service.AnalyticsIngestService;
import com.webter.domain.analytics.service.AnalyticsMetricsService;
import com.webter.domain.analytics.service.AnalyticsReadService;
import com.webter.domain.analytics.service.CollectionClickService;
import com.webter.domain.stats.service.ClientIpHmac;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.SessionPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AnalyticsController {

	/** 같은 IP 해시의 수집 요청 상한(분당). 정상 일괄 전송을 막지 않는 느슨한 값이다. */
	static final int INGEST_PER_MINUTE = 120;

	private final AnalyticsIngestService ingest;
	private final AnalyticsReadService reads;
	private final AnalyticsMetricsService metrics;
	private final CollectionClickService clicks;
	private final ClientIpHmac ipHmac;

	private final Map<String, long[]> windows = new ConcurrentHashMap<>();

	private final java.util.concurrent.atomic.AtomicLong lastCleanup = new java.util.concurrent.atomic.AtomicLong();

	public record ServiceClick(Long serviceId) {
	}

	/** 자체 상세 분석 수집. 선택 동의가 없거나 기능이 꺼져 있으면 저장하지 않는다. */
	@PostMapping("/api/analytics/events")
	public ApiResponse<Map<String, Object>> events(@RequestBody AnalyticsIngestService.Batch batch,
			@AuthenticationPrincipal SessionPrincipal principal, HttpServletRequest request) {
		if (principal instanceof SessionPrincipal.PendingSignup) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		if (!allow(ipHmac.hash(request.getRemoteAddr()))) {
			throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
		}
		UUID viewer = principal instanceof SessionPrincipal.Member member ? member.userId() : null;
		var result = ingest.ingest(batch, viewer, request.getHeader("User-Agent"));
		return ApiResponse.ok(Map.of("accepted", result.accepted(), "enabled", ingest.enabled(), "status", result.status()));
	}

	/** 모음터에서 포함 서비스 상세로 이동한 횟수 기록(공식 기본 집계). */
	@PostMapping("/api/collections/{id}/service-clicks")
	public ApiResponse<Void> serviceClick(@PathVariable long id, @RequestBody ServiceClick body,
			@AuthenticationPrincipal SessionPrincipal principal, HttpServletRequest request) {
		if (principal instanceof SessionPrincipal.PendingSignup || body == null || body.serviceId() == null) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		if (!allow("click:" + ipHmac.hash(request.getRemoteAddr()))) {
			throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
		}
		clicks.record(id, body.serviceId(), principal instanceof SessionPrincipal.Member member ? member.userId() : null,
				request.getRemoteAddr());
		return ApiResponse.ok();
	}

	/** 제작자 전용 일별 집계. 권한이 없으면 대상이 없는 것과 같은 응답을 준다. */
	@GetMapping("/api/analytics/{targetType}/{targetId}/daily")
	public ApiResponse<List<AnalyticsReadService.Row>> daily(@PathVariable String targetType, @PathVariable String targetId,
			@RequestParam LocalDate from, @RequestParam LocalDate to, @AuthenticationPrincipal SessionPrincipal principal) {
		if (!(principal instanceof SessionPrincipal.Member member)) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		return ApiResponse.ok(reads.daily(targetType, targetId, from, to, member.userId()));
	}

	/**
	 * 서비스 하나 또는 여러 개의 기간 지표(공식 누적, 동의 기반 상세 지표, 수집 상태). 여러 서비스의 순방문자는 중복을 제거해 센다.
	 * 권한이 없거나 없는 서비스가 있으면 대상이 없는 것과 같은 응답을 준다.
	 */
	@GetMapping("/api/analytics/services/metrics")
	public ApiResponse<AnalyticsMetricsService.Metrics> serviceMetrics(@RequestParam List<Long> serviceIds,
			@RequestParam LocalDate from, @RequestParam LocalDate to, @AuthenticationPrincipal SessionPrincipal principal) {
		if (!(principal instanceof SessionPrincipal.Member member)) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		return ApiResponse.ok(metrics.services(serviceIds, from, to, member.userId()));
	}

	private boolean allow(String key) {
		long minute = System.currentTimeMillis() / 60_000;
		if (windows.size() > 10_000) {
			// 분당 한 번만(먼저 잡은 요청이) 지난 분의 기록을 지운다. 현재·이후 분 기록은 남겨 한도를 초기화할 수 없게 한다
			long last = lastCleanup.get();
			if (last < minute && lastCleanup.compareAndSet(last, minute)) {
				windows.entrySet().removeIf(e -> e.getValue()[0] < minute);
			}
			if (windows.size() > 50_000 && !windows.containsKey(key)) {
				return false;
			}
		}
		long[] w = windows.compute(key, (k, old) -> old == null || old[0] != minute ? new long[] { minute, 1 }
				: new long[] { minute, old[1] + 1 });
		return w[1] <= INGEST_PER_MINUTE;
	}

}
