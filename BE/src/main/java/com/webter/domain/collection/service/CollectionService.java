package com.webter.domain.collection.service;

import com.webter.domain.collection.dto.CollectionDtos.Detail;
import com.webter.domain.collection.dto.CollectionDtos.Item;
import com.webter.domain.collection.dto.CollectionDtos.LikeResult;
import com.webter.domain.collection.dto.CollectionDtos.Manage;
import com.webter.domain.collection.dto.CollectionDtos.Mine;
import com.webter.domain.collection.dto.CollectionDtos.Node;
import com.webter.domain.collection.dto.CollectionDtos.NodeImpact;
import com.webter.domain.collection.dto.CollectionDtos.SaveResult;
import com.webter.domain.collection.dto.CollectionDtos.SavedCollection;
import com.webter.domain.collection.dto.CollectionDtos.ServiceBrief;
import com.webter.domain.collection.dto.CollectionDtos.Summary;
import com.webter.domain.collection.dto.CollectionRequests;
import com.webter.domain.collection.exception.CollectionErrorCode;
import com.webter.domain.team.dto.TeamBrief;
import com.webter.domain.team.entity.TeamRole;
import com.webter.domain.team.exception.TeamErrorCode;
import com.webter.domain.team.service.TeamAccess;
import com.webter.domain.team.service.TeamEmptiness;
import com.webter.domain.upload.service.ImageVerifier;
import com.webter.domain.webservice.dto.ServiceResponse;
import com.webter.domain.webservice.entity.AvailabilityStatus;
import com.webter.domain.webservice.exception.ServiceErrorCode;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.response.PageResult;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 컬렉션(정책 4장): 서비스 큐레이션 묶음. 개인 5개·팀 10개(공개+비공개 합산), 포함 서비스 200개(숨김 포함), 분류 50개·최상위 포함 3단계.
 * 관리는 개인 소유자 또는 팀 소유자·관리자만 한다. 비공개·운영진 제재 컬렉션은 관리 권한자(와 운영진)만 볼 수 있고,
 * 비공개·임시 비공개 서비스는 관리 화면에서도 자리표시자로만 보여 정보가 새지 않는다.
 */
@Service
@RequiredArgsConstructor
public class CollectionService {

	public static final int PERSONAL_LIMIT = 5;

	public static final int TEAM_LIMIT = 10;

	public static final int ITEM_LIMIT = 200;

	public static final int NODE_LIMIT = 50;

	public static final int MAX_DEPTH = 3;

	private final JdbcClient jdbc;

	private final com.webter.global.cache.ListCache listCache;

	private final TeamAccess teams;

	private final TeamEmptiness emptiness;

	private final ImageVerifier images;

	private record Row(long id, UUID ownerUserId, Long ownerTeamId, String title, String summary, String description,
			String cover, String visibility, String moderation, Instant firstPublishedAt, Instant createdAt,
			Instant updatedAt) {

		boolean publiclyVisible() {
			return "PUBLIC".equals(visibility) && "NORMAL".equals(moderation);
		}

	}

	// ---------- 조회 공통 ----------

	private Row row(long id) {
		return jdbc.sql("""
				SELECT collection_id, owner_user_id, owner_team_id, title, summary, description, cover_image_url, visibility,
				       moderation_status, first_published_at, created_at, updated_at
				FROM collections WHERE collection_id = :id""")
			.param("id", id)
			.query((rs, i) -> new Row(rs.getLong(1), rs.getObject(2, UUID.class), (Long) rs.getObject(3), rs.getString(4),
					rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
					instant(rs, 10), instant(rs, 11), instant(rs, 12)))
			.optional()
			.orElseThrow(() -> new BusinessException(CollectionErrorCode.NOT_FOUND));
	}

