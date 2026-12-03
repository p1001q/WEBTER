package com.webter.domain.notification.service;

import com.webter.domain.notification.entity.NotificationType;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 선택형 알림 수신 설정. 행이 없으면 켜짐이다. 설정은 앞으로 발송할 알림에만 영향을 주고, 이미 받은 알림은 그대로 두며
 * 다시 켜도 꺼져 있던 동안의 알림을 소급해서 보내지 않는다.
 */
@Service
@RequiredArgsConstructor
public class NotificationPreferenceService {

	private final JdbcClient jdbc;

	/** 선택형 7종의 현재 설정(표시 순서대로). */
	@Transactional(readOnly = true)
	public Map<NotificationType, Boolean> optionalSettings(UUID userId) {
		Map<NotificationType, Boolean> result = new LinkedHashMap<>();
		for (NotificationType type : NotificationPolicy.OPTIONAL) {
			result.put(type, true);
		}
		List<?> rows = jdbc.sql("SELECT notification_type, enabled FROM notification_preferences WHERE user_id = :u")
			.param("u", userId)
			.query((rs, i) -> new Object[] { rs.getString(1), rs.getBoolean(2) })
			.list();
		for (Object row : rows) {
			Object[] cols = (Object[]) row;
			NotificationType type = NotificationType.valueOf((String) cols[0]);
			if (result.containsKey(type)) {
				result.put(type, (Boolean) cols[1]);
			}
		}
		return result;
	}

	/** 선택형 종류 하나의 설정을 바꾼다. 필수 종류나 모르는 종류는 거절한다. */
	@Transactional
	public void set(UUID userId, String rawType, boolean enabled) {
		NotificationType type = parseOptional(rawType);
		jdbc.sql("""
				INSERT INTO notification_preferences (user_id, notification_type, enabled)
				VALUES (:u, :t, :e)
				ON CONFLICT (user_id, notification_type) DO UPDATE SET enabled = :e, updated_at = now()""")
			.param("u", userId)
			.param("t", type.name())
			.param("e", enabled)
			.update();
	}

	private static NotificationType parseOptional(String rawType) {
		try {
			NotificationType type = NotificationType.valueOf(rawType);
			if (NotificationPolicy.isOptional(type)) {
				return type;
			}
		}
		catch (IllegalArgumentException | NullPointerException ignored) {
			// 아래에서 같은 오류로 답한다
		}
		throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
	}

}
