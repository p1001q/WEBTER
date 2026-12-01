package com.webter.domain.user.dto;

import com.webter.domain.user.entity.User;
import com.webter.global.entity.VisibilityStatus;
import java.util.List;
import java.util.UUID;

/** 제작자 프로필(공개 정보). 로그인 이메일 등 비공개 항목은 담지 않고, 회원이 공개용으로 입력한 연락 이메일만 담는다. 비공개 처리된 프로필은 닉네임·사진·소개·연락 이메일을 가린다. 집계는 공개된 서비스 기준이다. */
public record UserProfileResponse(UUID id, String username, String nickname, String avatarUrl, String bio,
		List<LinkResponse> links, String contactEmail, long serviceCount, long receivedLikes, boolean moderated) {

	// 외부 링크는 종류 이름순으로 내려 응답이 항상 같은 순서가 되게 한다(MemberResponse와 같은 규칙)
	public static UserProfileResponse of(User user, long serviceCount, long receivedLikes) {
		List<LinkResponse> links = user.getProfileLinks()
			.entrySet()
			.stream()
			.sorted(java.util.Map.Entry.comparingByKey())
			.map(entry -> new LinkResponse(entry.getKey(), entry.getValue()))
			.toList();
		boolean moderated = user.getVisibilityStatus() != VisibilityStatus.PUBLIC;
		return new UserProfileResponse(user.getId(), user.getUsername(), user.getPublicNickname(),
				moderated ? null : user.getAvatarUrl(),
				moderated || user.getBio() == null ? "" : user.getBio(), links,
				moderated ? null : user.getContactEmail(), serviceCount, receivedLikes, moderated);
	}

}
