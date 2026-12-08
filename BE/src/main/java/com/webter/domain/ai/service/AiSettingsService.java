package com.webter.domain.ai.service;

import com.webter.domain.admin.service.AdminAudit;
import com.webter.domain.admin.service.AdminGuard;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** AI 기능별 회원 일일 한도 설정(단일 행). 운영진만 바꾸며 변경 전후를 운영진 조치 이력에 남긴다. */
@Service
@RequiredArgsConstructor
public class AiSettingsService {

	private final JdbcClient jdbc;
	private final AdminGuard guard;
	private final AdminAudit audit;
	private final AiAccess accessPolicy;

	public AiAccess.Settings access() {
		return accessPolicy.settings();
	}

	public AiLimits limits() {
		return jdbc.sql("SELECT autofill_daily_limit, launch_check_daily_limit, nubi_daily_limit FROM ai_settings WHERE settings_id = 1")
			.query((rs, i) -> new AiLimits(rs.getInt(1), rs.getInt(2), rs.getInt(3)))
			.single();
	}

	@Transactional
	public AiLimits update(UUID adminId, AiLimits next) {
		guard.require(adminId);
		AiLimits before = jdbc.sql("""
				SELECT autofill_daily_limit, launch_check_daily_limit, nubi_daily_limit FROM ai_settings
				WHERE settings_id = 1 FOR UPDATE""")
			.query((rs, i) -> new AiLimits(rs.getInt(1), rs.getInt(2), rs.getInt(3)))
			.single();
		jdbc.sql("""
				UPDATE ai_settings SET autofill_daily_limit = :a, launch_check_daily_limit = :l, nubi_daily_limit = :n,
				updated_at = now(), updated_by = :u WHERE settings_id = 1""")
			.param("a", next.autofill())
			.param("l", next.launchCheck())
			.param("n", next.nubi())
			.param("u", adminId)
			.update();
		audit.record(adminId, "AI_SETTINGS", "DAILY_LIMITS", "UPDATE_LIMITS", "AI 기능별 회원 일일 한도를 변경했어요.",
				AdminAudit.state("autofill", before.autofill(), "launchCheck", before.launchCheck(), "nubi", before.nubi()),
				AdminAudit.state("autofill", next.autofill(), "launchCheck", next.launchCheck(), "nubi", next.nubi()));
		return next;
	}

	public record AllowedUser(UUID userId, String username, String nickname) {
	}

	public java.util.List<AllowedUser> allowedUsers() {
		return jdbc.sql("""
				SELECT u.user_id, u.username, u.nickname FROM ai_allowed_users a JOIN users u ON u.user_id = a.user_id
				ORDER BY a.added_at""")
			.query((rs, i) -> new AllowedUser(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
			.list();
	}

	/** 사용 마스터 스위치와 허용 계정 모드를 바꾼다. */
	@Transactional
	public void updateAccess(UUID adminId, boolean enabled, boolean allowlistOnly) {
		guard.require(adminId);
		var before = jdbc.sql("SELECT ai_enabled, allowlist_only FROM ai_settings WHERE settings_id = 1 FOR UPDATE")
			.query((rs, i) -> new boolean[] { rs.getBoolean(1), rs.getBoolean(2) })
			.single();
		jdbc.sql("UPDATE ai_settings SET ai_enabled = :e, allowlist_only = :a, updated_at = now(), updated_by = :u WHERE settings_id = 1")
			.param("e", enabled)
			.param("a", allowlistOnly)
			.param("u", adminId)
			.update();
		audit.record(adminId, "AI_SETTINGS", "ACCESS", "UPDATE_ACCESS", "AI 기능 사용 설정을 변경했어요.",
				AdminAudit.state("enabled", before[0], "allowlistOnly", before[1]),
				AdminAudit.state("enabled", enabled, "allowlistOnly", allowlistOnly));
	}

	/** 공개 아이디로 허용 계정을 추가한다. 없는 아이디는 404. */
	@Transactional
	public void allow(UUID adminId, String username) {
		guard.require(adminId);
		UUID target = jdbc.sql("SELECT user_id FROM users WHERE lower(username) = lower(:n)")
			.param("n", username.trim())
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> new com.webter.global.exception.BusinessException(
					com.webter.global.exception.CommonErrorCode.NOT_FOUND));
		int added = jdbc.sql("INSERT INTO ai_allowed_users (user_id, added_by) VALUES (:t, :a) ON CONFLICT DO NOTHING")
			.param("t", target)
			.param("a", adminId)
			.update();
		if (added == 1) {
			audit.record(adminId, "AI_SETTINGS", target.toString(), "ALLOW_USER", "AI 기능 허용 계정을 추가했어요.", null,
					AdminAudit.state("allowed", true));
		}
	}

	@Transactional
	public void revoke(UUID adminId, UUID target) {
		guard.require(adminId);
		int removed = jdbc.sql("DELETE FROM ai_allowed_users WHERE user_id = :t").param("t", target).update();
		if (removed == 1) {
			audit.record(adminId, "AI_SETTINGS", target.toString(), "REVOKE_USER", "AI 기능 허용 계정을 뺐어요.",
					AdminAudit.state("allowed", true), AdminAudit.state("allowed", false));
		}
	}

}
