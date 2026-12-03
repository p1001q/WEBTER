package com.webter.domain.team.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 팀에 가입해 새로 금지되는 기존 반응을 정리한다(정책 4.8). 자기 팀 서비스의 좋아요·저장·평가값과 자기 팀 컬렉션 좋아요를
 * 지우고, 리뷰 본문은 유지한다. 평가를 지운 리뷰는 제작자 리뷰로 바꾸고(추천 시각 제거) 익명 표시를 풀어 제작자 표시와 집계가
 * 어긋나지 않게 한다. 지운 반응은 탈퇴·역할 변경 뒤에도 자동 복원하지 않는다. 같은 트랜잭션에서 호출한다.
 */
@Component
@RequiredArgsConstructor
public class TeamReactionCleanup {

	private final JdbcClient jdbc;

	public void apply(long teamId, UUID userId) {
		jdbc.sql("""
				DELETE FROM service_reactions
				WHERE user_id = :u AND service_id IN (SELECT service_id FROM services WHERE team_id = :t)""")
			.param("u", userId)
			.param("t", teamId)
			.update();
		jdbc.sql("""
				UPDATE reviews SET rating = 'NONE', recommended_at = NULL, is_creator_review = TRUE, is_anonymous = FALSE,
				                   updated_at = now()
				WHERE author_id = :u AND author_kind = 'MEMBER'
				  AND service_id IN (SELECT service_id FROM services WHERE team_id = :t)
				  AND (rating <> 'NONE' OR is_creator_review = FALSE OR is_anonymous)""")
			.param("u", userId)
			.param("t", teamId)
			.update();
		// 팔로우한 팀에 가입하면 팔로우 관계를 제거하고(탈퇴해도 자동 복원하지 않는다), 이 팀 서비스에 걸어 둔 재배포 요청을 취소한다
		jdbc.sql("DELETE FROM user_follows WHERE follower_id = :u AND target_team_id = :t")
			.param("u", userId)
			.param("t", teamId)
			.update();
		jdbc.sql("""
				UPDATE redeploy_requests SET status = 'CANCELED', updated_at = now()
				WHERE user_id = :u AND status = 'ACTIVE'
				  AND service_id IN (SELECT service_id FROM services WHERE team_id = :t)""")
			.param("u", userId)
			.param("t", teamId)
			.update();
		jdbc.sql("""
				DELETE FROM collection_likes
				WHERE user_id = :u AND collection_id IN (SELECT collection_id FROM collections WHERE owner_team_id = :t)""")
			.param("u", userId)
			.param("t", teamId)
			.update();
		collectionSaves(teamId, userId);
	}

	/**
	 * 소유자·관리자가 된 회원의 자기 팀 컬렉션 저장을 지운다(일반 팀원의 저장은 재방문 편의로 허용). 지운 저장은 이후 역할이
	 * 바뀌어도 자동 복원하지 않는다.
	 */
	public void collectionSaves(long teamId, UUID userId) {
		jdbc.sql("""
				DELETE FROM collection_saves
				WHERE user_id = :u AND collection_id IN (SELECT collection_id FROM collections WHERE owner_team_id = :t)
				  AND EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = :t AND m.user_id = :u AND m.role IN ('OWNER', 'ADMIN'))""")
			.param("u", userId)
			.param("t", teamId)
			.update();
	}

}
