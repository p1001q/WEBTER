package com.webter.domain.ai.provider;

/**
 * 외부 AI 공급자 경계. 구조화(JSON) 응답 생성 하나만 요구하므로 공급자를 바꿀 때 이 인터페이스의 구현만 교체한다.
 * 구현은 키를 서버 설정에서만 읽고, 요청·응답 원문을 로그에 남기지 않는다.
 */
public interface AiProvider {

	/** 서버에 공급자 키가 설정돼 있는지 */
	boolean available();

	/** 사용량·단가 계산에 기록하는 모델 이름 */
	String model();

	/** 구조화 응답을 생성한다. 실패하면 {@link AiProviderException}을 던진다. */
	AiResponse generateJson(AiRequest request) throws AiProviderException;

}
