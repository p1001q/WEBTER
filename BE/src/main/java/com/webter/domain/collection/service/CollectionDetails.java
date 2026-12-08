package com.webter.domain.collection.service;

import com.webter.domain.collection.dto.CollectionDtos.Detail;
import com.webter.domain.collection.dto.CollectionDtos.Item;
import com.webter.domain.collection.dto.CollectionDtos.Manage;
import com.webter.domain.collection.dto.CollectionDtos.Node;
import com.webter.domain.collection.dto.CollectionDtos.ServiceBrief;
import com.webter.domain.collection.dto.CollectionDtos.Summary;
import com.webter.domain.team.dto.TeamBrief;
import com.webter.domain.webservice.dto.ServiceResponse;
import com.webter.domain.webservice.entity.AvailabilityStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 컬렉션 상세(분류 트리·포함 서비스 포함) 조회. 읽기 전용이다. */
@Service
@RequiredArgsConstructor
class CollectionDetails {

	private final JdbcClient jdbc;

	private final CollectionAccess access;

	@Transactional(readOnly = true)
	public Detail detail(long id, UUID viewerId, boolean admin) {
		CollectionRow c = access.viewable(id, viewerId, admin);
		boolean manager = access.canManage(c, viewerId);
		Summary s = jdbc.sql(CollectionSql.SUMMARY_SELECT + " WHERE c.collection_id = :id")
			.param("id", id)
			.param("viewer", viewerId)
			.query(CollectionSql::summary)
			.single();
		boolean liked = viewerId != null && jdbc.sql("SELECT EXISTS (SELECT 1 FROM collection_likes WHERE collection_id = :c AND user_id = :u)")
			.param("c", id)
			.param("u", viewerId)
			.query(Boolean.class)
			.single();
		boolean canLike = viewerId != null && c.publiclyVisible() && !access.isOwnerSide(c, viewerId);
		boolean saved = viewerId != null && jdbc.sql("SELECT EXISTS (SELECT 1 FROM collection_saves WHERE collection_id = :c AND user_id = :u)")
			.param("c", id)
			.param("u", viewerId)
			.query(Boolean.class)
			.single();
		boolean canSave = viewerId != null && c.publiclyVisible() && !access.canManage(c, viewerId);
		List<NodeRow> nodes = nodes(id);
		Manage manage = manager ? new Manage(s.totalItemCount() == null ? 0 : s.totalItemCount(), CollectionService.ITEM_LIMIT, nodes.size(),
				CollectionService.NODE_LIMIT, CollectionService.MAX_DEPTH, "NORMAL".equals(c.moderation())) : null;
		return new Detail(s.id(), s.title(), s.summary(), s.coverImageUrl(), s.visibility(), s.moderation(), s.owner(),
				s.team(), s.serviceCount(), s.likeCount(), s.saveCount(), s.createdAt(), s.updatedAt(),
				c.description() == null ? "" : c.description(), c.firstPublishedAt(), liked, canLike, saved, canSave, manage, tree(id, nodes, manager, viewerId));
	}

	record NodeRow(long id, Long parentId, String name, int position) {
	}

	List<NodeRow> nodes(long collectionId) {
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
				       s.thumbnail_url, s.availability_status, s.team_id, s.created_at AS service_created_at,
				       (SELECT count(*) FROM service_reactions r WHERE r.service_id = s.service_id AND r.reaction_type = 'LIKE') AS service_likes,
				       ARRAY(SELECT cat.code FROM service_categories sc JOIN categories cat ON cat.category_id = sc.category_id WHERE sc.service_id = s.service_id ORDER BY sc.sort_order) AS service_categories,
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
							AvailabilityStatus.valueOf(rs.getString("availability_status")), owner, team,
							rs.getTimestamp("service_created_at").toInstant(), rs.getLong("service_likes"),
							java.util.Arrays.asList((String[]) rs.getArray("service_categories").getArray()));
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

}
