package com.webter.domain.ai.provider;

import java.util.Map;

/**
 * 구조화 응답 요청. 입력은 세 구분으로 나눠 받는다.
 * 시스템 지시(서버가 정한 고정 규칙), 공개 자료(외부에서 가져온 비신뢰 자료), 사용자 입력(회원이 직접 쓴 값).
 * 공개 자료와 사용자 입력은 지시가 아니라 자료로만 다루도록 {@link AiPrompt}가 구분자로 감싼다.
 */
public record AiRequest(String systemInstruction, String publicMaterial, String userInput,
		Map<String, Object> responseSchema, int maxOutputTokens) {

}
