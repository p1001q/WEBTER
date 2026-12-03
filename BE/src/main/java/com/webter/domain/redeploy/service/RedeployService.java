package com.webter.domain.redeploy.service;

import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import com.webter.domain.redeploy.dto.RedeploySummary;
import com.webter.domain.redeploy.exception.RedeployErrorCode;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 재배포 요청(정책 Q086~097). 공개 상태의 운영 중지 서비스에 로그인 회원이 요청하며 자기·소속 팀 서비스는 제외한다. 회원 x 서비스 x
 * 운영 중지 주기마다 요청은 하나이고, 운영이 재개되기 전에는 취소할 수 있다. 제작자에게는 인원만 보여 주고 명단은 어디에도 내지
 * 않는다. 실제 외부 배포를 실행하지 않고, 서비스가 운영 중으로 돌아오면 유효한 요청이 완료되며 요청자에게 알린다.
 * 다시 운영 중지하면 새 주기가 시작되어 이전 요청은 되살아나지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RedeployService {

	private final JdbcClient jdbc;

	private final NotificationDispatcher dispatcher;

	private record Target(long id, UUID ownerId, Long teamId, boolean stopped, int cycle) {
	}

	/**
	 * 재배포를 요청한다. 서비스 행을 잠가 운영 상태 변경과 직렬화한다. 이미 활성 요청이 있으면 그대로 두고, 같은 주기에서 취소한
	 * 요청이면 다시 활성화한다. 제작자 알림은 주기마다 한 번만 저장된다(이후 요청은 인원만 늘어난다).
	 */
	@Transactional
	public RedeploySummary request(UUID me, long serviceId) {
		requireActive(me);
		Target target = lock(serviceId);
		if (target == null) {
			throw new BusinessException(RedeployErrorCode.SERVICE_NOT_FOUND);
		}
		if (!target.stopped()) {
			throw new BusinessException(RedeployErrorCode.NOT_STOPPED);
		}
		if (isMaker(target, me)) {
			throw new BusinessException(RedeployErrorCode.OWN_SERVICE);
		}
		jdbc.sql("""
				INSERT INTO redeploy_requests (service_id, user_id, stop_cycle, status) VALUES (:s, :u, :c, 'ACTIVE')
				ON CONFLICT (service_id, user_id, stop_cycle)
				DO UPDATE SET status = 'ACTIVE', updated_at = now() WHERE redeploy_requests.status = 'CANCELED'""")
			.param("s", serviceId)
			.param("u", me)
			.param("c", target.cycle())
			.update();
		notifyMakers(target);
		return summary(target, me);
	}

	/** 운영이 재개되기 전의 내 요청을 취소한다. 요청이 없어도 오류 없이 같은 상태가 된다. */
	@Transactional
	public RedeploySummary cancel(UUID me, long serviceId) {
		Target target = lock(serviceId);
		if (target == null) {
			throw new BusinessException(RedeployErrorCode.SERVICE_NOT_FOUND);
		}
		jdbc.sql("""
				UPDATE redeploy_requests SET status = 'CANCELED', updated_at = now()
				WHERE service_id = :s AND user_id = :u AND status = 'ACTIVE'""")
			.param("s", serviceId)
			.param("u", me)
			.update();
		return summary(target, me);
	}

	@Transactional(readOnly = true)
	public RedeploySummary summary(long serviceId, UUID viewer) {
		Target target = find(serviceId, false);
		if (target == null) {
			throw new BusinessException(RedeployErrorCode.SERVICE_NOT_FOUND);
		}
		return summary(target, viewer);
	}

	/**
	 * 서비스 운영이 재개될 때 호출한다(서비스 행을 잠근 트랜잭션 안에서). 유효한 요청을 완료로 바꾸고, 서비스가 지금 공개 상태일
	 * 때만 아직 접근할 수 있는 요청자에게 완료 알림을 보낸다. 같은 서비스·주기·수신자의 알림은 한 번만 저장된다.
	 */
	@Transactional
	public void complete(long serviceId) {
		Target target = find(serviceId, false, false);
		if (target == null) {
			return;
		}
		List<UUID> requesters = jdbc.sql("""
				UPDATE redeploy_requests SET status = 'COMPLETED', updated_at = now()
				WHERE service_id = :s AND status = 'ACTIVE' RETURNING user_id""")
			.param("s", serviceId)
			.query((rs, i) -> rs.getObject(1, UUID.class))
			.list();
		if (requesters.isEmpty() || !isPublic(serviceId)) {
			return;
		}
		List<UUID> eligible = requesters.stream().filter(u -> !isMaker(target, u)).toList();
		dispatcher.dispatch(Event.of(NotificationType.REDEPLOY_COMPLETED, "service:" + serviceId + ":cycle:" + target.cycle())
			.service(serviceId), eligible);
	}

	private void notifyMakers(Target target) {
		List<UUID> makers = target.teamId() == null
				? (target.ownerId() == null ? List.of() : List.of(target.ownerId()))
				: jdbc.sql("SELECT user_id FROM team_members WHERE team_id = :t AND role IN ('OWNER', 'ADMIN')")
					.param("t", target.teamId())
					.query((rs, i) -> rs.getObject(1, UUID.class))
					.list();
		Event event = Event.of(NotificationType.REDEPLOY_REQUESTED, "service:" + target.id() + ":cycle:" + target.cycle())
			.service(target.id());
		if (target.teamId() != null) {
			String name = jdbc.sql("SELECT name FROM teams WHERE team_id = :t")
				.param("t", target.teamId())
				.query(String.class)
				.optional()
				.orElse(null);
			event = event.team(target.teamId(), name);
		}
		dispatcher.dispatch(event, makers);
	}

	private RedeploySummary summary(Target target, UUID viewer) {
		if (!target.stopped()) {
			return new RedeploySummary(false, 0, false);
		}
		long count = jdbc.sql("""
				SELECT count(*) FROM redeploy_requests WHERE service_id = :s AND stop_cycle = :c AND status = 'ACTIVE'""")
			.param("s", target.id())
			.param("c", target.cycle())
			.query(Long.class)
			.single();
		boolean mine = viewer != null && jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM redeploy_requests
				               WHERE service_id = :s AND stop_cycle = :c AND user_id = :u AND status = 'ACTIVE')""")
			.param("s", target.id())
			.param("c", target.cycle())
			.param("u", viewer)
			.query(Boolean.class)
			.single();
		return new RedeploySummary(true, count, mine);
	}

	private Target lock(long serviceId) {
		return find(serviceId, true, true);
	}

	private Target find(long serviceId, boolean lock) {
		return find(serviceId, lock, true);
	}

	/** publicOnly이면 공개 상태의 서비스만 찾는다(공개가 아니면 없는 것처럼 다룬다). */
	private Target find(long serviceId, boolean lock, boolean publicOnly) {
		return jdbc.sql("""
				SELECT service_id, owner_id, team_id, availability_status, stop_cycle FROM services
				WHERE service_id = :s""" + (publicOnly ? " AND visibility_status = 'PUBLIC'" : "")
				+ (lock ? " FOR UPDATE" : ""))
			.param("s", serviceId)
			.query((rs, i) -> new Target(rs.getLong(1), rs.getObject(2, UUID.class), (Long) rs.getObject(3),
					"UNAVAILABLE".equals(rs.getString(4)), rs.getInt(5)))
			.optional()
			.orElse(null);
	}

	private boolean isPublic(long serviceId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM services WHERE service_id = :s AND visibility_status = 'PUBLIC')")
			.param("s", serviceId)
			.query(Boolean.class)
			.single();
	}

	/** 개인 서비스는 소유자, 팀 서비스는 소유 팀의 구성원 전체가 제작자다. */
	private boolean isMaker(Target target, UUID user) {
		if (target.teamId() == null) {
			return user.equals(target.ownerId());
		}
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM team_members WHERE team_id = :t AND user_id = :u)")
			.param("t", target.teamId())
			.param("u", user)
			.query(Boolean.class)
			.single();
	}

	private void requireActive(UUID me) {
		if (me == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		String status = jdbc.sql("SELECT account_status FROM users WHERE user_id = :u")
			.param("u", me)
			.query(String.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
		if ("SUSPENDED".equals(status)) {
			throw new BusinessException(RedeployErrorCode.RESTRICTED);
		}
	}

}
