package com.webter.domain.team.service;

import com.webter.domain.team.dto.MyTeams;
import com.webter.domain.team.dto.TeamCreateRequest;
import com.webter.domain.team.dto.TeamDetail;
import com.webter.domain.team.dto.TeamMemberView;
import com.webter.domain.team.dto.TeamSummary;
import com.webter.domain.team.dto.TeamUpdateRequest;
import com.webter.domain.team.entity.TeamRole;
import com.webter.domain.team.exception.TeamErrorCode;
import com.webter.domain.upload.service.ImageVerifier;
import com.webter.domain.user.dto.LinkResponse;
import com.webter.domain.user.service.ContactEmails;
import com.webter.domain.user.service.ProfileLinks;
import com.webter.domain.user.validation.PublicIdPolicy;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.PageResult;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 팀 생성·프로필·공개 아이디·삭제와 구성원·역할 관리(정책 3장). 모든 권한은 서버가 team_members로 판정한다.
 * 구성원 수·소속 팀 수를 바꾸는 흐름은 팀 행과 회원 행을 같은 순서(팀 → 회원)로 잠가 동시 요청에서도 한도를 지킨다.
 */
@Service
@RequiredArgsConstructor
public class TeamManagementService {

	private static final DateTimeFormatter NEXT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm(한국 시간)")
		.withZone(TeamPolicy.ZONE);

	private final JdbcClient jdbc;

	private final TeamAccess access;

	private final PublicHandles handles;

	private final TeamNotifier notifier;

	private final ImageVerifier images;

	private final JsonMapper json;

	private final TeamReactionCleanup reactionCleanup;

	/** 팀 행의 조회용 값 */
	private record Row(long id, String publicId, String name, String bio, String avatarUrl, String contactEmail,
			String visibility, Instant createdAt, Instant emptySince, Instant emptyWarnedAt) {
	}

	// ---------- 생성 ----------

	/** 팀을 만들고 만든 회원을 소유자로 둔다. 서비스 등록 중 신규 팀 생성도 같은 트랜잭션에서 이 메서드를 쓴다. */
	@Transactional
	public long create(UUID userId, TeamCreateRequest request) {
		access.lockActiveUser(userId);
		Profile profile = Profile.of(request.name(), request.bio(), request.links(), request.contactEmail());
		String avatar = verifiedAvatar(request.avatarUrl());
		String publicId = PublicIdPolicy.normalize(request.publicId());
		if (!PublicIdPolicy.isValid(publicId)) {
			throw new BusinessException(TeamErrorCode.INVALID_PROFILE);
		}
		if (access.teamCountOf(userId) >= TeamPolicy.TEAMS_PER_USER) {
			throw new BusinessException(TeamErrorCode.MEMBERSHIP_LIMIT);
		}
		if (createdToday(userId) >= TeamPolicy.CREATE_PER_DAY) {
			throw new BusinessException(TeamErrorCode.DAILY_CREATE_LIMIT);
		}
		if (handles.isTaken(publicId)) {
			throw new BusinessException(TeamErrorCode.HANDLE_DUPLICATED);
		}
		long teamId;
		try {
			teamId = jdbc.sql("""
					INSERT INTO teams (public_id, name, bio, avatar_url, profile_links, contact_email, created_by, empty_since)
					VALUES (:publicId, :name, :bio, :avatar, CAST(:links AS jsonb), :email, :creator, now())
					RETURNING team_id""")
				.param("publicId", publicId)
				.param("name", profile.name())
				.param("bio", profile.bio())
				.param("avatar", avatar)
				.param("links", json.writeValueAsString(profile.links()))
				.param("email", profile.contactEmail())
				.param("creator", userId)
				.query(Long.class)
				.single();
		}
		catch (DataIntegrityViolationException e) {
			if (PublicHandles.isDuplicateViolation(e)) {
				throw new BusinessException(TeamErrorCode.HANDLE_DUPLICATED);
			}
			throw e;
		}
		jdbc.sql("INSERT INTO team_members (team_id, user_id, role) VALUES (:t, :u, 'OWNER')")
			.param("t", teamId)
			.param("u", userId)
			.update();
		jdbc.sql("INSERT INTO team_creation_log (user_id) VALUES (:u)").param("u", userId).update();
		return teamId;
	}

