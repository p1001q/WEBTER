package com.webter.domain.collection.service;

import com.webter.domain.collection.dto.CollectionDtos.Detail;
import com.webter.domain.collection.dto.CollectionDtos.Item;
import com.webter.domain.collection.dto.CollectionDtos.LikeResult;
import com.webter.domain.collection.dto.CollectionDtos.Mine;
import com.webter.domain.collection.dto.CollectionDtos.Node;
import com.webter.domain.collection.dto.CollectionDtos.NodeImpact;
import com.webter.domain.collection.dto.CollectionDtos.SaveResult;
import com.webter.domain.collection.dto.CollectionDtos.SavedCollection;
import com.webter.domain.collection.dto.CollectionDtos.Summary;
import com.webter.domain.collection.dto.CollectionRequests;
import com.webter.domain.collection.exception.CollectionErrorCode;
import com.webter.domain.team.exception.TeamErrorCode;
import com.webter.domain.team.service.TeamAccess;
import com.webter.domain.team.service.TeamEmptiness;
import com.webter.domain.upload.service.ImageVerifier;
import com.webter.global.exception.BusinessException;
import com.webter.global.response.PageResult;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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

	private final TeamAccess teams;

	private final TeamEmptiness emptiness;

	private final ImageVerifier images;

	private final CollectionAccess access;

	private final CollectionQueries queries;

	private final CollectionDetails details;

	private final CollectionTree tree;

	private final CollectionReactions reactions;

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
		return details.detail(id, userId, false);
	}

	@Transactional
	public Detail update(long id, UUID userId, CollectionRequests.Update request) {
		CollectionRow c = access.manageable(id, userId);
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
		return details.detail(id, userId, false);
	}

	/** 공개 설정만 바꾼다. 운영진이 숨긴 컬렉션은 작성자가 공개로 되돌릴 수 없고, 처음 공개하려면 서비스가 1개 이상 있어야 한다. */
	@Transactional
	public Detail setVisibility(long id, UUID userId, CollectionRequests.Visibility visibility) {
		CollectionRow c = access.manageable(id, userId);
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
		return details.detail(id, userId, false);
	}

	@Transactional
	public void delete(long id, UUID userId) {
		CollectionRow c = access.manageable(id, userId);
		jdbc.sql("DELETE FROM collections WHERE collection_id = :id").param("id", id).update();
		emptiness.refresh(c.ownerTeamId());
	}

	// ---------- 조회·편집·반응은 역할별 서비스에 맡긴다(공개 메서드는 그대로 유지) ----------

	public PageResult<Summary> explore(String sort, String query, String owner, int page, int size, UUID viewer) {
		return queries.explore(sort, query, owner, page, size, viewer);
	}

	public Mine mine(UUID userId) {
		return queries.mine(userId);
	}

	public PageResult<Summary> ofUser(UUID userId, String relation, int page, int size, UUID viewer) {
		return queries.ofUser(userId, relation, page, size, viewer);
	}

	public PageResult<Summary> ofTeam(long teamId, int page, int size, UUID viewer) {
		return queries.ofTeam(teamId, page, size, viewer);
	}

	public PageResult<Summary> ofService(long serviceId, int page, int size, UUID viewer) {
		return queries.ofService(serviceId, page, size, viewer);
	}

	public Detail detail(long id, UUID viewerId, boolean admin) {
		return details.detail(id, viewerId, admin);
	}

	public Node createNode(long id, UUID userId, CollectionRequests.NodeCreate request) {
		return tree.createNode(id, userId, request);
	}

	public Node renameNode(long id, long nodeId, UUID userId, String rawName) {
		return tree.renameNode(id, nodeId, userId, rawName);
	}

	public Detail moveNode(long id, long nodeId, UUID userId, CollectionRequests.NodeMove request) {
		return tree.moveNode(id, nodeId, userId, request);
	}

	public NodeImpact impact(long id, long nodeId, UUID userId) {
		return tree.impact(id, nodeId, userId);
	}

	public void deleteNode(long id, long nodeId, UUID userId) {
		tree.deleteNode(id, nodeId, userId);
	}

	public Item addItem(long id, UUID userId, CollectionRequests.ItemCreate request) {
		return tree.addItem(id, userId, request);
	}

	public Detail moveItem(long id, long itemId, UUID userId, CollectionRequests.ItemMove request) {
		return tree.moveItem(id, itemId, userId, request);
	}

	public void removeItem(long id, long itemId, UUID userId) {
		tree.removeItem(id, itemId, userId);
	}

	public LikeResult like(long id, UUID userId, boolean on) {
		return reactions.like(id, userId, on);
	}

	public SaveResult save(long id, UUID userId, boolean on) {
		return reactions.save(id, userId, on);
	}

	public List<SavedCollection> savedBy(UUID userId) {
		return reactions.savedBy(userId);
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
		return details.detail(id, userId, false);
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