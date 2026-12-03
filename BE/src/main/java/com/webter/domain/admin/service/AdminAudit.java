package com.webter.domain.admin.service;

import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 운영진 조치 이력의 단일 기록 지점(정책 Q347~349, AUD-11). 운영진·대상·행위·사유·시각과 주요 변경의 전후 상태를 남긴다.
 * 전후 상태에는 필요한 값(상태·공개 여부·개수 등)만 담고 이메일 같은 개인정보는 넣지 않는다.
 * 이력은 추가만 한다. 수정·삭제 API는 없고 DB 트리거도 기록된 내용의 변경을 거절한다(V33).
 * 호출한 쪽의 트랜잭션 안에서 저장하므로 본 조치가 롤백되면 이력도 남지 않는다.
 */
@Component
@RequiredArgsConstructor
public class AdminAudit {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final JdbcClient jdbc;

	public void record(UUID actor, String targetType, String targetKey, String actionType, String reason,
			Map<String, ?> before, Map<String, ?> after) {
		jdbc.sql("""
				INSERT INTO moderation_actions (target_type, target_key, actor_id, action_type, reason, before_state, after_state)
				VALUES (:t, :k, :a, :x, :r, :b, :f)""")
			.param("t", targetType)
			.param("k", targetKey)
			.param("a", actor)
			.param("x", actionType)
			.param("r", reason)
			.param("b", json(before))
			.param("f", json(after))
			.update();
	}

	public static String json(Map<String, ?> state) {
		return state == null || state.isEmpty() ? null : JSON.writeValueAsString(state);
	}

	/** 키·값을 번갈아 받아 전후 상태 맵을 만든다. 값이 null인 항목은 빼서 개인정보나 빈 값이 남지 않게 한다. */
	public static Map<String, Object> state(Object... keysAndValues) {
		Map<String, Object> state = new java.util.LinkedHashMap<>();
		for (int i = 0; i + 1 < keysAndValues.length; i += 2) {
			if (keysAndValues[i + 1] != null) {
				state.put(String.valueOf(keysAndValues[i]), keysAndValues[i + 1]);
			}
		}
		return state;
	}

}
