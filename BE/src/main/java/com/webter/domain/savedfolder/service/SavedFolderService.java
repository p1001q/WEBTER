package com.webter.domain.savedfolder.service;

import com.webter.domain.collection.dto.CollectionRequests;
import com.webter.domain.collection.service.CollectionService;
import com.webter.domain.collection.service.CollectionService.CopyNode;
import com.webter.domain.savedfolder.dto.FolderDtos.CopyPreview;
import com.webter.domain.savedfolder.dto.FolderDtos.CopyResult;
import com.webter.domain.savedfolder.dto.FolderDtos.Folder;
import com.webter.domain.savedfolder.dto.FolderDtos.Impact;
import com.webter.domain.savedfolder.dto.FolderDtos.Item;
import com.webter.domain.savedfolder.dto.FolderDtos.Overview;
import com.webter.domain.savedfolder.dto.FolderRequests;
import com.webter.domain.savedfolder.exception.FolderErrorCode;
import com.webter.domain.team.service.TeamAccess;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.sql.Array;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 개인 저장 폴더(정책 Q036~060). 폴더는 본인만 쓰고, 서비스 저장(service_reactions SAVE)은 한 관계로 두며 폴더는 분류만 한다.
 * 회원당 100개·3단계·이름 30자·같은 상위 안 이름 중복 불가는 변경마다 회원 행을 잠가 직렬화하고 DB의 UNIQUE·CHECK로 한 번 더 막는다.
 * 저장 해제·서비스 삭제·탈퇴로 저장이 사라지면 폴더 연결은 FK로 함께 사라진다.
 */
@Service
@RequiredArgsConstructor
public class SavedFolderService {

	public static final int FOLDER_LIMIT = 100;

	public static final int MAX_DEPTH = 3;

	public static final int NAME_MAX = 30;

	private final JdbcClient jdbc;

	private final TeamAccess teams;

	private final CollectionService collections;

	private record Row(long id, Long parentId, String name, int position, int depth) {
	}

	// ---------- 조회 ----------

	private List<Row> rows(UUID userId) {
		return jdbc.sql("SELECT folder_id, parent_id, name, position, depth FROM saved_folders WHERE user_id = :u ORDER BY position, folder_id")
			.param("u", userId)
			.query((rs, i) -> new Row(rs.getLong(1), (Long) rs.getObject(2), rs.getString(3), rs.getInt(4), rs.getInt(5)))
			.list();
	}

	/** 같은 상위 폴더 안에 같은 이름(대소문자 무시)이 있는지. except는 이름을 바꾸거나 옮기는 폴더 자신이다. */
	private static void requireFreeName(List<Row> rows, Long parentId, String name, long except) {
		boolean taken = rows.stream()
			.anyMatch(r -> r.id() != except && Objects.equals(r.parentId(), parentId) && r.name().equalsIgnoreCase(name));
		if (taken) {
			throw new BusinessException(FolderErrorCode.NAME_DUPLICATED);
		}
	}

	/** 동시 요청이 사전 점검을 지나쳐도 DB의 UNIQUE 위반을 이름 중복으로 바꾼다. */
	private static boolean isUniqueViolation(RuntimeException e) {
		if (e instanceof DuplicateKeyException) {
			return true;
		}
		return e instanceof org.springframework.jdbc.UncategorizedSQLException u && u.getSQLException() != null
				&& "23505".equals(u.getSQLException().getSQLState());
	}

	private static Row find(List<Row> rows, long id) {
		return rows.stream().filter(r -> r.id() == id).findFirst().orElseThrow(() -> new BusinessException(FolderErrorCode.NOT_FOUND));
	}

