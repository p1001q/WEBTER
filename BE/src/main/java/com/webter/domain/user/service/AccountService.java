package com.webter.domain.user.service;

import com.webter.domain.category.entity.Category;
import com.webter.domain.category.service.CategoryService;
import com.webter.domain.team.service.PublicHandles;
import com.webter.domain.upload.service.ImageVerifier;
import com.webter.domain.user.dto.MemberResponse;
import com.webter.domain.user.dto.UpdateProfileRequest;
import com.webter.domain.user.entity.User;
import com.webter.domain.user.entity.UserInterest;
import com.webter.domain.user.exception.UserErrorCode;
import com.webter.domain.user.repository.UserInterestRepository;
import com.webter.domain.user.repository.UserRepository;
import com.webter.domain.user.validation.NicknamePolicy;
import com.webter.domain.user.validation.PublicIdPolicy;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 가입을 마친 회원의 계정 설정 수정과 탈퇴 */
@Service
@RequiredArgsConstructor
public class AccountService {

	private final UserRepository users;

	private final UserInterestRepository interests;

	private final CategoryService categories;

	private final ImageVerifier images;

	private final JdbcClient jdbc;

	private final com.webter.domain.analytics.service.AnalyticsConsentService analyticsConsents;

	private final UsernameChanges usernameChanges;

	private final PublicHandles handles;

	private static final DateTimeFormatter NEXT_CHANGE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm(한국 시간)")
		.withZone(ZoneId.of("Asia/Seoul"));

	@Transactional
	public MemberResponse updateProfile(UUID userId, UpdateProfileRequest request) {
		User user = users.findLockedById(userId).orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
		if (!request.nickname().equals(user.getNickname()) && !NicknamePolicy.isValid(request.nickname())) {
			throw new BusinessException(UserErrorCode.INVALID_NICKNAME);
		}
		var links = ProfileLinks.toMap(request.links());
		String contactEmail = ContactEmails.normalize(request.contactEmail());
		List<Category> selected = categories.resolveActive(request.interests());
		// 아이디는 소문자로 저장·비교한다. 같은 값이면 바꾸지 않는 것이라 중복·변경 제한을 보지 않는다.
		String username = PublicIdPolicy.normalize(request.username());
		boolean usernameChanged = !username.equals(user.getUsername());
		if (usernameChanged) {
			var status = usernameChanges.statusOf(userId);
			if (status.remaining() == 0) {
				throw new BusinessException(UserErrorCode.USERNAME_CHANGE_LIMIT, "아이디는 14일 안에 2번까지 바꿀 수 있습니다. "
						+ NEXT_CHANGE_FORMAT.format(status.nextChangeAt()) + " 이후에 다시 바꿀 수 있습니다.");
			}
			if (handles.isTaken(username)) {
				throw new BusinessException(UserErrorCode.USERNAME_DUPLICATED);
			}
		}
		String previousUsername = user.getUsername();
		String avatarUrl = request.avatarUrl();
		if (avatarUrl != null && !avatarUrl.equals(user.getAvatarUrl())) {
			if (!avatarUrl.isEmpty()) {
				images.verify(avatarUrl);
			}
			user.updateAvatar(avatarUrl.isEmpty() ? null : avatarUrl);
		}
		user.updateProfile(username, request.nickname(), request.bio() == null ? "" : request.bio(), links,
				contactEmail);
		try {
			users.saveAndFlush(user);
		}
		catch (DataIntegrityViolationException e) {
			// 사전 확인과 저장 사이에 같은 아이디가 먼저 저장된 경우(동시 요청)
			if (PublicHandles.isDuplicateViolation(e)) {
				throw new BusinessException(UserErrorCode.USERNAME_DUPLICATED);
			}
			throw e;
		}
		if (usernameChanged) {
			usernameChanges.record(userId, previousUsername, username);
		}
		interests.deleteAll(interests.findAllWithCategoryByUserId(userId));
		interests.flush();
		short order = 1;
		for (Category category : selected) {
			interests.save(UserInterest.builder().user(user).category(category).sortOrder(order++).build());
		}
		interests.flush();
		return MemberResponse.of(user, selected.stream().map(Category::getCode).toList(), usernameChanges.statusOf(userId))
			.withAnalyticsConsent(analyticsConsents.granted(userId));
	}

	/**
	 * 회원 탈퇴. 개인 서비스·컬렉션은 삭제하고 팀 소속은 제거한다. 팀에 남기는 서비스·컬렉션(팀 소유)는 그대로 둔다.
	 * 마지막 소유자인 팀이 있으면 다른 소유자를 지정하거나 팀을 삭제하기 전에는 탈퇴할 수 없다(자동 승계 없음).
	 * 다른 서비스에 쓴 리뷰·댓글은 작성자 연결만 해제하고 남긴다(정책서 2.1).
	 */
	@Transactional
	public void withdraw(UUID userId) {
		if (!users.existsById(userId)) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		var lastOwnerTeams = jdbc.sql("""
				SELECT t.team_id, t.name FROM team_members m JOIN teams t ON t.team_id = m.team_id
				WHERE m.user_id = :id AND m.role = 'OWNER'
				  AND NOT EXISTS (SELECT 1 FROM team_members o WHERE o.team_id = m.team_id AND o.role = 'OWNER'
				                  AND o.user_id <> :id)
				ORDER BY t.team_id""")
			.param("id", userId)
			.query((rs, i) -> java.util.Map.of("id", String.valueOf(rs.getLong(1)), "name", rs.getString(2)))
			.list();
		if (!lastOwnerTeams.isEmpty()) {
			throw new BusinessException(UserErrorCode.LAST_OWNER_TEAMS, UserErrorCode.LAST_OWNER_TEAMS.getMessage(),
					java.util.Map.of("teams", lastOwnerTeams));
		}
		jdbc.sql("DELETE FROM services WHERE team_id IS NULL AND owner_id = :id").param("id", userId).update();
		// 분석 기록: 식별·연결 가능한 값은 지우고 타인 자산의 정상 성과는 비식별 집계로만 남긴다
		analyticsConsents.anonymize(userId);
		jdbc.sql("DELETE FROM analytics_events WHERE target_type = 'PROFILE' AND target_id = :t").param("t", userId.toString()).update();
		jdbc.sql("DELETE FROM analytics_daily WHERE target_type = 'PROFILE' AND target_id = :t").param("t", userId.toString()).update();
		jdbc.sql("DELETE FROM analytics_period_uv WHERE target_type = 'PROFILE' AND target_id = :t").param("t", userId.toString()).update();
		jdbc.sql("DELETE FROM collection_service_clicks WHERE actor_key = :a").param("a", "user:" + userId).update();
		users.deleteById(userId);
		users.flush();
	}

}
