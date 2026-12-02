package com.webter.domain.team.dto;

import com.webter.domain.team.entity.TeamRole;
import com.webter.domain.user.dto.LinkResponse;
import java.time.Instant;
import java.util.List;

/** 팀 프로필. manage는 소유자·관리자에게만 채운다. */
public record TeamDetail(String id, String publicId, String name, String avatarUrl, boolean moderated,
		long memberCount, TeamRole role, String bio, List<LinkResponse> links, String contactEmail, long serviceCount,
		long collectionCount, Instant createdAt, Manage manage) {

	public record Manage(boolean canDelete, boolean canChangePublicId, PublicIdChange publicIdChange, Empty empty,
			Limits limits) {
	}

	public record PublicIdChange(int remaining, Instant nextChangeAt) {
	}

	/** 빈 팀 정리 상태. 삭제 예정이면 deleteScheduledAt이 있다. */
	public record Empty(boolean isEmpty, Instant deleteScheduledAt, Instant warnedAt) {
	}

	public record Limits(int memberLimit, InviteQuota inviteQuota) {
	}

	public record InviteQuota(int used, int limit) {
	}

}
