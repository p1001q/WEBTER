package com.webter.domain.ai.service;

/** 기능별 회원 일일 한도. */
public record AiLimits(int autofill, int nubi) {

	public int of(AiFeature feature) {
		return switch (feature) {
			case AUTOFILL -> autofill;
			case NUBI -> nubi;
		};
	}

}
