package com.webter.domain.user.service;

import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.exception.ErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 개발 일지. 비공개 일지는 작성자와, 팀 서비스라면 그 팀의 소유자·관리자만 볼 수 있다. 공개로 표시한 일지만
 * 서비스 상세(공개 서비스)에서 누구나 읽는다. 관리자 우회 경로는 없고, 조회 수·반응 같은 집계는 두지 않는다.
 */
@Service
@RequiredArgsConstructor
public class ReflectionService {

	private final JdbcClient jdbc;

	private final com.webter.domain.servicenews.service.ServiceNewsService serviceNews;

	public enum Visibility {
		PUBLIC, PRIVATE
	}

	public record Entry(UUID id, Long serviceId, String serviceName, String title, String body, Visibility visibility,
			UUID revision, Instant createdAt, Instant updatedAt) {
	}

	public record Summary(UUID id, Long serviceId, String serviceName, String title, String excerpt, Visibility visibility,
			Instant updatedAt) {
	}

	public record Author(UUID id, String nickname, String username, String avatarUrl) {
	}

	public record PublicSummary(UUID id, String title, String excerpt, Author author, Instant createdAt, Instant updatedAt) {
	}

	public record PublicEntry(UUID id, Long serviceId, String serviceName, String title, String body, Author author,
			Instant createdAt, Instant updatedAt, boolean canManage) {
	}

	/** 서비스 상세의 제작 일지 목록. canWrite는 이 서비스에 일지를 쓸 수 있는 제작자(개인 소유자·팀 소유자·팀 관리자)인지다. */
	public record PublicPage(List<PublicSummary> items, int page, int size, long total, boolean canWrite) {
	}

	/** 개인 서비스는 소유자, 팀 서비스는 그 팀의 소유자·관리자가 일지를 쓰고 관리한다. */
	private static final String MANAGES = """
			EXISTS(SELECT 1 FROM services s WHERE s.service_id = %s AND (
				(s.team_id IS NULL AND s.owner_id = :actor)
				OR (s.team_id IS NOT NULL AND EXISTS(SELECT 1 FROM team_members m
					WHERE m.team_id = s.team_id AND m.user_id = :actor AND m.role IN ('OWNER','ADMIN')))))
			""";

	private boolean manages(UUID actor, Long serviceId) {
		if (actor == null || serviceId == null) return false;
		return jdbc.sql("SELECT " + MANAGES.formatted(":service")).param("actor", actor).param("service", serviceId)
			.query(Boolean.class).single();
	}

	public record Page(List<Summary> items, int page, int size, long total) {
	}

