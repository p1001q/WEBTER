package com.webter.domain.collection.service;

import java.time.Instant;
import java.util.UUID;

/** 컬렉션 한 행(권한 판단에 필요한 값). 컬렉션 서비스들이 함께 쓴다. */
record CollectionRow(long id, UUID ownerUserId, Long ownerTeamId, String title, String summary, String description,
		String cover, String visibility, String moderation, Instant firstPublishedAt, Instant createdAt,
		Instant updatedAt) {

	boolean publiclyVisible() {
		return "PUBLIC".equals(visibility) && "NORMAL".equals(moderation);
	}

}
