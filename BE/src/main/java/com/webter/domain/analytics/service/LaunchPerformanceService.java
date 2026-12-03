package com.webter.domain.analytics.service;

import com.webter.domain.analytics.service.CreatorDashboardService.Period;
import com.webter.domain.analytics.service.CreatorDashboardService.Snapshot;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 소통터 수요조사와 출시 이후 성과 비교(Q365~367). 대상은 내가 출시 알림을 보낸 글에 연결한 서비스다.
 * 출시 전 값은 알림을 보낸 시점에 보존한 집계 스냅샷만 쓰며, 스냅샷이 없는 과거 발송은 현재 집계로 만들지 않고 NOT_RECORDED로 표시한다.
 * 출시 후 값은 WEBTER 안에서 측정한 기존 유효 지표(공식 조회·이용하기 클릭, 동의 기반 순방문자, 신규 저장·리뷰)이며 발송 다음 날부터 N일이다.
 * 알림 발송 시각은 WEBTER에 기록된 시각이며 외부 서비스의 실제 배포 시각이 아니다. 투표자 개인과 실제 이용을 연결하거나 외부 서비스 이용을 추적하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class LaunchPerformanceService {

	public static final List<Integer> WINDOWS = List.of(7, 14, 30);
	static final int MAX_LAUNCHES = 20;

	/** 출시 당시(알림 발송 시점) 집계. state: RECORDED 또는 NOT_RECORDED(스냅샷 이전의 발송 기록, 복원 불가). */
	public record Before(String state, Instant capturedAt, Long voters, Long yes, Long conditional, Long no, Double yesRate,
			Double conditionalRate, Double noRate, Long subscribers, Long opinions, int notifiedRecipients) {
	}

	/** state: READY, NOT_STARTED(집계 구간이 아직 시작 전), SERVICE_REMOVED(연결 서비스 삭제), TEAM_SERVICE_HELD(팀 소유 서비스 상세 분석 보류). */
	public record Row(long postId, String postTitle, Long serviceId, String serviceName, Instant sentAt, LocalDate sentDate,
			String state, Before before, Period afterPeriod, boolean afterComplete, Snapshot after) {
	}

	public record Result(int windowDays, List<Row> launches) {
	}

	private final JdbcClient jdbc;
	private final CreatorDashboardService dashboards;

	@Transactional(readOnly = true)
	public Result list(UUID viewer, Integer days) {
		if (viewer == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		int window = days == null ? 30 : days;
		if (!WINDOWS.contains(window)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		LocalDate today = LocalDate.now(AnalyticsJobs.KST);
		record Raw(long postId, String title, Long serviceId, String serviceName, Instant sentAt, int recipients, boolean personal,
				Instant capturedAt, long[] counts) {
		}
		List<Raw> raws = jdbc.sql("""
				SELECT l.post_id, p.title, l.service_id, s.name, l.created_at, l.recipient_count,
				       (s.owner_id = :u AND s.team_id IS NULL),
				       n.captured_at, n.voter_count, n.yes_count, n.conditional_count, n.no_count, n.subscriber_count, n.opinion_count
				FROM community_launches l
				JOIN community_posts p ON p.post_id = l.post_id
				LEFT JOIN services s ON s.service_id = l.service_id
				LEFT JOIN community_launch_snapshots n ON n.post_id = l.post_id
				WHERE l.sent_by = :u AND p.author_id = :u
				ORDER BY l.created_at DESC, l.post_id DESC LIMIT :n""")
			.param("u", viewer)
			.param("n", MAX_LAUNCHES)
			.query((rs, i) -> {
				Long sid = rs.getObject(3, Long.class);
				boolean recorded = rs.getTimestamp(8) != null;
				long[] counts = recorded
						? new long[] { rs.getLong(9), rs.getLong(10), rs.getLong(11), rs.getLong(12), rs.getLong(13), rs.getLong(14) }
						: null;
				return new Raw(rs.getLong(1), rs.getString(2), sid, rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getInt(6),
						rs.getBoolean(7), recorded ? rs.getTimestamp(8).toInstant() : null, counts);
			})
			.list();
		List<Row> out = new java.util.ArrayList<>();
		for (Raw r : raws) {
			LocalDate sent = r.sentAt().atZone(AnalyticsJobs.KST).toLocalDate();
			Before before = r.counts() == null
					? new Before("NOT_RECORDED", null, null, null, null, null, null, null, null, null, null, r.recipients())
					: new Before("RECORDED", r.capturedAt(), r.counts()[0], r.counts()[1], r.counts()[2], r.counts()[3],
							rate(r.counts()[1], r.counts()[0]), rate(r.counts()[2], r.counts()[0]), rate(r.counts()[3], r.counts()[0]),
							r.counts()[4], r.counts()[5], r.recipients());
			LocalDate from = sent.plusDays(1);
			LocalDate end = sent.plusDays(window);
			Period period = new Period(from, end.isAfter(today) ? today : end, window);
			String state = r.serviceId() == null ? "SERVICE_REMOVED" : !r.personal() ? "TEAM_SERVICE_HELD"
					: from.isAfter(today) ? "NOT_STARTED" : "READY";
			Snapshot after = null;
			if ("READY".equals(state)) {
				after = dashboards.snapshot(List.of(r.serviceId()), from, period.to());
				period = new Period(from, period.to(), (int) (period.to().toEpochDay() - from.toEpochDay()) + 1);
			}
			out.add(new Row(r.postId(), r.title(), r.serviceId(), r.serviceName(), r.sentAt(), sent, state, before, period,
					end.isBefore(today), after));
		}
		return new Result(window, out);
	}

	private static Double rate(long n, long d) {
		return d == 0 ? null : (double) n / d;
	}

}
