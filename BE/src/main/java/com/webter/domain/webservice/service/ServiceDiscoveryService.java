package com.webter.domain.webservice.service;

import com.webter.domain.webservice.dto.DiscoveryResponses.RandomResult;
import com.webter.domain.webservice.dto.DiscoveryResponses.TagCount;
import com.webter.domain.webservice.dto.ServiceResponse;
import com.webter.domain.webservice.entity.WebService;
import com.webter.domain.webservice.exception.ServiceErrorCode;
import com.webter.domain.webservice.repository.ServiceDiscoveryRepository;
import com.webter.domain.webservice.repository.WebServiceRepository;
import com.webter.global.entity.VisibilityStatus;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 랜덤 발견·유사 추천·태그 빈도. 공개이고 운영 중인 서비스만 다루며 AI·임베딩·개인화는 쓰지 않는다. */
@Service
@RequiredArgsConstructor
public class ServiceDiscoveryService {

	/** 유사 추천 최대 개수(정책 Q012) */
	public static final int SIMILAR_LIMIT = 6;

	/** 태그 목록 최대 개수(정책 Q017~026, Q029) */
	public static final int TAG_LIMIT = 10;

	/**
	 * 태그 조회 상한. 등록 추천은 이미 추가한 태그(최대 10개)를 뺀 뒤에도 실제 후보 10개를 채워야 해서
	 * 화면이 표시 한도(10)보다 넉넉히 받아 간다. 화면에 보이는 개수는 여전히 10개다.
	 */
	public static final int TAG_FETCH_LIMIT = 20;

	/** 랜덤 발견이 제외하는 최근 발견 서비스 수(정책 Q005) */
	public static final int RECENT_LIMIT = 10;

	private final ServiceDiscoveryRepository discovery;

	private final ServiceQueryService queries;

	private final WebServiceRepository services;

	/** 카테고리(비면 전체)별 태그 상위 목록. minServices는 탐색 1, 등록 추천 2다. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public List<TagCount> popularTags(List<String> categories, int minServices, int limit) {
		if (minServices < 1 || minServices > 100 || limit < 1) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		return discovery.popularTags(categories(categories), minServices, Math.min(limit, TAG_FETCH_LIMIT))
			.stream()
			.map(t -> new TagCount(t.name(), t.services()))
			.toList();
	}

	/** 조건에 맞는 적격 서비스 하나. excluded는 최근 발견한 서비스 id(최근 것부터)이며 앞의 10개만 쓴다. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public RandomResult random(List<String> categories, boolean mobileOnly, List<Long> excluded) {
		List<Long> recent = excluded == null ? List.of() : excluded.stream().limit(RECENT_LIMIT).toList();
		var pick = discovery.randomPick(categories(categories), mobileOnly, recent);
		if (pick.id() == null) {
			return new RandomResult(null, pick.candidates(), false);
		}
		List<ServiceResponse> found = queries.publicServices(List.of(pick.id()));
		return new RandomResult(found.isEmpty() ? null : found.getFirst(), pick.candidates(), pick.reset());
	}

	/** 공개 서비스의 유사 추천(최대 6개). 공개가 아닌 서비스는 있는지 여부도 알리지 않는다. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public List<ServiceResponse> similar(long id) {
		WebService service = services.findById(id)
			.filter(s -> s.getVisibilityStatus() == VisibilityStatus.PUBLIC)
			.orElseThrow(() -> new BusinessException(ServiceErrorCode.SERVICE_NOT_FOUND));
		return queries.publicServices(discovery.similarIds(service.getId(), SIMILAR_LIMIT, Instant.now()));
	}

	private static List<String> categories(List<String> raw) {
		return raw == null ? List.of() : raw.stream().filter(c -> c != null && !c.isBlank()).distinct().limit(6).toList();
	}

}