	@Transactional(readOnly = true)
	public Overview overview(UUID userId) {
		List<Row> rows = rows(userId);
		Map<Long, Long> counts = new HashMap<>();
		jdbc.sql("SELECT folder_id, count(*) FROM saved_folder_items WHERE user_id = :u GROUP BY folder_id")
			.param("u", userId)
			.query((rs, i) -> {
				counts.put(rs.getLong(1), rs.getLong(2));
				return 0;
			})
			.list();
		long total = jdbc.sql("SELECT count(*) FROM service_reactions WHERE user_id = :u AND reaction_type = 'SAVE'")
			.param("u", userId)
			.query(Long.class)
			.single();
		long unclassified = jdbc.sql("""
				SELECT count(*) FROM service_reactions r WHERE r.user_id = :u AND r.reaction_type = 'SAVE'
				  AND NOT EXISTS (SELECT 1 FROM saved_folder_items fi WHERE fi.user_id = r.user_id AND fi.service_id = r.service_id)""")
			.param("u", userId)
			.query(Long.class)
			.single();
		return new Overview(children(rows, null, counts), total, unclassified, rows.size(), FOLDER_LIMIT, MAX_DEPTH, NAME_MAX);
	}

	private static List<Folder> children(List<Row> rows, Long parent, Map<Long, Long> counts) {
		return rows.stream()
			.filter(r -> Objects.equals(r.parentId(), parent))
			.sorted(Comparator.comparingInt(Row::position).thenComparingLong(Row::id))
			.map(r -> new Folder(String.valueOf(r.id()), r.name(), r.depth(), r.position(), counts.getOrDefault(r.id(), 0L),
					children(rows, r.id(), counts)))
			.toList();
	}

