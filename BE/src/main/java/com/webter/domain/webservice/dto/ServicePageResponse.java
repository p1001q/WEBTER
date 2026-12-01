package com.webter.domain.webservice.dto;

import java.util.List;

/**
 * 페이지 번호(offset) 방식의 목록 응답. page는 0부터 시작한다. 검색어가 없으면 search는 null이다.
 */
public record ServicePageResponse(List<ServiceResponse> items, int page, int size, long total, Search search) {

	/**
	 * 검색 결과 구성. 정렬 순서에서 앞의 directTotal개는 서비스명·소개·설명·태그·카테고리 이름과 직접 일치한 서비스이고,
	 * 나머지는 검색어의 표현과 연결된 카테고리(mappedCategories, 카테고리 코드)로만 찾은 서비스다.
	 */
	public record Search(long directTotal, List<String> mappedCategories) {
	}

}
