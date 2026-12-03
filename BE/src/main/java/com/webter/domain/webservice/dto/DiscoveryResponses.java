package com.webter.domain.webservice.dto;

/** 탐색 API 응답 모음. */
public final class DiscoveryResponses {

	private DiscoveryResponses() {
	}

	/** 태그 이름과 그 태그를 쓰는 서로 다른 적격 서비스 수 */
	public record TagCount(String name, long services) {
	}

	/**
	 * 랜덤 발견 결과. 후보가 없으면 service는 null이다. candidates는 조건에 맞는 서비스 수이고,
	 * reset은 최근 발견 목록을 비우고 다시 뽑았다는 뜻이라 클라이언트는 목록을 이 서비스 하나로 다시 시작한다.
	 */
	public record RandomResult(ServiceResponse service, long candidates, boolean reset) {
	}

}