	/** 저장한 서비스 목록. scope는 ALL·UNCLASSIFIED·FOLDER, sort는 LATEST·OLDEST(폴더에서는 MANUAL도 가능)이다. */
	@Transactional(readOnly = true)
	public List<Item> items(UUID userId, String scope, Long folderId, String sort) {
		String sc = scope == null || scope.isBlank() ? "ALL" : scope.toUpperCase();
		boolean inFolder = sc.equals("FOLDER");
		if (!inFolder && !sc.equals("ALL") && !sc.equals("UNCLASSIFIED")) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		String so = sort == null || sort.isBlank() ? (inFolder ? "MANUAL" : "LATEST") : sort.toUpperCase();
		if (!so.equals("LATEST") && !so.equals("OLDEST") && !(so.equals("MANUAL") && inFolder)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (inFolder) {
			if (folderId == null) {
				throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
			}
			find(rows(userId), folderId);
		}
		String order = switch (so) {
			case "MANUAL" -> "fi.position, r.service_id";
			case "OLDEST" -> "r.created_at ASC, r.service_id ASC";
			default -> "r.created_at DESC, r.service_id DESC";
		};
		String join = inFolder ? "JOIN saved_folder_items fi ON fi.folder_id = :f AND fi.service_id = r.service_id AND fi.user_id = r.user_id" : "";
		String position = inFolder ? "fi.position" : "0";
		String where = sc.equals("UNCLASSIFIED")
				? " AND NOT EXISTS (SELECT 1 FROM saved_folder_items x WHERE x.user_id = r.user_id AND x.service_id = r.service_id)"
				: "";
		var query = jdbc.sql("SELECT r.service_id, r.created_at, s.name, s.visibility_status, " + position + " AS pos, "
				+ "(SELECT array_agg(x.folder_id ORDER BY x.folder_id) FROM saved_folder_items x WHERE x.user_id = r.user_id AND x.service_id = r.service_id) AS folders "
				+ "FROM service_reactions r JOIN services s ON s.service_id = r.service_id " + join
				+ " WHERE r.user_id = :u AND r.reaction_type = 'SAVE'" + where + " ORDER BY " + order)
			.param("u", userId);
		if (inFolder) {
			query = query.param("f", folderId);
		}
		return query.query((rs, i) -> new Item(String.valueOf(rs.getLong("service_id")),
				rs.getObject("created_at", OffsetDateTime.class).toInstant(), rs.getString("name"),
				rs.getString("visibility_status"), ids(rs.getArray("folders")), rs.getInt("pos")))
			.list();
	}

	private static List<String> ids(Array array) throws SQLException {
		if (array == null) {
			return List.of();
		}
		Object[] values = (Object[]) array.getArray();
		List<String> result = new ArrayList<>();
		for (Object v : values) {
			result.add(String.valueOf(v));
		}
		return result;
	}

	// ---------- 폴더 변경 ----------

	@Transactional
	public Folder create(UUID userId, FolderRequests.Create request) {
		teams.lockActiveUser(userId);
		String name = name(request.name());
		List<Row> rows = rows(userId);
		if (rows.size() >= FOLDER_LIMIT) {
			throw new BusinessException(FolderErrorCode.FOLDER_LIMIT);
		}
		int depth = 1;
		if (request.parentId() != null) {
			depth = find(rows, request.parentId()).depth() + 1;
			if (depth > MAX_DEPTH) {
				throw new BusinessException(FolderErrorCode.INVALID_MOVE);
			}
		}
		requireFreeName(rows, request.parentId(), name, -1);
		int position = jdbc.sql("SELECT coalesce(max(position) + 1, 0) FROM saved_folders WHERE user_id = :u AND parent_id IS NOT DISTINCT FROM :p")
			.param("u", userId)
			.param("p", request.parentId())
			.query(Integer.class)
			.single();
		try {
			long id = jdbc.sql("INSERT INTO saved_folders (user_id, parent_id, name, position, depth) VALUES (:u, :p, :n, :pos, :d) RETURNING folder_id")
				.param("u", userId)
				.param("p", request.parentId())
				.param("n", name)
				.param("pos", position)
				.param("d", depth)
				.query(Long.class)
				.single();
			return new Folder(String.valueOf(id), name, depth, position, 0, List.of());
		}
		catch (RuntimeException e) {
			if (isUniqueViolation(e)) {
				throw new BusinessException(FolderErrorCode.NAME_DUPLICATED);
			}
			throw e;
		}
	}

	@Transactional
	public Folder rename(UUID userId, long id, String rawName) {
		teams.lockActiveUser(userId);
		String name = name(rawName);
		List<Row> rows = rows(userId);
		Row row = find(rows, id);
		requireFreeName(rows, row.parentId(), name, id);
		try {
			jdbc.sql("UPDATE saved_folders SET name = :n, updated_at = now() WHERE folder_id = :f AND user_id = :u")
				.param("n", name)
				.param("f", id)
				.param("u", userId)
				.update();
		}
		catch (RuntimeException e) {
			if (isUniqueViolation(e)) {
				throw new BusinessException(FolderErrorCode.NAME_DUPLICATED);
			}
			throw e;
		}
		return new Folder(String.valueOf(id), name, row.depth(), row.position(), 0, List.of());
	}

	/** 폴더를 다른 폴더(또는 최상위)로 옮기고 형제 사이 순서를 정한다. 자기·하위로 옮기기와 3단계 초과는 거부한다. */
	@Transactional
	public Overview move(UUID userId, long id, FolderRequests.Move request) {
		teams.lockActiveUser(userId);
		List<Row> rows = rows(userId);
		Row node = find(rows, id);
		Long newParent = request.parentId();
		Row parent = newParent == null ? null : find(rows, newParent);
		for (Row cursor = parent; cursor != null; cursor = cursor.parentId() == null ? null : find(rows, cursor.parentId())) {
			if (cursor.id() == id) {
				throw new BusinessException(FolderErrorCode.INVALID_MOVE);
			}
		}
		int newDepth = parent == null ? 1 : parent.depth() + 1;
		if (newDepth + height(rows, id) - 1 > MAX_DEPTH) {
			throw new BusinessException(FolderErrorCode.INVALID_MOVE);
		}
		requireFreeName(rows, newParent, node.name(), id);
		try {
			jdbc.sql("UPDATE saved_folders SET parent_id = :p, updated_at = now() WHERE folder_id = :f AND user_id = :u")
				.param("p", newParent)
				.param("f", id)
				.param("u", userId)
				.update();
		}
		catch (RuntimeException e) {
			if (isUniqueViolation(e)) {
				throw new BusinessException(FolderErrorCode.NAME_DUPLICATED);
			}
			throw e;
		}
		int delta = newDepth - node.depth();
		if (delta != 0) {
			jdbc.sql("""
					WITH RECURSIVE sub(folder_id) AS (
					  SELECT folder_id FROM saved_folders WHERE folder_id = :f
					  UNION ALL
					  SELECT x.folder_id FROM saved_folders x JOIN sub ON x.parent_id = sub.folder_id)
					UPDATE saved_folders SET depth = depth + :delta WHERE folder_id IN (SELECT folder_id FROM sub)""")
				.param("f", id)
				.param("delta", delta)
				.update();
		}
		List<Long> siblings = new ArrayList<>(rows.stream()
			.filter(r -> r.id() != id && Objects.equals(r.parentId(), newParent))
			.sorted(Comparator.comparingInt(Row::position).thenComparingLong(Row::id))
			.map(Row::id)
			.toList());
		siblings.add(Math.max(0, Math.min(request.index(), siblings.size())), id);
		for (int i = 0; i < siblings.size(); i++) {
			jdbc.sql("UPDATE saved_folders SET position = :pos WHERE folder_id = :f").param("pos", i).param("f", siblings.get(i)).update();
		}
		return overview(userId);
	}

	/** 폴더 자신을 1로 센 하위 높이. */
	private static int height(List<Row> rows, long id) {
		int best = 0;
		for (Row r : rows) {
			if (Objects.equals(r.parentId(), id)) {
				best = Math.max(best, height(rows, r.id()));
			}
		}
		return best + 1;
	}

	@Transactional(readOnly = true)
	public Impact impact(UUID userId, long id) {
		find(rows(userId), id);
		return jdbc.sql("""
				WITH RECURSIVE sub(folder_id) AS (
				  SELECT folder_id FROM saved_folders WHERE folder_id = :f AND user_id = :u
				  UNION ALL
				  SELECT x.folder_id FROM saved_folders x JOIN sub ON x.parent_id = sub.folder_id)
				SELECT (SELECT count(*) FROM sub) - 1 AS folders,
				       (SELECT count(*) FROM saved_folder_items i WHERE i.folder_id IN (SELECT folder_id FROM sub)) AS links""")
			.param("f", id)
			.param("u", userId)
			.query((rs, i) -> new Impact(rs.getLong("folders"), rs.getLong("links")))
			.single();
	}

	/** 폴더와 하위 폴더, 그 안의 분류 관계를 지운다. 서비스 저장은 그대로 남는다. */
	@Transactional
	public void delete(UUID userId, long id) {
		teams.lockActiveUser(userId);
		find(rows(userId), id);
		jdbc.sql("DELETE FROM saved_folders WHERE folder_id = :f AND user_id = :u").param("f", id).param("u", userId).update();
	}

	// ---------- 폴더 안 서비스 ----------

	private boolean saved(UUID userId, long serviceId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM service_reactions WHERE user_id = :u AND service_id = :s AND reaction_type = 'SAVE')")
			.param("u", userId)
			.param("s", serviceId)
			.query(Boolean.class)
			.single();
	}

