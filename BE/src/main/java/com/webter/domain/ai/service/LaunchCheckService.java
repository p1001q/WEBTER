package com.webter.domain.ai.service;

import com.webter.domain.ai.dto.LaunchCheckDtos.Request;
import com.webter.domain.ai.dto.LaunchCheckDtos.Result;
import com.webter.domain.ai.exception.AiErrorCode;
import com.webter.domain.webservice.service.ServiceUrlPolicy;
import com.webter.domain.webservice.service.UrlSecurityChecks;
import com.webter.global.exception.BusinessException;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * A-2 WEBTER Launch Check(선택형). 서비스 등록·수정 권한이 있는 제작자만 쓰고, 기존 URL 접속·유해성 검사를 통과한 주소만 진단한다.
 * 동일 회원·주소·기기의 결과는 24시간 임시 캐시로 재사용하며(조회는 횟수 미차감) 영구 이력은 저장하지 않는다.
 * 실제 측정에만 회원당 하루 한도를 쓰고, 실패하면 횟수를 돌려준다. 진단 실패는 서비스 등록에 영향을 주지 않는다.
 */
@Service
@RequiredArgsConstructor
public class LaunchCheckService {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final AiEligibility eligibility;
	private final UrlSecurityChecks urlSecurity;
	private final AiTempCache cache;
	private final AiGateway gateway;
	private final PageSpeedClient pageSpeed;

	public Result check(UUID userId, Request request) {
		eligibility.requireRegistrant(userId, request.serviceId());
		// 입력 검증 실패는 외부 호출·횟수 사용 없이 거절한다
		String url = ServiceUrlPolicy.validateServiceUrl(request.url());
		urlSecurity.requireChecked(url);
		String key = AiTempCache.key(userId, AiFeature.LAUNCH_CHECK, ServiceUrlPolicy.canonical(url), request.device());
		if (!request.forced()) {
			var hit = cache.find(key);
			if (hit.isPresent()) {
				try {
					return JSON.readValue(hit.get().json(), Result.class).asCached(hit.get().createdAt().toString());
				}
				catch (RuntimeException ex) {
					// 읽을 수 없는 캐시는 없는 것으로 보고 다시 측정한다
				}
			}
		}
		if (!pageSpeed.available()) {
			throw new BusinessException(AiErrorCode.UNAVAILABLE);
		}
		Result result = gateway.execute(userId, AiFeature.LAUNCH_CHECK, BigDecimal.ZERO,
				() -> AiGateway.Outcome.free(pageSpeed.run(url, request.device())), AiErrorCode.CHECK_FAILED);
		cache.put(key, AiFeature.LAUNCH_CHECK, JSON.writeValueAsString(result));
		return result;
	}

}
