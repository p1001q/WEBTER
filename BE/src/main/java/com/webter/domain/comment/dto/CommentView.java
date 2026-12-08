package com.webter.domain.comment.dto;

import com.webter.domain.reaction.dto.InteractionAuthor;
import java.time.Instant;

/** reactionCount는 추천 수, reacted는 조회자의 추천 여부, canReact는 조회자가 지금 추천을 누를 수 있는지다. */
public record CommentView(String id, String sid, String parent, InteractionAuthor a, Instant date,
		String text, boolean edited, boolean deleted, boolean mine, boolean canEdit, boolean canDelete,
		boolean canReply, long replyCount, long reactionCount, boolean reacted, boolean canReact) {
}
