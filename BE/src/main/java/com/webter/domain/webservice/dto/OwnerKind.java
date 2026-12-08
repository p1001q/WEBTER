package com.webter.domain.webservice.dto;

/** 등록 주체 조건. SOLO는 개인이 올린 서비스, TEAM은 팀이 올린 서비스다. 조건을 보내지 않으면 모두다. */
public enum OwnerKind {
	SOLO,
	TEAM
}