	@Transactional
	public void addItem(UUID userId, long folderId, long serviceId) {
		teams.lockActiveUser(userId);
		find(rows(userId), folderId);
		if (!saved(userId, serviceId)) {
			throw new BusinessException(FolderErrorCode.NOT_SAVED);
		}
		int inserted = insertLink(userId, folderId, serviceId);
		if (inserted == 0) {
			throw new BusinessException(FolderErrorCode.ITEM_DUPLICATED);
		}
	}

	private int insertLink(UUID userId, long folderId, long serviceId) {
		return jdbc.sql("""
				INSERT INTO saved_folder_items (folder_id, service_id, user_id, position)
				VALUES (:f, :s, :u, (SELECT coalesce(max(position) + 1, 0) FROM saved_folder_items WHERE folder_id = :f))
				ON CONFLICT DO NOTHING""")
			.param("f", folderId)
			.param("s", serviceId)
			.param("u", userId)
			.update();
	}

	@Transactional
	public void removeItem(UUID userId, long folderId, long serviceId) {
		teams.lockActiveUser(userId);
		find(rows(userId), folderId);
		jdbc.sql("DELETE FROM saved_folder_items WHERE folder_id = :f AND service_id = :s AND user_id = :u")
			.param("f", folderId)
			.param("s", serviceId)
			.param("u", userId)
			.update();
	}