	private int createdToday(UUID userId) {
		LocalDate today = LocalDate.now(TeamPolicy.ZONE);
		Instant start = today.atStartOfDay(TeamPolicy.ZONE).toInstant();
		return jdbc.sql("SELECT count(*) FROM team_creation_log WHERE user_id = :u AND created_at >= :start")
			.param("u", userId)
			.param("start", Timestamp.from(start))
			.query(Integer.class)
			.single();
	}

	// ---------- 조회 ----------

	private Row row(long teamId) {
		return jdbc.sql("""
				SELECT team_id, public_id, name, bio, avatar_url, contact_email, visibility_status, created_at,
				       empty_since, empty_warned_at
				FROM teams WHERE team_id = :t""")
			.param("t", teamId)
			.query((rs, i) -> new Row(rs.getLong("team_id"), rs.getString("public_id"), rs.getString("name"),
					rs.getString("bio"), rs.getString("avatar_url"), rs.getString("contact_email"),
					rs.getString("visibility_status"), rs.getTimestamp("created_at").toInstant(),
					instant(rs.getTimestamp("empty_since")), instant(rs.getTimestamp("empty_warned_at"))))
			.optional()
			.orElseThrow(() -> new BusinessException(TeamErrorCode.TEAM_NOT_FOUND));
	}

	private static Instant instant(Timestamp ts) {
		return ts == null ? null : ts.toInstant();
	}

	/** 팀 프로필. 제재된 팀은 구성원·운영진가 아니면 이름·아이디·이미지·소개·연락 정보를 가려서 준다. */
	@Transactional(readOnly = true)
	public TeamDetail detail(long teamId, UUID viewerId, boolean admin) {
		Row t = row(teamId);
		TeamRole role = access.role(teamId, viewerId).orElse(null);
		boolean moderated = !"PUBLIC".equals(t.visibility());
		boolean masked = moderated && role == null && !admin;
		long members = access.memberCount(teamId);
		boolean manager = role != null && role.canManage();
		long services = jdbc.sql("SELECT count(*) FROM services WHERE team_id = :t AND visibility_status = 'PUBLIC'")
			.param("t", teamId)
			.query(Long.class)
			.single();
		long collections = jdbc.sql("""
				SELECT count(*) FROM collections WHERE owner_team_id = :t
				  AND (:all OR (visibility = 'PUBLIC' AND moderation_status = 'NORMAL'))""")
			.param("t", teamId)
			.param("all", manager)
			.query(Long.class)
			.single();
		if (masked) {
			return new TeamDetail(String.valueOf(t.id()), null, com.webter.domain.team.dto.TeamBrief.HIDDEN_NAME, null, true,
					members, null, "", List.of(), null, services, collections, t.createdAt(), null);
		}
		return new TeamDetail(String.valueOf(t.id()), t.publicId(), t.name(), t.avatarUrl(), moderated, members, role,
				t.bio() == null ? "" : t.bio(), links(teamId), t.contactEmail(), services, collections, t.createdAt(),
				manager ? manage(t, role) : null);
	}

	private TeamDetail.Manage manage(Row t, TeamRole role) {
		boolean owner = role == TeamRole.OWNER;
		TeamDetail.PublicIdChange change = owner ? publicIdChange(t.id()) : null;
		TeamDetail.Empty empty = new TeamDetail.Empty(t.emptySince() != null,
				t.emptySince() == null ? null : t.emptySince().plus(TeamPolicy.EMPTY_DELETE_AFTER), t.emptyWarnedAt());
		int used = jdbc.sql("SELECT count(*) FROM team_invite_log WHERE team_id = :t AND created_at > now() - interval '24 hours'")
			.param("t", t.id())
			.query(Integer.class)
			.single();
		return new TeamDetail.Manage(owner, owner, change, empty, new TeamDetail.Limits(TeamPolicy.MEMBER_LIMIT,
				new TeamDetail.InviteQuota(used, TeamPolicy.INVITES_PER_DAY)));
	}

	private TeamDetail.PublicIdChange publicIdChange(long teamId) {
		var status = handleStatus(teamId);
		return new TeamDetail.PublicIdChange(status.remaining(), status.nextChangeAt());
	}

	private PublicIdPolicy.ChangeStatus handleStatus(long teamId) {
		Instant now = Instant.now();
		List<Instant> recent = jdbc.sql("SELECT changed_at FROM team_handle_changes WHERE team_id = :t AND changed_at > :since")
			.param("t", teamId)
			.param("since", Timestamp.from(now.minus(PublicIdPolicy.CHANGE_WINDOW)))
			.query((rs, i) -> rs.getTimestamp(1).toInstant())
			.list();
		return PublicIdPolicy.changeStatus(recent, now);
	}

