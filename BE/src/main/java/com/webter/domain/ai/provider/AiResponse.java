package com.webter.domain.ai.provider;

/** 공급자 응답: 구조화 JSON 문자열과 토큰 사용량(생각 토큰은 출력 토큰에 포함한다). */
public record AiResponse(String json, int inputTokens, int outputTokens) {

}
