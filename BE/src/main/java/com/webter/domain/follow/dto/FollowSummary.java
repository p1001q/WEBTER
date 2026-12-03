package com.webter.domain.follow.dto;

/** 팔로워 수와 내 팔로우 여부. 팀은 팔로우만 받을 수 있어 followingCount가 없다. */
public record FollowSummary(long followerCount, Long followingCount, boolean viewerFollowing) {
}