	private List<LinkResponse> links(long teamId) {
		return jdbc.sql("SELECT key, value FROM teams t, jsonb_each_text(t.profile_links) WHERE t.team_id = :t ORDER BY key")
			.param("t", teamId)
			.query((rs, i) -> new LinkResponse(rs.getString(1), rs.getString(2)))
			.list();
	}

	@Transactional(readOnly = true)
	public TeamDetail detailByHandle(String publicId, UUID viewerId, boolean admin) {
		Long id = jdbc.sql("SELECT team_id FROM teams WHERE public_id = :p AND visibility_status = 'PUBLIC'")
			.param("p", PublicIdPolicy.normalize(publicId))
			.query(Long.class)
			.optional()
			.orElseThrow(() -> new BusinessException(TeamErrorCode.TEAM_NOT_FOUND));
		return detail(id, viewerId, admin);
	}

	/** 팀 이름·공개 아이디 검색. 제재된 팀은 제외하고 이름·아이디가 정확히 같은 팀을 먼저 둔다. */
	@Transactional(readOnly = true)
	public PageResult<TeamSummary> search(String query, int page, int size, UUID viewerId) {
		if (page < 0 || size < 1 || size > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		String q = query == null ? "" : query.strip();
		if (q.length() > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (q.startsWith("@")) {
			q = q.substring(1).strip();
		}
		if (q.isEmpty()) {
			return new PageResult<>(List.of(), page, size, 0);
		}
		String where = """
				FROM teams t WHERE t.visibility_status = 'PUBLIC'
				  AND (position(lower(:q) in lower(t.name)) > 0 OR position(lower(:q) in t.public_id) > 0)""";
		long total = jdbc.sql("SELECT count(*) " + where).param("q", q).query(Long.class).single();
		List<TeamSummary> items = jdbc.sql("""
				SELECT t.team_id, t.public_id, t.name, t.avatar_url, t.visibility_status,
				       (SELECT count(*) FROM team_members m WHERE m.team_id = t.team_id) AS members,
				       (SELECT m.role FROM team_members m WHERE m.team_id = t.team_id AND m.user_id = :viewer) AS role
				""" + where + """
				 ORDER BY CASE WHEN t.public_id = lower(:q) THEN 0 WHEN lower(t.name) = lower(:q) THEN 1
				               WHEN position(lower(:q) in t.public_id) = 1 THEN 2
				               WHEN position(lower(:q) in lower(t.name)) = 1 THEN 3 ELSE 4 END, t.name, t.team_id
				 LIMIT :size OFFSET :offset""")
			.param("q", q)
			.param("viewer", viewerId)
			.param("size", size)
			.param("offset", (long) page * size)
			.query((rs, i) -> summary(rs))
			.list();
		return new PageResult<>(items, page, size, total);
	}

	private static TeamSummary summary(java.sql.ResultSet rs) throws java.sql.SQLException {
		boolean moderated = !"PUBLIC".equals(rs.getString("visibility_status"));
		String role = rs.getString("role");
		return new TeamSummary(String.valueOf(rs.getLong("team_id")), moderated ? null : rs.getString("public_id"),
				moderated ? com.webter.domain.team.dto.TeamBrief.HIDDEN_NAME : rs.getString("name"),
				moderated ? null : rs.getString("avatar_url"), moderated, rs.getLong("members"),
				role == null ? null : TeamRole.valueOf(role));
	}

	@Transactional(readOnly = true)
	public MyTeams mine(UUID userId) {
		List<TeamSummary> items = jdbc.sql("""
				SELECT t.team_id, t.public_id, t.name, t.avatar_url, t.visibility_status, m.role,
				       (SELECT count(*) FROM team_members x WHERE x.team_id = t.team_id) AS members
				FROM team_members m JOIN teams t ON t.team_id = m.team_id
				WHERE m.user_id = :u ORDER BY m.joined_at, t.team_id""")
			.param("u", userId)
			.query((rs, i) -> {
				// 내 팀 목록은 구성원 본인에게 보이므로 제재 팀도 이름을 보여 주고 moderated만 표시한다
				boolean moderated = !"PUBLIC".equals(rs.getString("visibility_status"));
				return new TeamSummary(String.valueOf(rs.getLong("team_id")), rs.getString("public_id"),
						rs.getString("name"), rs.getString("avatar_url"), moderated, rs.getLong("members"),
						TeamRole.valueOf(rs.getString("role")));
			})
			.list();
		return new MyTeams(items, TeamPolicy.TEAMS_PER_USER, createdToday(userId), TeamPolicy.CREATE_PER_DAY);
	}

	/** 프로필에 보여 줄 한 회원의 소속 팀(제재 팀 제외). */
	@Transactional(readOnly = true)
	public List<TeamSummary> teamsOf(UUID userId, UUID viewerId) {
		return jdbc.sql("""
				SELECT t.team_id, t.public_id, t.name, t.avatar_url, t.visibility_status,
				       (SELECT count(*) FROM team_members x WHERE x.team_id = t.team_id) AS members,
				       (SELECT v.role FROM team_members v WHERE v.team_id = t.team_id AND v.user_id = :viewer) AS role
				FROM team_members m JOIN teams t ON t.team_id = m.team_id
				WHERE m.user_id = :u AND t.visibility_status = 'PUBLIC'
				ORDER BY m.joined_at, t.team_id LIMIT 50""")
			.param("u", userId)
			.param("viewer", viewerId)
			.query((rs, i) -> summary(rs))
			.list();
	}

	// ---------- 수정·삭제 ----------

	@Transactional
	public TeamDetail update(long teamId, UUID userId, TeamUpdateRequest request) {
		access.requireManager(teamId, userId);
		access.lockTeam(teamId);
		Profile profile = Profile.of(request.name(), request.bio(), request.links(), request.contactEmail());
		Row current = row(teamId);
		String avatar = request.avatarUrl() == null ? current.avatarUrl() : verifiedAvatar(request.avatarUrl());
		if (request.avatarUrl() != null && request.avatarUrl().equals(current.avatarUrl())) {
			avatar = current.avatarUrl();
		}
		jdbc.sql("""
				UPDATE teams SET name = :name, bio = :bio, avatar_url = :avatar, profile_links = CAST(:links AS jsonb),
				                 contact_email = :email, updated_at = now()
				WHERE team_id = :t""")
			.param("t", teamId)
			.param("name", profile.name())
			.param("bio", profile.bio())
			.param("avatar", avatar)
			.param("links", json.writeValueAsString(profile.links()))
			.param("email", profile.contactEmail())
			.update();
		return detail(teamId, userId, false);
	}

	/** 공개 아이디는 소유자만 바꾼다. 14일 안 2회 제한과 전체 중복 검사를 한다. */
	@Transactional
	public TeamDetail changePublicId(long teamId, UUID userId, String requested) {
		access.requireOwner(teamId, userId);
		access.lockTeam(teamId);
		String publicId = PublicIdPolicy.normalize(requested);
		if (!PublicIdPolicy.isValid(publicId)) {
			throw new BusinessException(TeamErrorCode.INVALID_PROFILE);
		}
		Row current = row(teamId);
		if (publicId.equals(current.publicId())) {
			return detail(teamId, userId, false);
		}
		PublicIdPolicy.ChangeStatus status = handleStatus(teamId);
		if (status.remaining() == 0) {
			throw new BusinessException(TeamErrorCode.HANDLE_CHANGE_LIMIT, "팀 공개 아이디는 14일 안에 2번까지 바꿀 수 있습니다. "
					+ NEXT_FORMAT.format(status.nextChangeAt()) + " 이후에 다시 바꿀 수 있습니다.");
		}
		if (handles.isTaken(publicId)) {
			throw new BusinessException(TeamErrorCode.HANDLE_DUPLICATED);
		}
		try {
			jdbc.sql("UPDATE teams SET public_id = :p, updated_at = now() WHERE team_id = :t")
				.param("p", publicId)
				.param("t", teamId)
				.update();
		}
		catch (DataIntegrityViolationException e) {
			if (PublicHandles.isDuplicateViolation(e)) {
				throw new BusinessException(TeamErrorCode.HANDLE_DUPLICATED);
			}
			throw e;
		}
		jdbc.sql("INSERT INTO team_handle_changes (team_id, old_public_id, new_public_id, changed_by) VALUES (:t, :o, :n, :u)")
			.param("t", teamId)
			.param("o", current.publicId())
			.param("n", publicId)
			.param("u", userId)
			.update();
		return detail(teamId, userId, false);
	}

	/** 팀과 소유 서비스·컬렉션·소속·초대를 삭제한다. 확인용 공개 아이디가 맞아야 하고 구성원 전체에 알린다. */
	@Transactional
	public void delete(long teamId, UUID userId, String confirm) {
		access.requireOwner(teamId, userId);
		access.lockTeam(teamId);
		Row t = row(teamId);
		if (confirm == null || !t.publicId().equals(confirm.strip().toLowerCase(Locale.ROOT))) {
			throw new BusinessException(TeamErrorCode.DELETE_CONFIRM_MISMATCH);
		}
		for (UUID memberId : access.memberIds(teamId)) {
			if (!memberId.equals(userId)) {
				notifier.deleted(memberId, userId, teamId, t.name());
			}
		}
		// 서비스·컬렉션·소속·초대·가입 코드는 DB의 삭제 연쇄로 함께 지워지고, 다른 컬렉션이 참조한 서비스 연결도 사라진다
		jdbc.sql("DELETE FROM teams WHERE team_id = :t").param("t", teamId).update();
	}

	/** 빈 팀 유지 요청. 정리 기준 시각을 지금으로 초기화한다. */
	@Transactional
	public TeamDetail keep(long teamId, UUID userId) {
		access.requireOwner(teamId, userId);
		access.lockTeam(teamId);
		jdbc.sql("UPDATE teams SET empty_since = now(), empty_warned_at = NULL WHERE team_id = :t AND empty_since IS NOT NULL")
			.param("t", teamId)
			.update();
		return detail(teamId, userId, false);
	}

	// ---------- 구성원·역할 ----------

	@Transactional(readOnly = true)
	public PageResult<TeamMemberView> members(long teamId, int page, int size, UUID viewerId, boolean admin) {
		if (page < 0 || size < 1 || size > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		Row t = row(teamId);
		boolean moderated = !"PUBLIC".equals(t.visibility());
		if (moderated && access.role(teamId, viewerId).isEmpty() && !admin) {
			return new PageResult<>(List.of(), page, size, 0);
		}
		long total = access.memberCount(teamId);
		List<TeamMemberView> items = jdbc.sql("""
				SELECT u.user_id, u.username, u.nickname, u.avatar_url, u.visibility_status, m.role, m.joined_at
				FROM team_members m JOIN users u ON u.user_id = m.user_id
				WHERE m.team_id = :t
				ORDER BY CASE m.role WHEN 'OWNER' THEN 0 WHEN 'ADMIN' THEN 1 ELSE 2 END, m.joined_at, u.user_id
				LIMIT :size OFFSET :offset""")
			.param("t", teamId)
			.param("size", size)
			.param("offset", (long) page * size)
			.query((rs, i) -> {
				boolean hidden = !"PUBLIC".equals(rs.getString("visibility_status"));
				return new TeamMemberView(new TeamMemberView.User(rs.getString("user_id"), rs.getString("username"),
						hidden ? "비공개 닉네임" : rs.getString("nickname"), hidden ? null : rs.getString("avatar_url")),
						TeamRole.valueOf(rs.getString("role")), rs.getTimestamp("joined_at").toInstant());
			})
			.list();
		return new PageResult<>(items, page, size, total);
	}

	/** 역할 변경은 소유자만 한다(관리자 지정·해제, 소유자 지정·강등). 마지막 소유자는 강등할 수 없다. */
	@Transactional
	public TeamMemberView changeRole(long teamId, UUID targetUserId, TeamRole newRole, UUID actorId) {
		access.requireOwner(teamId, actorId);
		access.lockTeam(teamId);
		TeamRole current = access.role(teamId, targetUserId).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		if (current == newRole) {
			return memberView(teamId, targetUserId);
		}
		if (current == TeamRole.OWNER && access.ownerIds(teamId).size() <= 1) {
			throw new BusinessException(TeamErrorCode.LAST_OWNER);
		}
		jdbc.sql("UPDATE team_members SET role = :r WHERE team_id = :t AND user_id = :u")
			.param("r", newRole.name())
			.param("t", teamId)
			.param("u", targetUserId)
			.update();
		// 소유자·관리자가 되면 자기 팀 컬렉션 저장은 금지된다(정책 P1-Q068 표)
		reactionCleanup.collectionSaves(teamId, targetUserId);
		if (!targetUserId.equals(actorId)) {
			notifier.roleChanged(targetUserId, actorId, teamId, row(teamId).name(), newRole);
		}
		return memberView(teamId, targetUserId);
	}

	private TeamMemberView memberView(long teamId, UUID userId) {
		return jdbc.sql("""
				SELECT u.user_id, u.username, u.nickname, u.avatar_url, u.visibility_status, m.role, m.joined_at
				FROM team_members m JOIN users u ON u.user_id = m.user_id WHERE m.team_id = :t AND m.user_id = :u""")
			.param("t", teamId)
			.param("u", userId)
			.query((rs, i) -> {
				boolean hidden = !"PUBLIC".equals(rs.getString("visibility_status"));
				return new TeamMemberView(new TeamMemberView.User(rs.getString("user_id"), rs.getString("username"),
						hidden ? "비공개 닉네임" : rs.getString("nickname"), hidden ? null : rs.getString("avatar_url")),
						TeamRole.valueOf(rs.getString("role")), rs.getTimestamp("joined_at").toInstant());
			})
			.single();
	}

	/** 구성원을 내보낸다. 소유자는 누구든(마지막 소유자 제외), 관리자는 일반 팀원만 내보낼 수 있다. */
	@Transactional
	public void removeMember(long teamId, UUID targetUserId, UUID actorId) {
		TeamRole actor = access.requireManager(teamId, actorId);
		access.lockTeam(teamId);
		TeamRole target = access.role(teamId, targetUserId).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
		if (targetUserId.equals(actorId)) {
			leave(teamId, actorId);
			return;
		}
		if (actor == TeamRole.ADMIN && target != TeamRole.MEMBER) {
			throw new BusinessException(TeamErrorCode.FORBIDDEN_ACTION);
		}
		if (target == TeamRole.OWNER && access.ownerIds(teamId).size() <= 1) {
			throw new BusinessException(TeamErrorCode.LAST_OWNER);
		}
		deleteMember(teamId, targetUserId);
		notifier.removed(targetUserId, actorId, teamId, row(teamId).name());
	}

	/** 팀 탈퇴. 마지막 소유자는 다른 소유자를 지정하거나 팀을 삭제해야 나갈 수 있다. */
	@Transactional
	public void leave(long teamId, UUID userId) {
		TeamRole role = access.requireMember(teamId, userId);
		access.lockTeam(teamId);
		if (role == TeamRole.OWNER && access.ownerIds(teamId).size() <= 1) {
			throw new BusinessException(TeamErrorCode.LAST_OWNER);
		}
		deleteMember(teamId, userId);
	}

	private void deleteMember(long teamId, UUID userId) {
		jdbc.sql("DELETE FROM team_members WHERE team_id = :t AND user_id = :u").param("t", teamId).param("u", userId).update();
	}

	/** 공개 아이디가 회원·팀 전체에서 쓰이는지(생성 화면의 중복 확인) */
	@Transactional(readOnly = true)
	public boolean handleAvailable(String publicId) {
		return PublicIdPolicy.isValid(publicId) && !handles.isTaken(publicId);
	}

	// ---------- 입력 정리 ----------

	private String verifiedAvatar(String url) {
		if (url == null || url.isBlank()) {
			return null;
		}
		if (!images.isOwnUrl(url)) {
			throw new BusinessException(TeamErrorCode.INVALID_PROFILE);
		}
		images.verify(url);
		return url;
	}

	/** 팀 프로필 입력 값. 링크·연락 이메일은 회원 프로필 규칙을 그대로 쓴다. */
	private record Profile(String name, String bio, Map<String, String> links, String contactEmail) {

		static Profile of(String rawName, String rawBio, List<com.webter.domain.user.dto.LinkRequest> rawLinks,
				String rawEmail) {
			String name = rawName == null ? "" : rawName.strip();
			if (name.isEmpty() || name.codePointCount(0, name.length()) > TeamPolicy.NAME_MAX
					|| name.codePoints().anyMatch(Character::isISOControl)) {
				throw new BusinessException(TeamErrorCode.INVALID_PROFILE);
			}
			String bio = rawBio == null || rawBio.isBlank() ? null : rawBio.strip();
			if (bio != null && bio.codePointCount(0, bio.length()) > TeamPolicy.BIO_MAX) {
				throw new BusinessException(TeamErrorCode.INVALID_PROFILE);
			}
			return new Profile(name, bio, new java.util.TreeMap<>(ProfileLinks.toMap(rawLinks)),
					ContactEmails.normalize(rawEmail));
		}

	}

}
