package com.webter.domain.stats.service;

import com.webter.domain.analytics.service.OfficialEventContextService;
import com.webter.domain.reaction.service.ServiceInteractionAccess;
import com.webter.domain.stats.entity.EventType;
import com.webter.domain.stats.entity.ServiceEvent;
import com.webter.domain.stats.repository.LaunchWindowRepository;
import com.webter.domain.stats.repository.LaunchWindowRepository.Key;
import com.webter.domain.stats.repository.ServiceCountBlockRepository;
import com.webter.domain.stats.repository.ServiceEventRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ServiceEventService {

	private final ServiceInteractionAccess access;
	private final ClientIpHmac ipHmac;
	private final ServiceEventRepository events;
	private final ServiceCountBlockRepository blocks;
	private final LaunchWindowRepository windows;
	private final OfficialEventContextService contexts;

	/**
	 * 공식 이벤트를 기록한다. 기록은 분석 동의와 무관하게 항상 남고, context가 있으면 선택 동의가 확인된 경우에만
	 * 분석 세션·이용 위치를 따로 연결한다. 돌려주는 값은 연결 상태(none, ok 또는 거부 사유)다.
	 */
	@Transactional
	public String record(long serviceId, UUID viewerId, EventType type, String remoteAddress,
			OfficialEventContextService.Context context) {
		var member = viewerId == null ? null : access.writeAllowingSuspended(serviceId, viewerId);
		var service = member == null ? access.lockPublic(serviceId) : member.service();
		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		String ipKey = ipHmac.hash(remoteAddress);
		String ipActor = "ip:" + ipKey;
		String actorKey = viewerId == null ? ipActor : "user:" + viewerId;
		String reason = null;
		if (member != null && member.maker()) {
			reason = "SELF";
		}
		else if (type == EventType.LAUNCH) {
			// 회원과 IP는 별도 주체다. 한쪽이 제한 중이어도 다른 쪽의 기준 도달은 따로 판단한다.
			boolean actorBlocked = viewerId != null && blocked(serviceId, Key.ACTOR, actorKey, actorKey, now);
			boolean ipBlocked = blocked(serviceId, Key.IP, ipKey, ipActor, now);
			if (actorBlocked || ipBlocked) {
				reason = "LAUNCH_RATE_LIMIT";
			}
		}
		var saved = events.save(ServiceEvent.record(service, member == null ? null : member.member(), actorKey, ipKey, type,
				now, reason));
		// 집계에서 제외된 건(본인·제한)은 분석에도 넣지 않는다
		return reason == null ? contexts.attach(saved.getId(), serviceId, type, viewerId, now, context) : "none";
	}

	@Transactional
	public void record(long serviceId, UUID viewerId, EventType type, String remoteAddress) {
		record(serviceId, viewerId, type, remoteAddress, null);
	}

	private boolean blocked(long serviceId, Key key, String value, String blockKey, Instant now) {
		if (blocks.isBlocked(serviceId, blockKey, now)) {
			return true;
		}
		if (!windows.reachesLimit(serviceId, key, value, now)) {
			return false;
		}
		windows.block(serviceId, blockKey, now);
		return true;
	}

}