	/** 폴더 안에서 서비스의 직접 순서를 바꾼다. */
	@Transactional
	public void moveItem(UUID userId, long folderId, long serviceId, int index) {
		teams.lockActiveUser(userId);
		find(rows(userId), folderId);
		List<Long> ordered = new ArrayList<>(jdbc.sql("SELECT service_id FROM saved_folder_items WHERE folder_id = :f ORDER BY position, service_id")
			.param("f", folderId)
			.query(Long.class)
			.list());
		if (!ordered.remove(Long.valueOf(serviceId))) {
			throw new BusinessException(FolderErrorCode.NOT_FOUND);
		}
		ordered.add(Math.max(0, Math.min(index, ordered.size())), serviceId);
		for (int i = 0; i < ordered.size(); i++) {
			jdbc.sql("UPDATE saved_folder_items SET position = :p WHERE folder_id = :f AND service_id = :s")
				.param("p", i)
				.param("f", folderId)
				.param("s", ordered.get(i))
				.update();
		}
	}

	/** 한 저장 서비스가 속할 폴더를 한 번에 정한다. 빈 목록이면 모든 폴더에서 빼 미분류가 된다. */
	@Transactional
	public List<String> assign(UUID userId, long serviceId, List<Long> folderIds) {
		teams.lockActiveUser(userId);
		if (!saved(userId, serviceId)) {
			throw new BusinessException(FolderErrorCode.NOT_SAVED);
		}
		List<Row> rows = rows(userId);
		Set<Long> wanted = new LinkedHashSet<>(folderIds);
		for (Long id : wanted) {
			find(rows, id);
		}
		jdbc.sql("DELETE FROM saved_folder_items WHERE user_id = :u AND service_id = :s AND NOT (folder_id = ANY (:keep))")
			.param("u", userId)
			.param("s", serviceId)
			.param("keep", wanted.toArray(new Long[0]))
			.update();
		for (Long id : wanted) {
			insertLink(userId, id, serviceId);
		}
		return wanted.stream().map(String::valueOf).toList();
	}

	// ---------- 모음터 복사 ----------

	private record Plan(CopyNode root, CopyPreview preview) {
	}

	@Transactional(readOnly = true)
	public CopyPreview preview(UUID userId, long folderId) {
		return plan(userId, folderId).preview();
	}

	/**
	 * 선택한 폴더와 하위 폴더를 개인 모음터로 복사한다. 선택 폴더는 모음터 루트가 되고 하위 폴더는 분류가 되며(폴더 3단계는
	 * 모음터 3단계에 그대로 들어간다), 같은 서비스는 처음 위치에만 담고 공개 서비스만 포함한다. 한도를 넘으면 일부만 잘라
	 * 성공 처리하지 않고 만들기 전에 거부한다. 복사 뒤 폴더와 모음터는 독립이고 원본은 바꾸지 않는다.
	 */
	@Transactional
	public CopyResult copy(UUID userId, long folderId, FolderRequests.Copy request) {
		teams.lockActiveUser(userId);
		Plan plan = plan(userId, folderId);
		if (!plan.preview().canCopy()) {
			throw new BusinessException(FolderErrorCode.COPY_LIMIT, FolderErrorCode.COPY_LIMIT.getMessage(), plan.preview());
		}
		var detail = collections.createFromPlan(userId, request.title(), request.summary(), request.description(),
				request.visibility(), plan.root());
		return new CopyResult(detail, plan.preview());
	}

