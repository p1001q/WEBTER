package com.webter.domain.comment.dto;

/** 댓글 정렬. 추천순은 서비스의 전체 댓글을 추천 수로 정렬하고, 같으면 최신 작성순이다. */
public enum CommentSort {
	OLDEST,
	LATEST,
	RECOMMENDED
}