	private Row lockedRow(long id) {
		jdbc.sql("SELECT collection_id FROM collections WHERE collection_id = :id FOR UPDATE")
			.param("id", id)
			.query(Long.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CollectionErrorCode.NOT_FOUND));
		return row(id);
	}

	private static Instant instant(ResultSet rs, int col) throws SQLException {
		var ts = rs.getTimestamp(col);
		return ts == null ? null : ts.toInstant();
	}

	private boolean canManage(Row c, UUID viewerId) {
		if (viewerId == null) {
			return false;
		}
		if (c.ownerUserId() != null) {
			return c.ownerUserId().equals(viewerId);
		}
		return teams.role(c.ownerTeamId(), viewerId).map(TeamRole::canManage).orElse(false);
	}

	/** 보는 사람이 소유 주체 쪽 사람인지(개인 소유자 또는 팀 구성원). 좋아요 제한에 쓴다. */
	private boolean isOwnerSide(Row c, UUID viewerId) {
		if (viewerId == null) {
			return false;
		}
		return c.ownerUserId() != null ? c.ownerUserId().equals(viewerId)
				: teams.role(c.ownerTeamId(), viewerId).isPresent();
	}

	private Row viewable(long id, UUID viewerId, boolean admin) {
		Row c = row(id);
		if (!c.publiclyVisible() && !canManage(c, viewerId) && !admin) {
			throw new BusinessException(CollectionErrorCode.NOT_FOUND);
		}
		return c;
	}

	private Row manageable(long id, UUID viewerId) {
		if (viewerId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		Row c = lockedRow(id);
		if (!canManage(c, viewerId)) {
			// 볼 수 없는 컬렉션은 있는지 여부를 알리지 않는다
			if (!c.publiclyVisible()) {
				throw new BusinessException(CollectionErrorCode.NOT_FOUND);
			}
			throw new BusinessException(CollectionErrorCode.FORBIDDEN_ACTION);
		}
		return c;
	}

	// ---------- 요약 목록 ----------

	private static final String SUMMARY_SELECT = """
			SELECT c.collection_id, c.title, c.summary, c.cover_image_url, c.visibility, c.moderation_status,
			       c.created_at, c.updated_at,
			       (SELECT count(*) FROM collection_items i JOIN services s ON s.service_id = i.service_id
			        WHERE i.collection_id = c.collection_id AND s.visibility_status = 'PUBLIC') AS visible_count,
			       (SELECT count(*) FROM collection_items i WHERE i.collection_id = c.collection_id) AS total_count,
			       (SELECT count(*) FROM collection_likes l WHERE l.collection_id = c.collection_id) AS likes,
			       (SELECT count(*) FROM collection_saves sv WHERE sv.collection_id = c.collection_id
			          AND sv.user_id IS DISTINCT FROM c.owner_user_id AND NOT EXISTS (
			            SELECT 1 FROM team_members tm WHERE tm.team_id = c.owner_team_id AND tm.user_id = sv.user_id)) AS saves,
			       (c.owner_user_id = :viewer OR EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = c.owner_team_id
			          AND m.user_id = :viewer AND m.role IN ('OWNER', 'ADMIN'))) AS manager,
			       EXISTS (SELECT 1 FROM collection_likes lk WHERE lk.collection_id = c.collection_id
			          AND lk.user_id = :viewer) AS liked,
			       EXISTS (SELECT 1 FROM collection_saves sk WHERE sk.collection_id = c.collection_id
			          AND sk.user_id = :viewer) AS saved,
			       (CAST(:viewer AS uuid) IS NOT NULL) AS signed_in,
			       (c.owner_user_id = :viewer OR EXISTS (SELECT 1 FROM team_members tw WHERE tw.team_id = c.owner_team_id
			          AND tw.user_id = :viewer)) AS owner_side,
			       u.user_id AS u_id, u.username, u.nickname, u.visibility_status AS u_vis, u.avatar_url AS u_avatar,
			       t.team_id, t.public_id, t.name AS t_name, t.avatar_url, t.visibility_status AS t_vis
			FROM collections c LEFT JOIN users u ON u.user_id = c.owner_user_id
			LEFT JOIN teams t ON t.team_id = c.owner_team_id
			""";

	/** 공식 저장 수 식: 소유 주체 쪽(개인 소유자·소속 팀 구성원)의 저장은 허용돼도 공식 수·인기 점수에서 뺀다. */
	private static final String OFFICIAL_SAVES = """
			(SELECT count(*) FROM collection_saves sv WHERE sv.collection_id = c.collection_id
			   AND sv.user_id IS DISTINCT FROM c.owner_user_id AND NOT EXISTS (
			     SELECT 1 FROM team_members tm WHERE tm.team_id = c.owner_team_id AND tm.user_id = sv.user_id))""";

	private static final String PUBLIC_ONLY = "c.visibility = 'PUBLIC' AND c.moderation_status = 'NORMAL'";

	private static Summary summary(ResultSet rs, int i) throws SQLException {
		boolean manager = rs.getBoolean("manager");
		boolean signedIn = rs.getBoolean("signed_in");
		boolean open = "PUBLIC".equals(rs.getString("visibility")) && "NORMAL".equals(rs.getString("moderation_status"));
		boolean userPublic = "PUBLIC".equals(rs.getString("u_vis"));
		return new Summary(String.valueOf(rs.getLong("collection_id")), rs.getString("title"), rs.getString("summary"),
				rs.getString("cover_image_url"), rs.getString("visibility"), rs.getString("moderation_status"),
				owner(rs), team(rs), rs.getLong("visible_count"), manager ? rs.getLong("total_count") : null,
				rs.getLong("likes"), rs.getLong("saves"), instant(rs, 7), instant(rs, 8),
				userPublic ? rs.getString("u_avatar") : null, rs.getBoolean("liked"), rs.getBoolean("saved"),
				signedIn && open && !rs.getBoolean("owner_side"), signedIn && open && !manager);
	}

	private static ServiceResponse.Owner owner(ResultSet rs) throws SQLException {
		String id = rs.getString("u_id");
		if (id == null) {
			return null;
		}
		boolean hidden = !"PUBLIC".equals(rs.getString("u_vis"));
		return new ServiceResponse.Owner(id, rs.getString("username"), hidden ? "비공개 닉네임" : rs.getString("nickname"));
	}

	private static TeamBrief team(ResultSet rs) throws SQLException {
		long id = rs.getLong("team_id");
		if (rs.wasNull()) {
			return null;
		}
		return TeamBrief.of(id, rs.getString("public_id"), rs.getString("t_name"), rs.getString("avatar_url"),
				rs.getString("t_vis"));
	}

	private PageResult<Summary> page(String where, String order, Map<String, Object> params, UUID viewer, int page,
			int size) {
		if (page < 0 || size < 1 || size > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		var count = jdbc.sql("SELECT count(*) FROM collections c LEFT JOIN users u ON u.user_id = c.owner_user_id "
				+ "LEFT JOIN teams t ON t.team_id = c.owner_team_id WHERE " + where);
		var list = jdbc.sql(SUMMARY_SELECT + " WHERE " + where + " ORDER BY " + order + " LIMIT :size OFFSET :offset");
		for (var e : params.entrySet()) {
			count = count.param(e.getKey(), e.getValue());
			list = list.param(e.getKey(), e.getValue());
		}
		long total = count.query(Long.class).single();
		List<Summary> items = list.param("viewer", viewer)
			.param("size", size)
			.param("offset", (long) page * size)
			.query(CollectionService::summary)
			.list();
		return new PageResult<>(items, page, size, total);
	}

	/** 탐색·검색: 공개이고 운영진 제재가 없는 컬렉션. q는 제목·소개·소유자 이름과 공개 아이디를 본다. */
	@Transactional(readOnly = true)
	public PageResult<Summary> explore(String sort, String query, String owner, int page, int size, UUID viewer) {
		boolean popular = "POPULAR".equalsIgnoreCase(sort);
		boolean oldest = "OLDEST".equalsIgnoreCase(sort);
		if (sort != null && !sort.isBlank() && !popular && !oldest && !"LATEST".equalsIgnoreCase(sort)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		// owner: USER(개인이 만든 컬렉션)·TEAM(팀이 만든 컬렉션). 비우면 모두
		boolean userOnly = "USER".equalsIgnoreCase(owner);
		boolean teamOnly = "TEAM".equalsIgnoreCase(owner);
		if (owner != null && !owner.isBlank() && !userOnly && !teamOnly) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		String q = query == null ? "" : query.strip();
		if (q.length() > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (q.startsWith("@")) {
			q = q.substring(1).strip();
		}
		Map<String, Object> params = new HashMap<>();
		String where = PUBLIC_ONLY + (userOnly ? " AND c.owner_team_id IS NULL" : teamOnly ? " AND c.owner_team_id IS NOT NULL" : "");
		if (!q.isEmpty()) {
			where += """
					 AND (position(lower(:q) in lower(c.title)) > 0 OR position(lower(:q) in lower(c.summary)) > 0
					   OR position(lower(:q) in lower(u.username)) > 0 OR position(lower(:q) in lower(u.nickname)) > 0
					   OR (t.visibility_status = 'PUBLIC' AND (position(lower(:q) in t.public_id) > 0
					       OR position(lower(:q) in lower(t.name)) > 0)))""";
			params.put("q", q);
		}
		String order = popular
				? "(c.service_click_count + 3 * (SELECT count(*) FROM collection_likes l WHERE l.collection_id = c.collection_id)"
						+ " + 5 * " + OFFICIAL_SAVES + ") DESC, c.created_at DESC, c.collection_id DESC"
				: oldest ? "c.created_at ASC, c.collection_id ASC" : "c.created_at DESC, c.collection_id DESC";
		if (q.isEmpty() && listCache.enabled()) {
			return cachedPage("collections:explore:" + (popular ? "pop" : oldest ? "old" : "new") + ":" + (userOnly ? "u" : teamOnly ? "t" : "a") + ":" + page + ":" + size, where, order, params,
					viewer, page, size);
		}
		return page(where, order, params, viewer, page, size);
	}

	/**
	 * 공개 탐색 목록의 정렬 결과(ID 순서·전체 수)를 캐시하고, 보여 줄 내용은 매번 DB에서 읽는다.
	 * 읽을 때 현재 공개·정상 상태를 다시 확인하므로 비공개·제재 전환은 캐시 시간과 상관없이 바로 반영된다.
	 */
	private PageResult<Summary> cachedPage(String key, String where, String order, Map<String, Object> params, UUID viewer,
			int page, int size) {
		if (page < 0 || size < 1 || size > 100) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		var hit = listCache.get(key);
		com.webter.global.cache.ListCache.Ids entry;
		if (hit.isPresent()) {
			entry = hit.get();
		}
		else {
			var count = jdbc.sql("SELECT count(*) FROM collections c LEFT JOIN users u ON u.user_id = c.owner_user_id "
					+ "LEFT JOIN teams t ON t.team_id = c.owner_team_id WHERE " + where);
			var ids = jdbc.sql("SELECT c.collection_id FROM collections c LEFT JOIN users u ON u.user_id = c.owner_user_id "
					+ "LEFT JOIN teams t ON t.team_id = c.owner_team_id WHERE " + where + " ORDER BY " + order
					+ " LIMIT :size OFFSET :offset");
			for (var e : params.entrySet()) {
				count = count.param(e.getKey(), e.getValue());
				ids = ids.param(e.getKey(), e.getValue());
			}
			long total = count.query(Long.class).single();
			List<Long> found = ids.param("size", size).param("offset", (long) page * size).query(Long.class).list();
			entry = new com.webter.global.cache.ListCache.Ids(found, total);
			listCache.put(key, entry);
		}
		if (entry.ids().isEmpty()) {
			return new PageResult<>(List.of(), page, size, entry.total());
		}
		Map<Long, Summary> byId = new HashMap<>();
		jdbc.sql(SUMMARY_SELECT + " WHERE " + PUBLIC_ONLY + " AND c.collection_id IN (:ids)")
			.param("ids", entry.ids())
			.param("viewer", viewer)
			.query(CollectionService::summary)
			.list()
			.forEach(s -> byId.put(Long.parseLong(s.id()), s));
		List<Summary> items = entry.ids().stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
		return new PageResult<>(items, page, size, entry.total());
	}

	@Transactional(readOnly = true)
	public Mine mine(UUID userId) {
		var list = jdbc.sql(SUMMARY_SELECT + """
				WHERE c.owner_user_id = :viewer OR c.owner_team_id IN
				  (SELECT m.team_id FROM team_members m WHERE m.user_id = :viewer AND m.role IN ('OWNER', 'ADMIN'))
				ORDER BY c.created_at DESC, c.collection_id DESC""")
			.param("viewer", userId)
			.query(CollectionService::summary)
			.list();
		long personal = jdbc.sql("SELECT count(*) FROM collections WHERE owner_user_id = :u").param("u", userId).query(Long.class).single();
		return new Mine(list, PERSONAL_LIMIT, personal, TEAM_LIMIT);
	}

	/** 한 회원의 공개 개인 컬렉션과 그 회원이 소유자·관리자인 팀의 공개 컬렉션. */
	@Transactional(readOnly = true)
	public PageResult<Summary> ofUser(UUID userId, String relation, int page, int size, UUID viewer) {
		boolean included = "included".equalsIgnoreCase(relation);
		if (relation != null && !relation.isBlank() && !included && !"made".equalsIgnoreCase(relation)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		String made = """
				(COALESCE(c.owner_user_id = :user, FALSE) OR COALESCE(c.owner_team_id IN
				   (SELECT m.team_id FROM team_members m WHERE m.user_id = :user AND m.role IN ('OWNER', 'ADMIN')), FALSE))""";
		// 개인·팀 소유 컬럼 중 하나는 항상 NULL 이라 각 비교를 FALSE 로 고정해야 NOT 이 NULL 이 되어 행이 빠지지 않는다.
		// included: 그 회원의 공개 서비스가 담겼지만 그 회원(또는 회원이 관리하는 팀)이 만들지 않은 공개 컬렉션
		String where = included
				? PUBLIC_ONLY + " AND NOT " + made + """
						 AND c.collection_id IN (SELECT i.collection_id FROM collection_items i
						   JOIN services s ON s.service_id = i.service_id
						  WHERE s.owner_id = :user AND s.visibility_status = 'PUBLIC')"""
				: PUBLIC_ONLY + " AND " + made;
		return page(where, "c.created_at DESC, c.collection_id DESC", Map.of("user", userId), viewer, page, size);
	}

	/** 한 팀의 컬렉션. 소유자·관리자가 보면 비공개·제재 컬렉션도 포함한다. */
	@Transactional(readOnly = true)
	public PageResult<Summary> ofTeam(long teamId, int page, int size, UUID viewer) {
		if (!teams.exists(teamId)) {
			throw new BusinessException(TeamErrorCode.TEAM_NOT_FOUND);
		}
		boolean manager = teams.role(teamId, viewer).map(TeamRole::canManage).orElse(false);
		return page("c.owner_team_id = :team" + (manager ? "" : " AND " + PUBLIC_ONLY),
				"c.created_at DESC, c.collection_id DESC", Map.of("team", teamId), viewer, page, size);
	}

	/** 한 공개 서비스를 담은 공개 컬렉션. */
	@Transactional(readOnly = true)
	public PageResult<Summary> ofService(long serviceId, int page, int size, UUID viewer) {
		boolean publicService = jdbc.sql("SELECT EXISTS (SELECT 1 FROM services WHERE service_id = :s AND visibility_status = 'PUBLIC')")
			.param("s", serviceId)
			.query(Boolean.class)
			.single();
		if (!publicService) {
			return new PageResult<>(List.of(), page, size, 0);
		}
		return page(PUBLIC_ONLY + " AND c.collection_id IN (SELECT i.collection_id FROM collection_items i WHERE i.service_id = :svc)",
				"c.created_at DESC, c.collection_id DESC", Map.of("svc", serviceId), viewer, page, size);
	}

	// ---------- 상세 ----------

	@Transactional(readOnly = true)
	public Detail detail(long id, UUID viewerId, boolean admin) {
		Row c = viewable(id, viewerId, admin);
		boolean manager = canManage(c, viewerId);
		Summary s = jdbc.sql(SUMMARY_SELECT + " WHERE c.collection_id = :id")
			.param("id", id)
			.param("viewer", viewerId)
			.query(CollectionService::summary)
			.single();
		boolean liked = viewerId != null && jdbc.sql("SELECT EXISTS (SELECT 1 FROM collection_likes WHERE collection_id = :c AND user_id = :u)")
			.param("c", id)
			.param("u", viewerId)
			.query(Boolean.class)
			.single();
		boolean canLike = viewerId != null && c.publiclyVisible() && !isOwnerSide(c, viewerId);
		boolean saved = viewerId != null && jdbc.sql("SELECT EXISTS (SELECT 1 FROM collection_saves WHERE collection_id = :c AND user_id = :u)")
			.param("c", id)
			.param("u", viewerId)
			.query(Boolean.class)
			.single();
		boolean canSave = viewerId != null && c.publiclyVisible() && !canManage(c, viewerId);
		List<NodeRow> nodes = nodes(id);
		Manage manage = manager ? new Manage(s.totalItemCount() == null ? 0 : s.totalItemCount(), ITEM_LIMIT, nodes.size(),
				NODE_LIMIT, MAX_DEPTH, "NORMAL".equals(c.moderation())) : null;
		return new Detail(s.id(), s.title(), s.summary(), s.coverImageUrl(), s.visibility(), s.moderation(), s.owner(),
				s.team(), s.serviceCount(), s.likeCount(), s.saveCount(), s.createdAt(), s.updatedAt(),
				c.description() == null ? "" : c.description(), c.firstPublishedAt(), liked, canLike, saved, canSave, manage, tree(id, nodes, manager, viewerId));
	}

	private record NodeRow(long id, Long parentId, String name, int position) {
	}

	private List<NodeRow> nodes(long collectionId) {
		return jdbc.sql("SELECT node_id, parent_id, name, position FROM collection_nodes WHERE collection_id = :c ORDER BY position, node_id")
			.param("c", collectionId)
			.query((rs, i) -> new NodeRow(rs.getLong(1), (Long) rs.getObject(2), rs.getString(3), rs.getInt(4)))
			.list();
	}

	private Node tree(long collectionId, List<NodeRow> nodes, boolean manager, UUID viewerId) {
		record ItemRow(long itemId, Long nodeId, int position, ServiceBrief service) {
		}
		List<ItemRow> items = jdbc.sql("""
				SELECT i.item_id, i.node_id, i.position, s.service_id, s.visibility_status, s.name, s.tagline, s.icon_url,
				       s.thumbnail_url, s.availability_status, s.team_id,
				       o.user_id AS u_id, o.username, o.nickname, o.visibility_status AS u_vis,
				       t.team_id AS t_id, t.public_id, t.name AS t_name, t.avatar_url, t.visibility_status AS t_vis
				FROM collection_items i JOIN services s ON s.service_id = i.service_id
				LEFT JOIN users o ON o.user_id = s.owner_id AND s.team_id IS NULL
				LEFT JOIN teams t ON t.team_id = s.team_id
				WHERE i.collection_id = :c ORDER BY i.position, i.item_id""")
			.param("c", collectionId)
			.query((rs, n) -> {
				boolean visible = "PUBLIC".equals(rs.getString("visibility_status"));
				ServiceBrief brief = null;
				if (visible) {
					ServiceResponse.Owner owner = null;
					if (rs.getString("u_id") != null) {
						boolean hidden = !"PUBLIC".equals(rs.getString("u_vis"));
						owner = new ServiceResponse.Owner(rs.getString("u_id"), rs.getString("username"),
								hidden ? "비공개 닉네임" : rs.getString("nickname"));
					}
					TeamBrief team = rs.getString("t_id") == null ? null
							: TeamBrief.of(rs.getLong("t_id"), rs.getString("public_id"), rs.getString("t_name"),
									rs.getString("avatar_url"), rs.getString("t_vis"));
					brief = new ServiceBrief(String.valueOf(rs.getLong("service_id")), rs.getString("name"),
							rs.getString("tagline"), rs.getString("icon_url"), rs.getString("thumbnail_url"),
							AvailabilityStatus.valueOf(rs.getString("availability_status")), owner, team);
				}
				return new ItemRow(rs.getLong("item_id"), (Long) rs.getObject("node_id"), rs.getInt("position"), brief);
			})
			.list();
		Map<Long, List<Item>> itemsByNode = new HashMap<>();
		for (ItemRow r : items) {
			if (r.service() == null && !manager) {
				continue;
			}
			itemsByNode.computeIfAbsent(r.nodeId() == null ? -1L : r.nodeId(), k -> new ArrayList<>())
				.add(new Item(String.valueOf(r.itemId()), r.position(), r.service() == null, r.service()));
		}
		Map<Long, List<NodeRow>> children = new HashMap<>();
		for (NodeRow n : nodes) {
			children.computeIfAbsent(n.parentId() == null ? -1L : n.parentId(), k -> new ArrayList<>()).add(n);
		}
		return new Node(null, null, 1, 0, itemsByNode.getOrDefault(-1L, List.of()), childNodes(-1L, 2, children, itemsByNode));
	}

	private List<Node> childNodes(long parent, int depth, Map<Long, List<NodeRow>> children, Map<Long, List<Item>> items) {
		List<Node> result = new ArrayList<>();
		for (NodeRow n : children.getOrDefault(parent, List.of())) {
			result.add(new Node(String.valueOf(n.id()), n.name(), depth, n.position(), items.getOrDefault(n.id(), List.of()),
					childNodes(n.id(), depth + 1, children, items)));
		}
		return result;
	}

	// ---------- 생성·수정·삭제 ----------

	@Transactional
	public Detail create(UUID userId, CollectionRequests.Create request) {
		teams.lockActiveUser(userId);
		Fields f = Fields.of(request.title(), request.summary(), request.description());
		String cover = verifiedCover(request.coverImageUrl());
		CollectionRequests.Ownership ownership = request.ownership();
		UUID ownerUser = null;
		Long ownerTeam = null;
		if (ownership.type() == CollectionRequests.Ownership.Type.TEAM) {
			if (ownership.teamId() == null) {
				throw new BusinessException(TeamErrorCode.TEAM_NOT_FOUND);
			}
			teams.requireManager(ownership.teamId(), userId);
			teams.lockTeam(ownership.teamId());
			long count = jdbc.sql("SELECT count(*) FROM collections WHERE owner_team_id = :t").param("t", ownership.teamId()).query(Long.class).single();
			if (count >= TEAM_LIMIT) {
				throw new BusinessException(CollectionErrorCode.COLLECTION_LIMIT);
			}
			ownerTeam = ownership.teamId();
		}
		else {
			long count = jdbc.sql("SELECT count(*) FROM collections WHERE owner_user_id = :u").param("u", userId).query(Long.class).single();
			if (count >= PERSONAL_LIMIT) {
				throw new BusinessException(CollectionErrorCode.COLLECTION_LIMIT);
			}
			ownerUser = userId;
		}
		// 새 컬렉션에는 서비스가 없으므로 처음부터 공개로 만들 수 없다(서비스를 담은 뒤 공개로 바꾼다)
		if (request.visibility() == CollectionRequests.Visibility.PUBLIC) {
			throw new BusinessException(CollectionErrorCode.PUBLISH_NEEDS_SERVICE);
		}
		long id = jdbc.sql("""
				INSERT INTO collections (owner_user_id, owner_team_id, title, summary, description, cover_image_url, visibility, created_by)
				VALUES (:uu, :ut, :title, :summary, :description, :cover, 'PRIVATE', :creator) RETURNING collection_id""")
			.param("uu", ownerUser)
			.param("ut", ownerTeam)
			.param("title", f.title())
			.param("summary", f.summary())
			.param("description", f.description())
			.param("cover", cover)
			.param("creator", userId)
			.query(Long.class)
			.single();
		emptiness.refresh(ownerTeam);
		return detail(id, userId, false);
	}

	@Transactional
	public Detail update(long id, UUID userId, CollectionRequests.Update request) {
		Row c = manageable(id, userId);
		Fields f = Fields.of(request.title(), request.summary(), request.description());
		String cover = request.coverImageUrl() == null ? c.cover()
				: request.coverImageUrl().equals(c.cover()) ? c.cover() : verifiedCover(request.coverImageUrl());
		jdbc.sql("""
				UPDATE collections SET title = :title, summary = :summary, description = :description,
				       cover_image_url = :cover, updated_at = now() WHERE collection_id = :id""")
			.param("title", f.title())
			.param("summary", f.summary())
			.param("description", f.description())
			.param("cover", cover)
			.param("id", id)
			.update();
		return detail(id, userId, false);
	}

	/** 공개 설정만 바꾼다. 운영진이 숨긴 컬렉션은 작성자가 공개로 되돌릴 수 없고, 처음 공개하려면 서비스가 1개 이상 있어야 한다. */
	@Transactional
	public Detail setVisibility(long id, UUID userId, CollectionRequests.Visibility visibility) {
		Row c = manageable(id, userId);
		if (visibility == CollectionRequests.Visibility.PUBLIC) {
			if (!"NORMAL".equals(c.moderation())) {
				throw new BusinessException(CollectionErrorCode.MODERATED);
			}
			if (c.firstPublishedAt() == null) {
				long items = jdbc.sql("SELECT count(*) FROM collection_items WHERE collection_id = :c").param("c", id).query(Long.class).single();
				if (items < 1) {
					throw new BusinessException(CollectionErrorCode.PUBLISH_NEEDS_SERVICE);
				}
			}
			jdbc.sql("UPDATE collections SET visibility = 'PUBLIC', first_published_at = coalesce(first_published_at, now()), updated_at = now() WHERE collection_id = :id")
				.param("id", id)
				.update();
		}
		else {
			jdbc.sql("UPDATE collections SET visibility = 'PRIVATE', updated_at = now() WHERE collection_id = :id").param("id", id).update();
		}
		return detail(id, userId, false);
	}

	@Transactional
	public void delete(long id, UUID userId) {
		Row c = manageable(id, userId);
		jdbc.sql("DELETE FROM collections WHERE collection_id = :id").param("id", id).update();
		emptiness.refresh(c.ownerTeamId());
	}

	// ---------- 분류 ----------

	@Transactional
	public Node createNode(long id, UUID userId, CollectionRequests.NodeCreate request) {
		manageable(id, userId);
		String name = nodeName(request.name());
		int depth = request.parentId() == null ? 2 : depthOf(id, request.parentId()) + 1;
		if (depth > MAX_DEPTH) {
			throw new BusinessException(CollectionErrorCode.INVALID_NODE_MOVE);
		}
		long count = jdbc.sql("SELECT count(*) FROM collection_nodes WHERE collection_id = :c").param("c", id).query(Long.class).single();
		if (count >= NODE_LIMIT) {
			throw new BusinessException(CollectionErrorCode.NODE_LIMIT);
		}
		int position = jdbc.sql("SELECT coalesce(max(position) + 1, 0) FROM collection_nodes WHERE collection_id = :c AND parent_id IS NOT DISTINCT FROM :p")
			.param("c", id)
			.param("p", request.parentId())
			.query(Integer.class)
			.single();
		long nodeId = jdbc.sql("INSERT INTO collection_nodes (collection_id, parent_id, name, position) VALUES (:c, :p, :n, :pos) RETURNING node_id")
			.param("c", id)
			.param("p", request.parentId())
			.param("n", name)
			.param("pos", position)
			.query(Long.class)
			.single();
		touch(id);
		return new Node(String.valueOf(nodeId), name, depth, position, List.of(), List.of());
	}

	@Transactional
	public Node renameNode(long id, long nodeId, UUID userId, String rawName) {
		manageable(id, userId);
		String name = nodeName(rawName);
		int updated = jdbc.sql("UPDATE collection_nodes SET name = :n WHERE node_id = :node AND collection_id = :c")
			.param("n", name)
			.param("node", nodeId)
			.param("c", id)
			.update();
		if (updated == 0) {
			throw new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND);
		}
		touch(id);
		NodeRow n = nodes(id).stream().filter(x -> x.id() == nodeId).findFirst().orElseThrow();
		return new Node(String.valueOf(n.id()), n.name(), depthOf(id, n.id()), n.position(), List.of(), List.of());
	}

	/** 분류를 다른 분류(또는 컬렉션 바로 아래)로 옮기고 형제 사이 순서를 정한다. */
	@Transactional
	public Detail moveNode(long id, long nodeId, UUID userId, CollectionRequests.NodeMove request) {
		manageable(id, userId);
		List<NodeRow> all = nodes(id);
		all.stream().filter(n -> n.id() == nodeId).findFirst()
			.orElseThrow(() -> new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND));
		Long newParent = request.parentId();
		if (newParent != null && all.stream().noneMatch(n -> n.id() == newParent)) {
			throw new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND);
		}
		// 자기 자신이나 자기 하위로는 옮길 수 없다
		for (Long cursor = newParent; cursor != null; cursor = parentOf(all, cursor)) {
			if (cursor == nodeId) {
				throw new BusinessException(CollectionErrorCode.INVALID_NODE_MOVE);
			}
		}
		int newDepth = newParent == null ? 2 : depthIn(all, newParent) + 1;
		if (newDepth + height(all, nodeId) - 1 > MAX_DEPTH) {
			throw new BusinessException(CollectionErrorCode.INVALID_NODE_MOVE);
		}
		List<Long> siblings = new ArrayList<>(all.stream()
			.filter(n -> n.id() != nodeId && java.util.Objects.equals(n.parentId(), newParent))
			.sorted(Comparator.comparingInt(NodeRow::position).thenComparingLong(NodeRow::id))
			.map(NodeRow::id)
			.toList());
		siblings.add(Math.max(0, Math.min(request.index(), siblings.size())), nodeId);
		jdbc.sql("UPDATE collection_nodes SET parent_id = :p WHERE node_id = :n").param("p", newParent).param("n", nodeId).update();
		for (int i = 0; i < siblings.size(); i++) {
			jdbc.sql("UPDATE collection_nodes SET position = :pos WHERE node_id = :n").param("pos", i).param("n", siblings.get(i)).update();
		}
		touch(id);
		return detail(id, userId, false);
	}

	@Transactional(readOnly = true)
	public NodeImpact impact(long id, long nodeId, UUID userId) {
		Row c = row(id);
		if (!canManage(c, userId)) {
			throw new BusinessException(userId == null ? CommonErrorCode.UNAUTHORIZED : CollectionErrorCode.FORBIDDEN_ACTION);
		}
		return impactOf(id, nodeId);
	}

	private NodeImpact impactOf(long id, long nodeId) {
		return jdbc.sql("""
				WITH RECURSIVE sub(node_id) AS (
				  SELECT node_id FROM collection_nodes WHERE node_id = :n AND collection_id = :c
				  UNION ALL
				  SELECT x.node_id FROM collection_nodes x JOIN sub ON x.parent_id = sub.node_id)
				SELECT (SELECT count(*) FROM collection_items i WHERE i.node_id IN (SELECT node_id FROM sub)) AS services,
				       (SELECT count(*) FROM sub) AS nodes""")
			.param("n", nodeId)
			.param("c", id)
			.query((rs, i) -> {
				if (rs.getLong("nodes") == 0) {
					throw new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND);
				}
				return new NodeImpact(rs.getLong("services"), rs.getLong("nodes") - 1);
			})
			.single();
	}

	/** 분류를 지운다. 하위 분류와 포함 관계가 함께 사라지고 원 서비스는 그대로다. */
	@Transactional
	public void deleteNode(long id, long nodeId, UUID userId) {
		manageable(id, userId);
		impactOf(id, nodeId);
		jdbc.sql("DELETE FROM collection_nodes WHERE node_id = :n AND collection_id = :c").param("n", nodeId).param("c", id).update();
		touch(id);
	}

	// ---------- 포함 서비스 ----------

	@Transactional
	public Item addItem(long id, UUID userId, CollectionRequests.ItemCreate request) {
		manageable(id, userId);
		boolean publicService = jdbc.sql("SELECT EXISTS (SELECT 1 FROM services WHERE service_id = :s AND visibility_status = 'PUBLIC')")
			.param("s", request.serviceId())
			.query(Boolean.class)
			.single();
		if (!publicService) {
			throw new BusinessException(ServiceErrorCode.SERVICE_NOT_FOUND);
		}
		if (request.nodeId() != null) {
			requireNode(id, request.nodeId());
		}
		boolean duplicate = jdbc.sql("SELECT EXISTS (SELECT 1 FROM collection_items WHERE collection_id = :c AND service_id = :s)")
			.param("c", id)
			.param("s", request.serviceId())
			.query(Boolean.class)
			.single();
		if (duplicate) {
			throw new BusinessException(CollectionErrorCode.ITEM_DUPLICATED);
		}
		long total = jdbc.sql("SELECT count(*) FROM collection_items WHERE collection_id = :c").param("c", id).query(Long.class).single();
		if (total >= ITEM_LIMIT) {
			throw new BusinessException(CollectionErrorCode.ITEM_LIMIT);
		}
		int position = jdbc.sql("SELECT coalesce(max(position) + 1, 0) FROM collection_items WHERE collection_id = :c AND node_id IS NOT DISTINCT FROM :n")
			.param("c", id)
			.param("n", request.nodeId())
			.query(Integer.class)
			.single();
		long itemId;
		try {
			itemId = jdbc.sql("INSERT INTO collection_items (collection_id, service_id, node_id, position) VALUES (:c, :s, :n, :p) RETURNING item_id")
				.param("c", id)
				.param("s", request.serviceId())
				.param("n", request.nodeId())
				.param("p", position)
				.query(Long.class)
				.single();
		}
		catch (DuplicateKeyException e) {
			throw new BusinessException(CollectionErrorCode.ITEM_DUPLICATED);
		}
		touch(id);
		Detail d = detail(id, userId, false);
		return findItem(d.tree(), String.valueOf(itemId));
	}

	private static Item findItem(Node node, String itemId) {
		for (Item item : node.items()) {
			if (item.itemId().equals(itemId)) {
				return item;
			}
		}
		for (Node child : node.children()) {
			Item found = findItem(child, itemId);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	@Transactional
	public Detail moveItem(long id, long itemId, UUID userId, CollectionRequests.ItemMove request) {
		manageable(id, userId);
		if (request.nodeId() != null) {
			requireNode(id, request.nodeId());
		}
		boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM collection_items WHERE item_id = :i AND collection_id = :c)")
			.param("i", itemId)
			.param("c", id)
			.query(Boolean.class)
			.single();
		if (!exists) {
			throw new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND);
		}
		List<Long> siblings = new ArrayList<>(jdbc.sql("""
				SELECT item_id FROM collection_items WHERE collection_id = :c AND node_id IS NOT DISTINCT FROM :n AND item_id <> :i
				ORDER BY position, item_id""")
			.param("c", id)
			.param("n", request.nodeId())
			.param("i", itemId)
			.query(Long.class)
			.list());
		siblings.add(Math.max(0, Math.min(request.index(), siblings.size())), itemId);
		jdbc.sql("UPDATE collection_items SET node_id = :n WHERE item_id = :i").param("n", request.nodeId()).param("i", itemId).update();
		for (int i = 0; i < siblings.size(); i++) {
			jdbc.sql("UPDATE collection_items SET position = :p WHERE item_id = :i").param("p", i).param("i", siblings.get(i)).update();
		}
		touch(id);
		return detail(id, userId, false);
	}

	@Transactional
	public void removeItem(long id, long itemId, UUID userId) {
		manageable(id, userId);
		int deleted = jdbc.sql("DELETE FROM collection_items WHERE item_id = :i AND collection_id = :c").param("i", itemId).param("c", id).update();
		if (deleted == 0) {
			throw new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND);
		}
		touch(id);
	}

	// ---------- 좋아요 ----------

	@Transactional
	public LikeResult like(long id, UUID userId, boolean on) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		teams.lockUser(userId);
		Row c = row(id);
		if (!c.publiclyVisible() && !canManage(c, userId)) {
			throw new BusinessException(CollectionErrorCode.NOT_FOUND);
		}
		if (on) {
			if (!c.publiclyVisible() || isOwnerSide(c, userId)) {
				throw new BusinessException(CollectionErrorCode.CANNOT_LIKE);
			}
			jdbc.sql("INSERT INTO collection_likes (collection_id, user_id) VALUES (:c, :u) ON CONFLICT DO NOTHING")
				.param("c", id)
				.param("u", userId)
				.update();
		}
		else {
			jdbc.sql("DELETE FROM collection_likes WHERE collection_id = :c AND user_id = :u").param("c", id).param("u", userId).update();
		}
		long count = jdbc.sql("SELECT count(*) FROM collection_likes WHERE collection_id = :c").param("c", id).query(Long.class).single();
		return new LikeResult(on, count);
	}

	// ---------- 저장(정책 Q061~073) ----------

	/**
	 * 컬렉션 저장·해제. 신규 저장은 공개·정상 컬렉션만 되고, 개인 소유자와 팀 소유자·관리자는 할 수 없다(일반 팀원은 재방문
	 * 편의로 허용하지만 공식 저장 수·인기 점수에는 넣지 않는다). 해제는 비공개 전환된 컬렉션에서도 할 수 있다.
	 */
	@Transactional
	public SaveResult save(long id, UUID userId, boolean on) {
		if (userId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		teams.lockUser(userId);
		Row c = row(id);
		boolean alreadySaved = jdbc.sql("SELECT EXISTS (SELECT 1 FROM collection_saves WHERE collection_id = :c AND user_id = :u)")
			.param("c", id)
			.param("u", userId)
			.query(Boolean.class)
			.single();
		if (!c.publiclyVisible() && !canManage(c, userId) && !(alreadySaved && !on)) {
			throw new BusinessException(CollectionErrorCode.NOT_FOUND);
		}
		if (on) {
			if (!c.publiclyVisible() || canManage(c, userId)) {
				throw new BusinessException(CollectionErrorCode.CANNOT_SAVE);
			}
			jdbc.sql("INSERT INTO collection_saves (collection_id, user_id) VALUES (:c, :u) ON CONFLICT DO NOTHING")
				.param("c", id)
				.param("u", userId)
				.update();
		}
		else {
			jdbc.sql("DELETE FROM collection_saves WHERE collection_id = :c AND user_id = :u").param("c", id).param("u", userId).update();
		}
		long count = jdbc.sql("SELECT " + OFFICIAL_SAVES + " FROM collections c WHERE c.collection_id = :c")
			.param("c", id)
			.query(Long.class)
			.single();
		return new SaveResult(on, count);
	}

	/** 내가 저장한 컬렉션(저장 시각 최신순). 접근할 수 없는 컬렉션은 summary 없이 자리표시자로만 준다. */
	@Transactional(readOnly = true)
	public List<SavedCollection> savedBy(UUID userId) {
		record Saved(long id, Instant at) {
		}
		List<Saved> saved = jdbc.sql("SELECT collection_id, created_at FROM collection_saves WHERE user_id = :u ORDER BY created_at DESC, collection_id DESC")
			.param("u", userId)
			.query((rs, i) -> new Saved(rs.getLong(1), instant(rs, 2)))
			.list();
		if (saved.isEmpty()) {
			return List.of();
		}
		Map<Long, Summary> visible = new HashMap<>();
		jdbc.sql(SUMMARY_SELECT + " WHERE " + PUBLIC_ONLY + " AND c.collection_id IN (:ids)")
			.param("ids", saved.stream().map(Saved::id).toList())
			.param("viewer", userId)
			.query(CollectionService::summary)
			.list()
			.forEach(s -> visible.put(Long.parseLong(s.id()), s));
		return saved.stream()
			.map(s -> new SavedCollection(String.valueOf(s.id()), s.at(), visible.containsKey(s.id()), visible.get(s.id())))
			.toList();
	}

	// ---------- 폴더 복사로 만드는 컬렉션(정책 Q051~060) ----------

	/** 복사 계획의 한 분류. 선택한 폴더는 컬렉션 루트로, 하위 폴더는 분류로 옮긴다. */
	public record CopyNode(String name, List<Long> serviceIds, List<CopyNode> children) {
	}

	/**
	 * 폴더 구조를 담은 개인 컬렉션을 만든다. 서비스가 1개 이상 담기면 공개로 만들 수 있다(AUD-07: 최초 공개 조건은 서비스 1개
	 * 이상이므로 구성과 공개 선택을 함께 완성하는 이 생성에서는 공개를 허용한다). 한도(개인 5개·서비스 200개·분류 50개·3단계)는
	 * 일반 생성과 같다.
	 */
	@Transactional
	public Detail createFromPlan(UUID userId, String rawTitle, String rawSummary, String rawDescription,
			CollectionRequests.Visibility visibility, CopyNode root) {
		teams.lockActiveUser(userId);
		Fields f = Fields.of(rawTitle, rawSummary, rawDescription);
		long count = jdbc.sql("SELECT count(*) FROM collections WHERE owner_user_id = :u").param("u", userId).query(Long.class).single();
		if (count >= PERSONAL_LIMIT) {
			throw new BusinessException(CollectionErrorCode.COLLECTION_LIMIT);
		}
		if (visibility == CollectionRequests.Visibility.PUBLIC && plannedServices(root) < 1) {
			throw new BusinessException(CollectionErrorCode.PUBLISH_NEEDS_SERVICE);
		}
		long id = jdbc.sql("""
				INSERT INTO collections (owner_user_id, title, summary, description, visibility, created_by)
				VALUES (:u, :title, :summary, :description, 'PRIVATE', :u) RETURNING collection_id""")
			.param("u", userId)
			.param("title", f.title())
			.param("summary", f.summary())
			.param("description", f.description())
			.query(Long.class)
			.single();
		int[] totals = new int[2];
		insertPlan(id, null, root, 1, totals);
		if (totals[0] > ITEM_LIMIT) {
			throw new BusinessException(CollectionErrorCode.ITEM_LIMIT);
		}
		if (totals[1] > NODE_LIMIT) {
			throw new BusinessException(CollectionErrorCode.NODE_LIMIT);
		}
		if (visibility == CollectionRequests.Visibility.PUBLIC) {
			long items = jdbc.sql("SELECT count(*) FROM collection_items WHERE collection_id = :c").param("c", id).query(Long.class).single();
			if (items < 1) {
				throw new BusinessException(CollectionErrorCode.PUBLISH_NEEDS_SERVICE);
			}
			jdbc.sql("UPDATE collections SET visibility = 'PUBLIC', first_published_at = now() WHERE collection_id = :id")
				.param("id", id)
				.update();
		}
		emptiness.refresh(null);
		return detail(id, userId, false);
	}

	private static int plannedServices(CopyNode node) {
		return node.serviceIds().size() + node.children().stream().mapToInt(CollectionService::plannedServices).sum();
	}

	/** totals[0]=담은 서비스 수, totals[1]=분류 수. 저장 시점에 공개 서비스가 아니게 된 것은 건너뛴다. */
	private void insertPlan(long collectionId, Long nodeId, CopyNode node, int depth, int[] totals) {
		if (depth > MAX_DEPTH) {
			throw new BusinessException(CollectionErrorCode.INVALID_NODE_MOVE);
		}
		int position = 0;
		for (Long serviceId : node.serviceIds()) {
			int inserted = jdbc.sql("""
					INSERT INTO collection_items (collection_id, service_id, node_id, position)
					SELECT :c, s.service_id, :n, :p FROM services s WHERE s.service_id = :s AND s.visibility_status = 'PUBLIC'
					ON CONFLICT DO NOTHING""")
				.param("c", collectionId)
				.param("s", serviceId)
				.param("n", nodeId)
				.param("p", position)
				.update();
			if (inserted > 0) {
				position++;
				totals[0]++;
			}
		}
		int childPosition = 0;
		for (CopyNode child : node.children()) {
			long childId = jdbc.sql("INSERT INTO collection_nodes (collection_id, parent_id, name, position) VALUES (:c, :p, :n, :pos) RETURNING node_id")
				.param("c", collectionId)
				.param("p", nodeId)
				.param("n", child.name())
				.param("pos", childPosition++)
				.query(Long.class)
				.single();
			totals[1]++;
			insertPlan(collectionId, childId, child, depth + 1, totals);
		}
	}

	// ---------- 내부 ----------

	private void touch(long id) {
		jdbc.sql("UPDATE collections SET updated_at = now() WHERE collection_id = :id").param("id", id).update();
	}

	private void requireNode(long collectionId, long nodeId) {
		boolean found = jdbc.sql("SELECT EXISTS (SELECT 1 FROM collection_nodes WHERE node_id = :n AND collection_id = :c)")
			.param("n", nodeId)
			.param("c", collectionId)
			.query(Boolean.class)
			.single();
		if (!found) {
			throw new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND);
		}
	}

	/** 분류의 깊이(컬렉션 바로 아래 분류가 2단계). */
	private int depthOf(long collectionId, long nodeId) {
		return depthIn(nodes(collectionId), nodeId);
	}

	private static int depthIn(List<NodeRow> all, long nodeId) {
		int depth = 1;
		for (Long cursor = nodeId; cursor != null; cursor = parentOf(all, cursor)) {
			depth++;
			if (depth > 50) {
				break;
			}
		}
		return depth;
	}

	private static Long parentOf(List<NodeRow> all, long nodeId) {
		for (NodeRow n : all) {
			if (n.id() == nodeId) {
				return n.parentId();
			}
		}
		throw new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND);
	}

	/** 분류 자신을 1로 센 하위 높이. */
	private static int height(List<NodeRow> all, long nodeId) {
		int best = 0;
		for (NodeRow child : all) {
			if (java.util.Objects.equals(child.parentId(), nodeId)) {
				best = Math.max(best, height(all, child.id()));
			}
		}
		return best + 1;
	}

	private static String nodeName(String raw) {
		String name = raw == null ? "" : raw.strip();
		if (name.isEmpty() || name.codePointCount(0, name.length()) > 30 || name.codePoints().anyMatch(Character::isISOControl)) {
			throw new BusinessException(CollectionErrorCode.INVALID_INPUT);
		}
		return name;
	}

	private String verifiedCover(String url) {
		if (url == null || url.isBlank()) {
			return null;
		}
		if (!images.isOwnUrl(url)) {
			throw new BusinessException(CollectionErrorCode.INVALID_INPUT);
		}
		images.verify(url);
		return url;
	}

	/** 정리한 입력 값. */
	private record Fields(String title, String summary, String description) {

		static Fields of(String rawTitle, String rawSummary, String rawDescription) {
			String title = rawTitle == null ? "" : rawTitle.strip();
			String summary = rawSummary == null ? "" : rawSummary.strip();
			String description = rawDescription == null || rawDescription.isBlank() ? null : rawDescription.strip();
			if (title.isEmpty() || title.codePointCount(0, title.length()) > 50 || summary.isEmpty()
					|| summary.codePointCount(0, summary.length()) > 100
					|| (description != null && description.codePointCount(0, description.length()) > 3000)
					|| title.codePoints().anyMatch(Character::isISOControl)
					|| summary.codePoints().anyMatch(Character::isISOControl)) {
				throw new BusinessException(CollectionErrorCode.INVALID_INPUT);
			}
			return new Fields(title, summary, description);
		}

	}

}