	private Plan plan(UUID userId, long folderId) {
		List<Row> rows = rows(userId);
		Row selected = find(rows, folderId);
		Map<Long, List<long[]>> linksByFolder = new HashMap<>();
		jdbc.sql("""
				WITH RECURSIVE sub(folder_id) AS (
				  SELECT folder_id FROM saved_folders WHERE folder_id = :f AND user_id = :u
				  UNION ALL
				  SELECT x.folder_id FROM saved_folders x JOIN sub ON x.parent_id = sub.folder_id)
				SELECT i.folder_id, i.service_id, (s.visibility_status = 'PUBLIC') AS is_public
				FROM saved_folder_items i JOIN services s ON s.service_id = i.service_id
				WHERE i.folder_id IN (SELECT folder_id FROM sub) ORDER BY i.position, i.service_id""")
			.param("f", folderId)
			.param("u", userId)
			.query((rs, n) -> {
				linksByFolder.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(new long[] { rs.getLong(2), rs.getBoolean(3) ? 1 : 0 });
				return 0;
			})
			.list();
		Set<Long> seen = new HashSet<>();
		Set<Long> excluded = new HashSet<>();
		long[] stats = new long[3]; // 포함, 중복, 분류 수
		CopyNode root = build(rows, selected, linksByFolder, seen, excluded, stats);
		stats[2]--; // 선택 폴더 자신은 루트라 분류가 아니다
		long personal = jdbc.sql("SELECT count(*) FROM collections WHERE owner_user_id = :u").param("u", userId).query(Long.class).single();
		List<String> violations = new ArrayList<>();
		if (personal >= CollectionService.PERSONAL_LIMIT) {
			violations.add("COLLECTION_LIMIT");
		}
		if (stats[0] > CollectionService.ITEM_LIMIT) {
			violations.add("ITEM_LIMIT");
		}
		if (stats[2] > CollectionService.NODE_LIMIT) {
			violations.add("NODE_LIMIT");
		}
		int depth = height(rows, folderId);
		if (depth > CollectionService.MAX_DEPTH) {
			violations.add("DEPTH_LIMIT");
		}
		CopyPreview preview = new CopyPreview(stats[0], excluded.size(), stats[1], stats[2], depth, personal,
				CollectionService.PERSONAL_LIMIT, CollectionService.ITEM_LIMIT, CollectionService.NODE_LIMIT,
				List.copyOf(violations), violations.isEmpty());
		return new Plan(root, preview);
	}

	/** 폴더 자신의 서비스를 먼저, 이어서 하위 폴더를 순서대로 훑으며 처음 나온 위치에만 담는다. */
	private CopyNode build(List<Row> rows, Row folder, Map<Long, List<long[]>> links, Set<Long> seen, Set<Long> excluded,
			long[] stats) {
		List<Long> serviceIds = new ArrayList<>();
		for (long[] link : links.getOrDefault(folder.id(), List.of())) {
			long serviceId = link[0];
			if (link[1] == 0) {
				excluded.add(serviceId);
			}
			else if (seen.add(serviceId)) {
				serviceIds.add(serviceId);
				stats[0]++;
			}
			else {
				stats[1]++;
			}
		}
		stats[2]++;
		List<CopyNode> children = rows.stream()
			.filter(r -> Objects.equals(r.parentId(), folder.id()))
			.sorted(Comparator.comparingInt(Row::position).thenComparingLong(Row::id))
			.map(r -> build(rows, r, links, seen, excluded, stats))
			.toList();
		return new CopyNode(folder.name(), serviceIds, children);
	}

	// ---------- 내부 ----------

	private static String name(String raw) {
		String name = raw == null ? "" : raw.strip();
		if (name.isEmpty() || name.codePointCount(0, name.length()) > NAME_MAX || name.codePoints().anyMatch(Character::isISOControl)) {
			throw new BusinessException(FolderErrorCode.INVALID_NAME);
		}
		return name;
	}

}
