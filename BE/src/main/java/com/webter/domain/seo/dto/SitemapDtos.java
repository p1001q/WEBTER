package com.webter.domain.seo.dto;

import java.time.Instant;
import java.util.List;

/** 검색엔진용 사이트맵 목록 응답. 화면 표시용 정보는 담지 않고 대표 주소를 만들 식별자와 수정 시각만 준다. */
public final class SitemapDtos {

	private SitemapDtos() {
	}

	/** 공개 대상 한 건. id는 서비스·컬렉션·팀은 숫자 번호, 회원은 UUID 문자열이다. */
	public record Entry(String id, Instant updatedAt) {
	}

	/** 한 페이지. nextCursor가 null이면 끝이고, 아니면 다음 요청의 after 값으로 쓴다. */
	public record Page(List<Entry> items, String nextCursor) {
	}

	/** 종류별 공개 대상 수. 사이트맵 분할 개수를 정하는 데 쓴다. */
	public record Counts(long services, long collections, long teams, long users) {
	}

}
