package com.webter.domain.collection.service;

import com.webter.domain.collection.dto.CollectionDtos.Detail;
import com.webter.domain.collection.dto.CollectionDtos.Item;
import com.webter.domain.collection.dto.CollectionDtos.Node;
import com.webter.domain.collection.dto.CollectionDtos.NodeImpact;
import com.webter.domain.collection.dto.CollectionRequests;
import com.webter.domain.collection.exception.CollectionErrorCode;
import com.webter.domain.webservice.exception.ServiceErrorCode;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 컬렉션의 분류(폴더)와 포함 서비스 편집. 관리 권한과 컬렉션 행 잠금은 CollectionAccess가 확인한다. */
@Service
@RequiredArgsConstructor
class CollectionTree {

	private final JdbcClient jdbc;

	private final CollectionAccess access;

	private final CollectionDetails details;

	@Transactional
	public Node createNode(long id, UUID userId, CollectionRequests.NodeCreate request) {
		access.manageable(id, userId);
		String name = nodeName(request.name());
		int depth = request.parentId() == null ? 2 : depthOf(id, request.parentId()) + 1;
		if (depth > CollectionService.MAX_DEPTH) {
			throw new BusinessException(CollectionErrorCode.INVALID_NODE_MOVE);
		}
		long count = jdbc.sql("SELECT count(*) FROM collection_nodes WHERE collection_id = :c").param("c", id).query(Long.class).single();
		if (count >= CollectionService.NODE_LIMIT) {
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
		access.touch(id);
		return new Node(String.valueOf(nodeId), name, depth, position, List.of(), List.of());
	}

	@Transactional
	public Node renameNode(long id, long nodeId, UUID userId, String rawName) {
		access.manageable(id, userId);
		String name = nodeName(rawName);
		int updated = jdbc.sql("UPDATE collection_nodes SET name = :n WHERE node_id = :node AND collection_id = :c")
			.param("n", name)
			.param("node", nodeId)
			.param("c", id)
			.update();
		if (updated == 0) {
			throw new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND);
		}
		access.touch(id);
		CollectionDetails.NodeRow n = details.nodes(id).stream().filter(x -> x.id() == nodeId).findFirst().orElseThrow();
		return new Node(String.valueOf(n.id()), n.name(), depthOf(id, n.id()), n.position(), List.of(), List.of());
	}

	/** 분류를 다른 분류(또는 컬렉션 바로 아래)로 옮기고 형제 사이 순서를 정한다. */
	@Transactional
	public Detail moveNode(long id, long nodeId, UUID userId, CollectionRequests.NodeMove request) {
		access.manageable(id, userId);
		List<CollectionDetails.NodeRow> all = details.nodes(id);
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
		if (newDepth + height(all, nodeId) - 1 > CollectionService.MAX_DEPTH) {
			throw new BusinessException(CollectionErrorCode.INVALID_NODE_MOVE);
		}
		List<Long> siblings = new ArrayList<>(all.stream()
			.filter(n -> n.id() != nodeId && java.util.Objects.equals(n.parentId(), newParent))
			.sorted(Comparator.comparingInt(CollectionDetails.NodeRow::position).thenComparingLong(CollectionDetails.NodeRow::id))
			.map(CollectionDetails.NodeRow::id)
			.toList());
		siblings.add(Math.max(0, Math.min(request.index(), siblings.size())), nodeId);
		jdbc.sql("UPDATE collection_nodes SET parent_id = :p WHERE node_id = :n").param("p", newParent).param("n", nodeId).update();
		for (int i = 0; i < siblings.size(); i++) {
			jdbc.sql("UPDATE collection_nodes SET position = :pos WHERE node_id = :n").param("pos", i).param("n", siblings.get(i)).update();
		}
		access.touch(id);
		return details.detail(id, userId, false);
	}

	@Transactional(readOnly = true)
	public NodeImpact impact(long id, long nodeId, UUID userId) {
		CollectionRow c = access.row(id);
		if (!access.canManage(c, userId)) {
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
		access.manageable(id, userId);
		impactOf(id, nodeId);
		jdbc.sql("DELETE FROM collection_nodes WHERE node_id = :n AND collection_id = :c").param("n", nodeId).param("c", id).update();
		access.touch(id);
	}

	// ---------- 포함 서비스 ----------

	@Transactional
	public Item addItem(long id, UUID userId, CollectionRequests.ItemCreate request) {
		access.manageable(id, userId);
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
		if (total >= CollectionService.ITEM_LIMIT) {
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
		access.touch(id);
		Detail d = details.detail(id, userId, false);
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
		access.manageable(id, userId);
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
		access.touch(id);
		return details.detail(id, userId, false);
	}

	@Transactional
	public void removeItem(long id, long itemId, UUID userId) {
		access.manageable(id, userId);
		int deleted = jdbc.sql("DELETE FROM collection_items WHERE item_id = :i AND collection_id = :c").param("i", itemId).param("c", id).update();
		if (deleted == 0) {
			throw new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND);
		}
		access.touch(id);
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
		return depthIn(details.nodes(collectionId), nodeId);
	}

	private static int depthIn(List<CollectionDetails.NodeRow> all, long nodeId) {
		int depth = 1;
		for (Long cursor = nodeId; cursor != null; cursor = parentOf(all, cursor)) {
			depth++;
			if (depth > 50) {
				break;
			}
		}
		return depth;
	}

	private static Long parentOf(List<CollectionDetails.NodeRow> all, long nodeId) {
		for (CollectionDetails.NodeRow n : all) {
			if (n.id() == nodeId) {
				return n.parentId();
			}
		}
		throw new BusinessException(CollectionErrorCode.NODE_OR_ITEM_NOT_FOUND);
	}

	/** 분류 자신을 1로 센 하위 높이. */
	private static int height(List<CollectionDetails.NodeRow> all, long nodeId) {
		int best = 0;
		for (CollectionDetails.NodeRow child : all) {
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


}
