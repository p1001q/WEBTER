package com.webter.domain.admin.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 운영진 화면용 조회 모델. 필요한 정보만 담고 비공개 행동 정보·개인 저장 폴더는 담지 않는다. */
public final class AdminView {

	private AdminView() {
	}

	// ---- 대시보드 ----

	public record Totals(long members, long services, long teams, long collections, long communityPosts) {
	}

	public record Pending(long openReportTargets, long openReports, long temporarilyHidden, long unansweredInquiries,
			long newSuggestions) {
	}

	public record TrendPoint(String date, long newMembers, long newServices) {
	}

	public record Dashboard(String range, Totals totals, Pending pending, List<TrendPoint> trend) {
	}

	// ---- 회원 ----

	public record MemberRow(UUID id, String username, String nickname, String role, String accountStatus,
			String restrictionReason, Instant createdAt, long serviceCount, long openReports) {
	}

	public record TeamRef(long id, String publicId, String name, String role) {
	}

	public record AssetRef(String id, String name, String visibility, String availability) {
	}

	public record SanctionRecord(String type, String reason, Instant createdAt) {
	}

	public record MemberDetail(UUID id, String username, String nickname, String bio, String role, String accountStatus,
			String restrictionReason, String visibility, String maskedEmail, Instant createdAt, List<TeamRef> teams,
			List<AssetRef> services, List<AssetRef> collections, long communityPosts, long openReports,
			long totalReports, List<SanctionRecord> sanctions) {
	}

	// ---- 서비스·팀·모음터 ----

	public record Owner(String kind, String id, String name) {
	}

	public record ServiceRow(long id, String name, Owner owner, List<String> categories, String visibility,
			String hiddenReason, String availability, String unavailableReason, Instant createdAt, long openReports,
			long totalReports) {
	}

	public record TeamRow(long id, String publicId, String name, String visibility, String hiddenReason,
			long memberCount, long serviceCount, long collectionCount, Instant createdAt, long openReports) {
	}

	public record TeamMember(UUID id, String username, String nickname, String role) {
	}

	public record TeamDetail(TeamRow team, List<TeamMember> members, List<AssetRef> services,
			List<AssetRef> collections) {
	}

	public record CollectionRow(long id, String title, Owner owner, String visibility, String moderationStatus,
			String hiddenReason, long itemCount, Instant createdAt, long openReports) {
	}

	public record CollectionDetail(CollectionRow collection, List<AssetRef> services) {
	}

	// ---- 카테고리·태그 ----

	public record CategoryCount(long id, String code, String name, boolean active, long services, long publicServices) {
	}

	public record TagCount(long id, String name, long services, long publicServices) {
	}

	public record Taxonomy(List<CategoryCount> categories, long totalServices) {
	}

	// ---- 소통터 ----

	public record PostRow(long id, String board, String title, UUID authorId, String authorNickname, String visibility,
			boolean opinionEnabled, boolean opinionForceDisabled, String suggestionStatus, boolean answered,
			long opinionCount, long openReports, Instant createdAt) {
	}

	public record OpinionRow(long id, UUID authorId, String authorNickname, String content, String visibility,
			String hiddenReason, Instant createdAt) {
	}

	public record VoteTally(long yes, long conditional, long no, long total) {
	}

	public record LaunchResult(long postId, String postTitle, Long serviceId, String message, int recipientCount,
			long subscribers, Instant sentAt, String sentByNickname) {
	}

	/** 개발자 게시판 글의 투표 집계와 출시 알림 발송 결과. 개인별 선택·신청자 목록은 담지 않는다. */
	public record PostInsights(long postId, String board, VoteTally votes, boolean pollClosed, long subscribers,
			LaunchResult launch) {
	}

	public record CommunitySettings(boolean opinionsDisabled) {
	}

}
