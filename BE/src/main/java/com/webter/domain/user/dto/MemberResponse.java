package com.webter.domain.user.dto;

import com.webter.domain.user.entity.AccountStatus;
import com.webter.domain.user.entity.User;
import com.webter.domain.user.entity.UserRole;
import com.webter.domain.user.validation.PublicIdPolicy;
import com.webter.global.entity.VisibilityStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record MemberResponse(UUID id, String username, String nickname, String email, String avatarUrl, String bio,
		List<LinkResponse> links, String contactEmail, UserRole role, AccountStatus accountStatus, List<String> interests, boolean profileModerated,
		UsernameChange usernameChange, boolean analyticsConsent) {

	/** 아이디를 더 바꿀 수 있는 횟수(0~2)와, 0일 때 다음에 바꿀 수 있는 시각(아니면 null) */
	public record UsernameChange(int remaining, Instant nextChangeAt) {
	}


	// 외부 링크는 종류 이름순으로 내려 응답이 항상 같은 순서가 되게 한다
	public static MemberResponse of(User user, List<String> interestCodes, PublicIdPolicy.ChangeStatus change) {
		List<LinkResponse> links = user.getProfileLinks()
			.entrySet()
			.stream()
			.sorted(java.util.Map.Entry.comparingByKey())
			.map(entry -> new LinkResponse(entry.getKey(), entry.getValue()))
			.toList();
		return new MemberResponse(user.getId(), user.getUsername(), user.getNickname(), user.getEmail(),
				user.getAvatarUrl(), user.getBio() == null ? "" : user.getBio(), links, user.getContactEmail(), user.getRole(), user.getAccountStatus(),
				interestCodes, user.getVisibilityStatus() != VisibilityStatus.PUBLIC,
				new UsernameChange(change.remaining(), change.nextChangeAt()), false);
	}

	/** 자체 상세 분석(선택) 동의 여부를 채운 사본 */
	public MemberResponse withAnalyticsConsent(boolean granted) {
		return new MemberResponse(id, username, nickname, email, avatarUrl, bio, links, contactEmail, role, accountStatus,
				interests, profileModerated, usernameChange, granted);
	}

}