	@Transactional(readOnly = true)
	public Page list(UUID userId, int page, int size, Long serviceId) {
		if (page < 0 || size < 1 || size > 100 || (serviceId != null && serviceId < 1)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		String where = " WHERE user_id = :user" + (serviceId == null ? "" : " AND service_id = :service");
		var params = new java.util.HashMap<String, Object>();
		params.put("user", userId);
		if (serviceId != null) params.put("service", serviceId);
		long total = jdbc.sql("SELECT count(*) FROM user_reflections" + where).params(params).query(Long.class).single();
		params.put("size", size);
		params.put("offset", (long) page * size);
		List<Summary> items = jdbc.sql("""
				SELECT reflection_id, service_id, service_name, title, left(body, 160) AS excerpt, is_public, updated_at
				FROM user_reflections
				""" + where + " ORDER BY updated_at DESC, reflection_id LIMIT :size OFFSET :offset")
			.params(params).query((rs, i) -> new Summary(rs.getObject("reflection_id", UUID.class),
				rs.getObject("service_id", Long.class), rs.getString("service_name"), rs.getString("title"),
				rs.getString("excerpt"), visibility(rs.getBoolean("is_public")),
				rs.getObject("updated_at", OffsetDateTime.class).toInstant())).list();
		return new Page(items, page, size, total);
	}

	/** 작성자 또는 그 서비스를 관리하는 팀 소유자·관리자만 본다. 그 밖에는 존재 여부도 알리지 않는다. */
	@Transactional(readOnly = true)
	public Entry get(UUID userId, UUID id) {
		Entry e = jdbc.sql("SELECT * FROM user_reflections WHERE reflection_id = :id").param("id", id)
			.query(this::map).optional().orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		UUID author = jdbc.sql("SELECT user_id FROM user_reflections WHERE reflection_id = :id").param("id", id)
			.query(UUID.class).single();
		if (!author.equals(userId) && !manages(userId, e.serviceId())) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		return e;
	}

	@Transactional
	public Entry create(UUID userId, long serviceId, String title, String body, Visibility visibility) {
		UUID id = UUID.randomUUID();
		String sql = """
				INSERT INTO user_reflections(reflection_id, user_id, service_id, service_name, title, body, is_public, revision)
				SELECT :id, :actor, service_id, name, :title, :body, :public, :revision
				FROM services WHERE service_id = :service
				""" + "AND " + MANAGES.formatted("services.service_id");
		int inserted = jdbc.sql(sql).param("id", id).param("public", visibility == Visibility.PUBLIC)
			.param("actor", userId).param("service", serviceId)
			.param("title", title.strip()).param("body", body).param("revision", UUID.randomUUID()).update();
		if (inserted == 0) throw new BusinessException(CommonErrorCode.NOT_FOUND);
		if (visibility == Visibility.PUBLIC) serviceNews.reflectionPublished(serviceId, id, title.strip(), userId);
		return get(userId, id);
	}

	@Transactional
	public Entry update(UUID userId, UUID id, UUID revision, Long serviceId, String title, String body,
			Visibility visibility) {
		Entry current = get(userId, id);
		String serviceName = current.serviceName();
		if (!Objects.equals(serviceId, current.serviceId())) {
			if (serviceId == null) throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
			if (!manages(userId, serviceId)) throw new BusinessException(CommonErrorCode.NOT_FOUND);
			serviceName = jdbc.sql("SELECT name FROM services WHERE service_id = :id")
				.param("id", serviceId).query(String.class).optional()
				.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		}
		int changed = jdbc.sql("""
				UPDATE user_reflections SET service_id = :service, service_name = :name, title = :title,
				body = :body, is_public = :public, revision = :next, updated_at = now()
				WHERE reflection_id = :id AND revision = :revision
				""").param("id", id).param("revision", revision)
			.param("public", (visibility == null ? current.visibility() : visibility) == Visibility.PUBLIC)
			.param("service", serviceId).param("name", serviceName).param("title", title.strip())
			.param("body", body).param("next", UUID.randomUUID()).update();
		if (changed == 0) throw new BusinessException(ReflectionError.CONFLICT);
		// 비공개였던 일지가 처음 공개될 때만 알린다(같은 일지는 한 번만 저장되므로 되풀이해도 중복되지 않는다)
		boolean nowPublic = (visibility == null ? current.visibility() : visibility) == Visibility.PUBLIC;
		if (nowPublic && current.visibility() != Visibility.PUBLIC && serviceId != null) {
			serviceNews.reflectionPublished(serviceId, id, title.strip(), userId);
		}
		return get(userId, id);
	}

	@Transactional
	public void delete(UUID userId, UUID id, UUID revision) {
		get(userId, id);
		int deleted = jdbc.sql("DELETE FROM user_reflections WHERE reflection_id = :id AND revision = :revision")
			.param("id", id).param("revision", revision).update();
		if (deleted == 0) throw new BusinessException(ReflectionError.CONFLICT);
	}

	private Entry map(ResultSet rs, int row) throws SQLException {
		return new Entry(rs.getObject("reflection_id", UUID.class), rs.getObject("service_id", Long.class),
			rs.getString("service_name"), rs.getString("title"), rs.getString("body"), visibility(rs.getBoolean("is_public")),
			rs.getObject("revision", UUID.class),
			rs.getObject("created_at", OffsetDateTime.class).toInstant(), rs.getObject("updated_at", OffsetDateTime.class).toInstant());
	}

	private static Visibility visibility(boolean isPublic) {
		return isPublic ? Visibility.PUBLIC : Visibility.PRIVATE;
	}

	private void requirePublicService(long serviceId) {
		boolean ok = jdbc.sql("SELECT EXISTS(SELECT 1 FROM services WHERE service_id = :id AND visibility_status = 'PUBLIC')")
			.param("id", serviceId).query(Boolean.class).single();
		if (!ok) throw new BusinessException(CommonErrorCode.NOT_FOUND);
	}

	/** 공개 서비스의 공개 일지 목록(최근 수정순). 비공개 일지와 숨김 처리된 작성자의 글은 나오지 않는다. */
	@Transactional(readOnly = true)
	public PublicPage publicList(long serviceId, UUID viewer, int page, int size) {
		if (page < 0 || size < 1 || size > 50 || serviceId < 1) throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		requirePublicService(serviceId);
		long total = jdbc.sql("""
				SELECT count(*) FROM user_reflections r JOIN users u ON u.user_id = r.user_id
				WHERE r.service_id = :service AND r.is_public AND u.visibility_status = 'PUBLIC'
				""").param("service", serviceId).query(Long.class).single();
		List<PublicSummary> items = jdbc.sql("""
				SELECT r.reflection_id, r.title, left(r.body, 160) AS excerpt, r.created_at, r.updated_at,
				       u.user_id, u.nickname, u.username, u.avatar_url
				FROM user_reflections r JOIN users u ON u.user_id = r.user_id
				WHERE r.service_id = :service AND r.is_public AND u.visibility_status = 'PUBLIC'
				ORDER BY r.updated_at DESC, r.reflection_id LIMIT :size OFFSET :offset
				""").param("service", serviceId).param("size", size).param("offset", (long) page * size)
			.query((rs, i) -> new PublicSummary(rs.getObject("reflection_id", UUID.class), rs.getString("title"),
				rs.getString("excerpt"), author(rs), rs.getObject("created_at", OffsetDateTime.class).toInstant(),
				rs.getObject("updated_at", OffsetDateTime.class).toInstant())).list();
		return new PublicPage(items, page, size, total, manages(viewer, serviceId));
	}

	/** 공개 일지 본문. 비공개 일지는 작성자와 관리 권한이 있는 팀 소유자·관리자 외에는 없는 글처럼 응답한다. */
	@Transactional(readOnly = true)
	public PublicEntry publicGet(long serviceId, UUID id, UUID viewer) {
		var row = jdbc.sql("""
				SELECT r.reflection_id, r.service_id, r.service_name, r.title, r.body, r.is_public, r.created_at, r.updated_at,
				       r.user_id AS author_id, u.user_id, u.nickname, u.username, u.avatar_url, u.visibility_status
				FROM user_reflections r JOIN users u ON u.user_id = r.user_id
				WHERE r.reflection_id = :id AND r.service_id = :service
				""").param("id", id).param("service", serviceId).query((rs, i) -> new Object[] {
				new PublicEntry(rs.getObject("reflection_id", UUID.class), rs.getObject("service_id", Long.class),
					rs.getString("service_name"), rs.getString("title"), rs.getString("body"), author(rs),
					rs.getObject("created_at", OffsetDateTime.class).toInstant(),
					rs.getObject("updated_at", OffsetDateTime.class).toInstant(), false),
				rs.getBoolean("is_public"), rs.getObject("author_id", UUID.class),
				"PUBLIC".equals(rs.getString("visibility_status")) }).optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		PublicEntry e = (PublicEntry) row[0];
		boolean isPublic = (Boolean) row[1];
		UUID authorId = (UUID) row[2];
		boolean authorVisible = (Boolean) row[3];
		boolean manage = viewer != null && (viewer.equals(authorId) || manages(viewer, serviceId));
		if (!manage) {
			if (!isPublic || !authorVisible) throw new BusinessException(CommonErrorCode.NOT_FOUND);
			requirePublicService(serviceId);
		}
		return new PublicEntry(e.id(), e.serviceId(), e.serviceName(), e.title(), e.body(), e.author(), e.createdAt(),
			e.updatedAt(), manage);
	}

	private static Author author(ResultSet rs) throws SQLException {
		return new Author(rs.getObject("user_id", UUID.class), rs.getString("nickname"), rs.getString("username"),
			rs.getString("avatar_url"));
	}

	private enum ReflectionError implements ErrorCode {
		CONFLICT;
		public HttpStatus getStatus() { return HttpStatus.CONFLICT; }
		public String getCode() { return "REFLECTION_409_01"; }
		public String getMessage() { return "다른 화면에서 개발 일지가 변경됐어요. 다시 불러온 뒤 수정해 주세요."; }
	}

}
