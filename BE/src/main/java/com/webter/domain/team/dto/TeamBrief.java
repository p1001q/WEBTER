package com.webter.domain.team.dto;

/**
 * 서비스·컬렉션의 제작자로 표시하는 팀. 제재된 팀(moderated)은 이름·공개 아이디·이미지를 가려서 "비공개된 팀"으로 보인다.
 */
public record TeamBrief(String id, String publicId, String name, String avatarUrl, boolean moderated) {

	public static final String HIDDEN_NAME = "비공개된 팀";

	public static TeamBrief of(long id, String publicId, String name, String avatarUrl, String visibilityStatus) {
		boolean moderated = !"PUBLIC".equals(visibilityStatus);
		return moderated ? new TeamBrief(String.valueOf(id), null, HIDDEN_NAME, null, true)
				: new TeamBrief(String.valueOf(id), publicId, name, avatarUrl, false);
	}

}
