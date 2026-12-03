package com.webter.domain.report.entity;

public enum ReportTargetType {
	SERVICE,
	REVIEW,
	REVIEW_REPLY,
	COMMENT,
	PROFILE,
	TEAM,
	COLLECTION,
	COMMUNITY_POST,
	COMMUNITY_OPINION,
	POST_SERVICE;

	/** 소통터 대상은 신고가 쌓여도 자동 임시 비공개하지 않고 운영진 검토 대기열로만 보낸다(정책: 신규 대상 임계값은 별도 검토). */
	public boolean autoHides() {
		return this != COMMUNITY_POST && this != COMMUNITY_OPINION && this != POST_SERVICE;
	}
}
