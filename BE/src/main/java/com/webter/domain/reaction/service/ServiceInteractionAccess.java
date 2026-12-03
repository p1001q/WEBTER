package com.webter.domain.reaction.service;

import com.webter.domain.user.entity.AccountStatus;
import com.webter.domain.user.entity.User;
import com.webter.domain.webservice.entity.WebService;
import com.webter.global.entity.VisibilityStatus;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.security.SessionPrincipal;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ServiceInteractionAccess {

	private final EntityManager em;

	public WebService read(long serviceId) {
		return requirePublic(em.find(WebService.class, serviceId));
	}

	// 같은 서비스의 쓰기를 직렬화한다. 중복 확인, 제한 판정, 댓글 구조 변경은 이 잠금을 잡고 실행한다.
	public WriteAccess write(long serviceId, UUID viewerId) {
		if (viewerId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		WebService service = lockPublic(serviceId);
		User member = em.find(User.class, viewerId);
		if (member == null || member.getOnboardingCompletedAt() == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		if (member.getAccountStatus() == AccountStatus.SUSPENDED) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		return new WriteAccess(service, member, isMaker(service, viewerId));
	}

	/** 이용 제한 계정도 허용하는 동작(조회·이용하기 집계, 반응)용. 정지 여부만 검사하지 않고 나머지는 write와 같다. */
	public WriteAccess writeAllowingSuspended(long serviceId, UUID viewerId) {
		if (viewerId == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		WebService service = lockPublic(serviceId);
		User member = em.find(User.class, viewerId);
		if (member == null || member.getOnboardingCompletedAt() == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		return new WriteAccess(service, member, isMaker(service, viewerId));
	}

	public WebService lockPublic(long serviceId) {
		return requirePublic(em.find(WebService.class, serviceId, LockModeType.PESSIMISTIC_WRITE));
	}

	public boolean canWrite(UUID viewerId) {
		User viewer = viewerId == null ? null : em.find(User.class, viewerId);
		return viewer != null && viewer.getOnboardingCompletedAt() != null
			&& viewer.getAccountStatus() != AccountStatus.SUSPENDED;
	}

	/** 개인 서비스는 소유자, 팀 서비스는 소유 팀의 구성원(역할 불문)이 제작자다. */
	public boolean isMaker(WebService service, UUID viewerId) {
		if (viewerId == null) {
			return false;
		}
		if (service.getTeamId() == null) {
			return service.getOwner() != null && viewerId.equals(service.getOwner().getId());
		}
		return Boolean.TRUE.equals(em.createNativeQuery("""
				select exists(select 1 from team_members where team_id = :teamId and user_id = :userId)
				""").setParameter("teamId", service.getTeamId()).setParameter("userId", viewerId).getSingleResult());
	}

	public static UUID viewerId(SessionPrincipal.Member member) {
		return member == null ? null : member.userId();
	}

	private static WebService requirePublic(WebService service) {
		if (service == null || service.getVisibilityStatus() != VisibilityStatus.PUBLIC) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		return service;
	}

	public record WriteAccess(WebService service, User member, boolean maker) {
	}

}
