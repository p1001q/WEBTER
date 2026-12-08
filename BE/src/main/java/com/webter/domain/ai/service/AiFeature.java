package com.webter.domain.ai.service;

/** 한도를 따로 세는 AI·진단 기능. key는 일일 사용량·원장에서 기능을 구분하는 값이다. */
public enum AiFeature {

	/** A-1 등록 자동 채우기 */
	AUTOFILL("AUTOFILL", 5, true),
	/** A-2 WEBTER Launch Check(외부 AI 비용 없음, 회원별 한도·시스템 호출 제한만 적용) */
	LAUNCH_CHECK("LAUNCH_CHECK", 5, false),
	/** A-7 누비(한도 설정만 먼저 둔다) */
	NUBI("NUBI", 20, true);

	private final String key;
	private final int defaultDailyLimit;
	private final boolean chargesBudget;

	AiFeature(String key, int defaultDailyLimit, boolean chargesBudget) {
		this.key = key;
		this.defaultDailyLimit = defaultDailyLimit;
		this.chargesBudget = chargesBudget;
	}

	public String key() { return key; }

	public int defaultDailyLimit() { return defaultDailyLimit; }

	/** 월 전체 AI 예산에 비용을 반영하는 기능인지 */
	public boolean chargesBudget() { return chargesBudget; }

}
