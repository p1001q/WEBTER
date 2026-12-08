package com.webter.domain.webservice.dto;

import com.webter.domain.webservice.entity.AvailabilityStatus;
import com.webter.domain.webservice.entity.DeviceCode;
import com.webter.domain.webservice.entity.LanguageCode;
import com.webter.domain.webservice.entity.PriceType;
import com.webter.domain.webservice.entity.ProjectType;
import java.util.List;

/**
 * 목록 조회 조건. 같은 항목 안의 값은 OR, 항목 사이는 AND다(정책서 5.3). 비어 있는 항목은 조건으로 쓰지 않는다.
 * categories는 카테고리 코드, query는 이름·소개·태그에서 찾을 검색어다.
 * reverse는 정렬 방향을 통째로 뒤집고, preferCategories는 그 카테고리의 서비스를 먼저 놓는다(reverse이면 나중에 놓는다).
 */
public record ServiceSearchCondition(String query, List<String> categories, String tag, List<ProjectType> projectTypes,
		List<DeviceCode> devices, List<PriceType> prices, Long teamId, java.util.UUID ownerUserId,
		List<LanguageCode> languages, List<AvailabilityStatus> availabilities, ServiceSort sort, ScorePeriod period,
		OwnerKind ownerKind, boolean reverse, List<String> preferCategories, int page, int size) {

	public static final int DEFAULT_SIZE = 20;

	public static final int MAX_SIZE = 100;

	public ServiceSearchCondition {
		categories = categories == null ? List.of() : categories;
		projectTypes = projectTypes == null ? List.of() : projectTypes;
		devices = devices == null ? List.of() : devices;
		prices = prices == null ? List.of() : prices;
		languages = languages == null ? List.of() : languages;
		availabilities = availabilities == null ? List.of() : availabilities;
		query = query == null ? "" : query.trim();
		tag = normalizeTag(tag);
		sort = sort == null ? (query.isEmpty() ? ServiceSort.LATEST : ServiceSort.RELEVANCE) : sort;
		period = period == null ? ScorePeriod.ALL : period;
		preferCategories = preferCategories == null ? List.of() : preferCategories;
		page = Math.max(page, 0);
		size = size <= 0 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
	}

	/**
	 * 태그 이름을 비교용 값으로 바꾼다. 앞의 #을 떼고 공백을 정리하며 대소문자는 구분하지 않는다(등록 때의 정규화와 같다).
	 * 정확한 태그 필터에만 쓰고 검색어(query)의 부분 일치와 섞지 않는다. 빈 값은 조건 없음이다.
	 */
	public static String normalizeTag(String raw) {
		return raw == null ? "" : raw.trim().replaceFirst("^#+", "").trim().toLowerCase(java.util.Locale.ROOT);
	}

}
