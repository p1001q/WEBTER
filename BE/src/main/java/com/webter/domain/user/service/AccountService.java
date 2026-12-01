package com.webter.domain.user.service;

import com.webter.domain.category.entity.Category;
import com.webter.domain.category.service.CategoryService;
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

	private final UsernameChanges usernameChanges;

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
			if (users.existsByUsernameIgnoreCase(username)) {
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
			if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("ux_users_username_ci")) {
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
		return MemberResponse.of(user, selected.stream().map(Category::getCode).toList(), usernameChanges.statusOf(userId));
	}

	/**
	 * 회원 탈퇴. 회원 행을 지우면 DB 외래키 규칙이 정책을 따른다: 등록한 서비스·좋아요·저장·동의 이력·알림은 삭제되고,
	 * 다른 서비스에 작성한 리뷰·댓글은 작성자 연결을 해제한 뒤 남긴다(정책서 2.1).
	 */
	@Transactional
	public void withdraw(UUID userId) {
		if (!users.existsById(userId)) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		passOwnershipToFirstMember(userId);
		users.deleteById(userId);
		users.flush();
	}

	/**
	 * 팀원이 남은 서비스는 지우지 않는다. 탈퇴하는 등록자 대신 가장 먼저 수락한 팀원이 등록자가 되고(정책서 4.11),
	 * 그 팀원의 팀원 관계는 등록자 자리로 바뀌어 사라진다. 팀원이 없는 서비스는 회원 삭제 연쇄로 함께 지워진다.
	 */
	private void passOwnershipToFirstMember(UUID ownerId) {
		var successions = jdbc.sql("""
				SELECT s.service_id,
				       m.user_id AS successor_id,
				       m.invitation_id
				FROM services s
				JOIN LATERAL (
				  SELECT user_id, invitation_id FROM service_members
				  WHERE service_id = s.service_id ORDER BY joined_at, user_id LIMIT 1
				) m ON TRUE
				WHERE s.owner_id = :ownerId
				""")
			.param("ownerId", ownerId)
			.query((rs, i) -> new Succession(rs.getLong("service_id"), rs.getObject("successor_id", UUID.class),
					rs.getLong("invitation_id")))
			.list();
		for (Succession s : successions) {
			jdbc.sql("DELETE FROM notifications WHERE target_invitation_id = :id").param("id", s.invitationId()).update();
			// 초대를 지우면 그 초대로 수락한 팀원 행도 함께 지워진다
			jdbc.sql("DELETE FROM service_invitations WHERE invitation_id = :id").param("id", s.invitationId()).update();
			jdbc.sql("UPDATE services SET owner_id = :successor WHERE service_id = :id")
				.param("successor", s.successorId())
				.param("id", s.serviceId())
				.update();
		}
	}

	private record Succession(long serviceId, UUID successorId, long invitationId) {
	}

}
