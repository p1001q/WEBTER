package com.webter.domain.review.dto;

/** 리뷰 목록의 평가 필터. ALL은 미설정 평가를 포함한 전체다 */
public enum ReviewRatingFilter {
	ALL(null),
	RECOMMEND("RECOMMEND"),
	NOT_RECOMMEND("NOT_RECOMMEND");

	private final String rating;

	ReviewRatingFilter(String rating) {
		this.rating = rating;
	}

	/** 필터에 쓰는 평가 값. 전체는 null */
	public String rating() {
		return rating;
	}
}
