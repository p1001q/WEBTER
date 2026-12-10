package com.webter.domain.community.dto;

import java.time.Instant;
import java.util.List;

/** 소통터 응답 모양. 회원별 투표 선택은 어떤 응답에도 담지 않고(본인 선택만 myChoice), 인원과 비율만 공개한다. */
public final class CommunityView {

	private CommunityView() {
	}

	/** 작성자. 운영 조치로 비공개된 프로필은 이름·사진·핸들을 가린다. */
	public record Author(String id, String handle, String nickname, String avatarUrl, boolean moderated) {
	}

	/** 목록의 포스트잇 카드 한 장. reactionCount는 To.제작자·건의는 공감 수, To.사용자는 출시 알림 신청 수. */
	public record Card(String id, String board, String title, Author author, Instant createdAt, long opinionCount,
			long serviceCount, long reactionCount, boolean viewerReacted, boolean launched, String suggestionStatus,
			boolean answered) {
	}

	public record ServiceCard(String id, String name, String tagline, String iconUrl) {
	}

	/** 첨부된 관련 서비스. 공개 상태가 아닌 서비스는 목록에 내려가지 않는다. */
	public record Attached(String attachmentId, ServiceCard service, Author attachedBy, boolean canRemove,
			Instant createdAt) {
	}

	public record Poll(boolean open, long total, Count yes, Count conditional, Count no, String myChoice) {
	}

	public record Count(long count, double percent) {
	}

	public record Launch(ServiceCard service, String message, Instant sentAt) {
	}

	public record MyOpinion(String id, String content, String visibility, ServiceCard service) {
	}

	public record Detail(String id, String board, String title, String body, List<String> images, Author author,
			Instant createdAt, Instant updatedAt, boolean viewerIsAuthor, boolean viewerReacted, long reactionCount,
			long opinionCount, boolean opinionEnabled, boolean opinionBlockedByAdmin, String surveyUrl, Poll poll,
			boolean editLocked, Launch launch, boolean launched, List<Attached> services, String suggestionStatus,
			String officialAnswer, Instant answeredAt, MyOpinion myOpinion, String visibility) {
	}

	/** 내가 쓴 의견 한 건과 그 의견이 달린 글(마이페이지 목록용). */
	public record MyOpinionItem(String id, String content, Instant createdAt, ServiceCard service, String postId,
			String postTitle, String board) {
	}

	public record Opinion(String id, String content, Author author, Instant createdAt, boolean mine,
			ServiceCard service) {
	}

	public record Reaction(boolean active, long count) {
	}

	public record LaunchTarget(String id, String name, String iconUrl) {
	}

	public record LaunchPreview(long recipientCount, boolean alreadySent) {
	}

	public record LaunchResult(long recipientCount, long delivered, Launch launch) {
	}

}
