package com.webter.domain.collection.dto;

import com.webter.domain.team.dto.TeamBrief;
import com.webter.domain.webservice.dto.ServiceResponse;
import com.webter.domain.webservice.entity.AvailabilityStatus;
import java.time.Instant;
import java.util.List;

/** 컬렉션 응답 모양 모음. 소유 주체는 owner(개인) 또는 team(팀) 중 하나만 값이 있다. */
public final class CollectionDtos {

	private CollectionDtos() {
	}

	public record Summary(String id, String title, String summary, String coverImageUrl, String visibility,
			String moderation, ServiceResponse.Owner owner, TeamBrief team, long serviceCount, Long totalItemCount,
			long likeCount, long saveCount, Instant createdAt, Instant updatedAt, String ownerAvatarUrl, boolean liked,
			boolean saved, boolean canLike, boolean canSave) {
	}

	public record Detail(String id, String title, String summary, String coverImageUrl, String visibility,
			String moderation, ServiceResponse.Owner owner, TeamBrief team, long serviceCount, long likeCount,
			long saveCount, Instant createdAt, Instant updatedAt, String description, Instant firstPublishedAt,
			boolean liked, boolean canLike, boolean saved, boolean canSave, Manage manage, Node tree) {
	}

	/** 관리 권한자에게만 오는 정보. totalItemCount는 숨김 서비스까지 센 값이다. */
	public record Manage(long totalItemCount, int itemLimit, long nodeCount, int nodeLimit, int maxDepth,
			boolean canEditVisibility) {
	}

	/** 분류 노드. 루트(컬렉션 바로 아래)는 id·name이 null이고 depth 1이다. */
	public record Node(String id, String name, int depth, int position, List<Item> items, List<Node> children) {
	}

	/** 포함 서비스. 숨김 서비스는 관리자에게 service null·hidden true 자리표시자로만 온다. */
	public record Item(String itemId, int position, boolean hidden, ServiceBrief service) {
	}

	public record ServiceBrief(String id, String name, String tagline, String iconUrl, String thumbnailUrl,
			AvailabilityStatus availability, ServiceResponse.Owner owner, TeamBrief team, Instant createdAt, long likes, List<String> categories) {
	}

	public record LikeResult(boolean liked, long likeCount) {
	}

	/** 컬렉션 저장 결과. saveCount는 공식(소유 주체 쪽을 뺀) 저장 수다. */
	public record SaveResult(boolean saved, long saveCount) {
	}

	/** 내가 저장한 컬렉션. 비공개·운영진 제재 중이면 접근이 제한돼 summary 없이 저장 해제만 할 수 있다. */
	public record SavedCollection(String id, Instant savedAt, boolean accessible, Summary summary) {
	}

	public record NodeImpact(long serviceCount, long descendantNodeCount) {
	}

	public record Mine(List<Summary> items, int personalLimit, long personalCount, int teamLimit) {
	}

}
