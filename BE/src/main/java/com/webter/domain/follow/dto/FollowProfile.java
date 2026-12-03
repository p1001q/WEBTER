package com.webter.domain.follow.dto;

/**
 * 팔로워·팔로잉 목록의 한 사람 또는 팀. kind는 USER·TEAM이고, handle은 회원이면 사용자 이름, 팀이면 공개 아이디다.
 * 운영 조치로 비공개된 프로필은 이름·사진·핸들을 가린다.
 */
public record FollowProfile(String kind, String id, String handle, String name, String avatarUrl, boolean moderated) {
}
