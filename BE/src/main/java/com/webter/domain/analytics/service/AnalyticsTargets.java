package com.webter.domain.analytics.service;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 분석 대상(서비스·모음터·개인 프로필·팀 프로필)의 공개 여부와 제작자 판단.
 * 분석 기록은 공개이고 운영 제재가 없는 대상에만 남기며, 제작자와 모든 소속 팀원의 행동은 공식 성과에서 제외한다.
 */
@Component
@RequiredArgsConstructor
public class AnalyticsTargets {

	public enum Type {
		SERVICE, COLLECTION, PROFILE, TEAM
	}

	private final JdbcClient jdbc;

	/** 대상이 공개·정상 상태이면 대상 ID(문자열)를 그대로 돌려주고, 아니면 비어 있다. */
	public boolean isPublic(Type type, String id) {
		try {
			return switch (type) {
				case SERVICE -> exists("SELECT 1 FROM services WHERE service_id = :id AND visibility_status = 'PUBLIC'", Long.parseLong(id));
				case COLLECTION -> exists(
						"SELECT 1 FROM collections WHERE collection_id = :id AND visibility = 'PUBLIC' AND moderation_status = 'NORMAL'",
						Long.parseLong(id));
				case TEAM -> exists("SELECT 1 FROM teams WHERE team_id = :id AND visibility_status = 'PUBLIC'", Long.parseLong(id));
				case PROFILE -> exists(
						"SELECT 1 FROM users WHERE user_id = :id AND account_status <> 'SUSPENDED' AND visibility_status = 'PUBLIC'",
						UUID.fromString(id));
			};
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}

	/** 조회자가 대상의 제작자이거나 소속 팀원이면 true. 비회원이면 false. */
	public boolean isMaker(Type type, String id, UUID viewer) {
		if (viewer == null) {
			return false;
		}
		try {
			return switch (type) {
				case SERVICE -> exists("""
						SELECT 1 FROM services s WHERE s.service_id = :id AND (s.owner_id = :v
						  OR EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = s.team_id AND m.user_id = :v))""", Long.parseLong(id), viewer);
				case COLLECTION -> exists("""
						SELECT 1 FROM collections c WHERE c.collection_id = :id AND (c.owner_user_id = :v
						  OR EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = c.owner_team_id AND m.user_id = :v))""",
						Long.parseLong(id), viewer);
				case TEAM -> exists("SELECT 1 FROM team_members WHERE team_id = :id AND user_id = :v", Long.parseLong(id), viewer);
				case PROFILE -> id.equalsIgnoreCase(viewer.toString());
			};
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}

	/** 통계 열람 권한. 서비스는 제작자·소속 팀원 전원, 모음터·팀 프로필은 팀 소유자·관리자(개인은 본인), 개인 프로필은 본인. */
	public boolean canViewReport(Type type, String id, UUID viewer) {
		if (viewer == null) {
			return false;
		}
		try {
			return switch (type) {
				case SERVICE -> isMaker(Type.SERVICE, id, viewer);
				case PROFILE -> id.equalsIgnoreCase(viewer.toString());
				case TEAM -> exists("SELECT 1 FROM team_members WHERE team_id = :id AND user_id = :v AND role IN ('OWNER','ADMIN')",
						Long.parseLong(id), viewer);
				case COLLECTION -> exists("""
						SELECT 1 FROM collections c WHERE c.collection_id = :id AND (c.owner_user_id = :v
						  OR EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = c.owner_team_id AND m.user_id = :v
						             AND m.role IN ('OWNER','ADMIN')))""", Long.parseLong(id), viewer);
			};
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}

	/**
	 * 상세 분석(일별·기간 지표) 열람 권한. P1-Q202에 따라 팀 소유 서비스·모음터와 팀 프로필의 상세 분석은 보류하므로
	 * 개인 소유 서비스·모음터의 소유자와 본인 프로필만 허용한다. 팀 소속원의 역할과 무관하게 거부한다.
	 * 기존 팀 권한 기준({@link #canViewReport})은 팀 상세 분석을 도입할 때를 위해 그대로 둔다.
	 */
	public boolean canViewDetailedReport(Type type, String id, UUID viewer) {
		if (viewer == null) {
			return false;
		}
		try {
			return switch (type) {
				case SERVICE -> exists("SELECT 1 FROM services WHERE service_id = :id AND owner_id = :v AND team_id IS NULL",
						Long.parseLong(id), viewer);
				case COLLECTION -> exists(
						"SELECT 1 FROM collections WHERE collection_id = :id AND owner_user_id = :v AND owner_team_id IS NULL",
						Long.parseLong(id), viewer);
				case PROFILE -> id.equalsIgnoreCase(viewer.toString());
				case TEAM -> false;
			};
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}

	/** 대상 ID를 표준 형태(숫자는 앞자리 0·부호 없는 십진수, UUID는 소문자 8-4-4-4-12)로 바꾼다. 형식이 틀리면 비어 있다. */
	public Optional<String> canonicalId(Type type, String id) {
		try {
			if (type == Type.PROFILE) {
				if (!id.matches("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")) {
					return Optional.empty();
				}
				return Optional.of(UUID.fromString(id).toString());
			}
			if (!id.matches("^[0-9]{1,18}$")) {
				return Optional.empty();
			}
			return Optional.of(Long.toString(Long.parseLong(id)));
		}
		catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	public Optional<Type> parse(String value) {
		try {
			return Optional.of(Type.valueOf(value.toUpperCase(java.util.Locale.ROOT)));
		}
		catch (IllegalArgumentException | NullPointerException e) {
			return Optional.empty();
		}
	}

	private boolean exists(String sql, Object id) {
		return jdbc.sql("SELECT EXISTS (" + sql + ")").param("id", id).query(Boolean.class).single();
	}

	private boolean exists(String sql, Object id, UUID viewer) {
		return jdbc.sql("SELECT EXISTS (" + sql + ")").param("id", id).param("v", viewer).query(Boolean.class).single();
	}

}
