package com.webter.domain.policy.entity;

public enum DocumentType {
	TERMS,
	PRIVACY,
	AGE_CONFIRMATION,
	SERVICE_REGISTRATION,
	/** 자체 상세 분석 동의(선택). 거부해도 모든 기능을 이용할 수 있다 */
	ANALYTICS_OPTIONAL
}
