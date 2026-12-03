package com.webter.domain.review.entity;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "리뷰 도움 평가: UP=도움돼요, DOWN=도움 안 돼요. 서비스 추천·비추천과 구분한다.")
public enum VoteType {
	UP,
	DOWN
}
