package com.webter.domain.quality.service;

import com.webter.domain.analytics.service.AnalyticsTargets;
import com.webter.domain.analytics.service.AnalyticsTargets.Type;
import com.webter.domain.quality.dto.QualityDtos.Details;
import com.webter.domain.quality.dto.QualityDtos.Overview;
import com.webter.domain.quality.dto.QualityDtos.Report;
import com.webter.domain.quality.dto.QualityDtos.Scores;
import com.webter.domain.quality.exception.QualityErrorCode;
import com.webter.domain.quality.service.PageSpeedClient.MeasureException;
import com.webter.domain.quality.service.PageSpeedClient.Measurement;
import com.webter.domain.webservice.service.ServiceUrlPolicy;
import com.webter.domain.webservice.service.UrlSecurityChecks;
import com.webter.global.exception.BusinessException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * 서비스 배포 URL 품질 진단(PageSpeed Insights). 서비스 제작자(팀 서비스면 팀원)만 쓴다.
 * - 같은 서비스·URL·기기의 성공 결과는 24시간 재사용하고 force로만 다시 측정한다(재사용은 한도·외부 호출을 쓰지 않는다).
 * - 측정 사이에는 최소 간격을 두고, 서비스당 하루 성공 횟수와 시스템 하루 호출 수를 제한한다.
 * - 실패는 기록하되 점수를 비워 두고(0점·성공으로 보이지 않는다) 성공 한도를 쓰지 않는다. 같은 서비스·기기의 동시 측정은 막는다.
 */
@Service
@RequiredArgsConstructor
public class QualityReportService {

	static final Duration REUSE = Duration.ofHours(24);
	static final Duration COOLDOWN = Duration.ofSeconds(60);
	static final int SERVICE_DAILY_SUCCESS = 6;
	static final int SYSTEM_DAILY_CALLS = 150;

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final JdbcClient jdbc;
	private final AnalyticsTargets targets;
	private final PageSpeedClient pageSpeed;
	private final UrlSecurityChecks urlSecurity;

	private final Set<String> running = ConcurrentHashMap.newKeySet();

	public Overview overview(long serviceId, UUID viewer, String device) {
		String url = serviceUrl(serviceId, viewer);
		Optional<Report> latest = latest(serviceId, viewer, device, url, false);
		Optional<Report> lastSuccess = latest(serviceId, viewer, device, url, true);
		Instant next = latest.map(r -> r.measuredAt().plus(COOLDOWN)).filter(t -> t.isAfter(Instant.now())).orElse(null);
		return new Overview(pageSpeed.available(), url, latest.orElse(null), lastSuccess.orElse(null), next,
				Math.max(0, SERVICE_DAILY_SUCCESS - successesToday(serviceId, viewer)));
	}

	public Report measure(long serviceId, UUID viewer, String device, boolean force) {
		return run(serviceId, viewer, serviceUrl(serviceId, viewer), device, force);
	}

	/** 서비스 등록 전 Launch Check. 아직 서비스가 없는 주소를 회원이 직접 측정한다(회원·주소·기기별로 24시간 재사용). */
	public Report check(UUID viewer, String rawUrl, String device, boolean force) {
		return run(null, viewer, ServiceUrlPolicy.validateServiceUrl(rawUrl), device, force);
	}

	private Report run(Long serviceId, UUID viewer, String url, String device, boolean force) {
		if (!pageSpeed.available()) {
			throw new BusinessException(QualityErrorCode.NOT_CONFIGURED);
		}
		if (!force) {
			Optional<Report> fresh = latest(serviceId, viewer, device, url, true)
				.filter(r -> r.measuredAt().isAfter(Instant.now().minus(REUSE)));
			if (fresh.isPresent()) {
				return fresh.get().asCached();
			}
		}
		Optional<Report> last = latest(serviceId, viewer, device, url, false);
		if (last.isPresent() && last.get().measuredAt().isAfter(Instant.now().minus(COOLDOWN))) {
			throw new BusinessException(QualityErrorCode.TOO_SOON);
		}
		if (successesToday(serviceId, viewer) >= SERVICE_DAILY_SUCCESS) {
			throw new BusinessException(QualityErrorCode.SERVICE_LIMIT);
		}
		if (callsToday() >= SYSTEM_DAILY_CALLS) {
			throw new BusinessException(QualityErrorCode.SYSTEM_LIMIT);
		}
		String key = (serviceId == null ? "u" + viewer : "s" + serviceId) + ":" + device;
		if (!running.add(key)) {
			throw new BusinessException(QualityErrorCode.IN_PROGRESS);
		}
		try {
			// 등록 때와 같은 접속·유해성 검사를 통과한 주소만 측정한다
			urlSecurity.requireChecked(url);
			Measurement m;
			try {
				m = pageSpeed.run(url, device);
			}
			catch (MeasureException ex) {
				save(serviceId, viewer, url, device, null, ex.getMessage());
				throw new BusinessException(failureCode(ex.getMessage()));
			}
			return save(serviceId, viewer, url, device, m, null);
		}
		finally {
			running.remove(key);
		}
	}

	/** 측정 실패 사유를 사용자가 할 수 있는 조치가 보이는 오류로 바꾼다. */
	private static QualityErrorCode failureCode(String reason) {
		if (reason == null) {
			return QualityErrorCode.MEASURE_FAILED;
		}
		if (reason.equals("PSI_RUNTIME_ERROR") || reason.equals("PSI_NO_SCORES") || reason.equals("PSI_HTTP_400")
				|| reason.equals("PSI_HTTP_404")) {
			return QualityErrorCode.MEASURE_UNREACHABLE;
		}
		if (reason.equals("PSI_HTTP_429") || reason.startsWith("PSI_HTTP_5") || reason.equals("PSI_CONNECTION")) {
			return QualityErrorCode.MEASURE_BUSY;
		}
		return QualityErrorCode.MEASURE_FAILED;
	}

	private String serviceUrl(long serviceId, UUID viewer) {
		Optional<String> url = jdbc.sql("SELECT service_url FROM services WHERE service_id = :id")
			.param("id", serviceId)
			.query(String.class)
			.optional();
		if (url.isEmpty()) {
			throw new BusinessException(QualityErrorCode.NOT_FOUND);
		}
		if (!targets.isMaker(Type.SERVICE, Long.toString(serviceId), viewer)) {
			throw new BusinessException(QualityErrorCode.NOT_MAKER);
		}
		return ServiceUrlPolicy.validateServiceUrl(url.get());
	}

	private Report save(Long serviceId, UUID viewer, String url, String device, Measurement m, String failure) {
		long id = jdbc.sql("""
				INSERT INTO service_quality_reports (service_id, requested_by, url, device, status, failure_code,
				  performance_score, accessibility_score, best_practices_score, seo_score, details)
				VALUES (:s, :u, :url, :d, :status, :fail, :p, :a, :b, :seo, CAST(:details AS jsonb))
				RETURNING report_id""")
			.param("s", serviceId)
			.param("u", viewer)
			.param("url", url)
			.param("d", device)
			.param("status", m == null ? "FAILED" : "SUCCESS")
			.param("fail", failure)
			.param("p", m == null ? null : m.scores().performance())
			.param("a", m == null ? null : m.scores().accessibility())
			.param("b", m == null ? null : m.scores().bestPractices())
			.param("seo", m == null ? null : m.scores().seo())
			.param("details", m == null ? null : JSON.writeValueAsString(m.details()))
			.query(Long.class)
			.single();
		return byId(id);
	}

	private Report byId(long id) {
		return jdbc.sql("SELECT * FROM service_quality_reports WHERE report_id = :id")
			.param("id", id)
			.query(this::map)
			.single();
	}

	private Optional<Report> latest(Long serviceId, UUID viewer, String device, String url, boolean successOnly) {
		return jdbc.sql("SELECT * FROM service_quality_reports WHERE " + scope(serviceId)
				+ " AND device = :d AND url = :url" + (successOnly ? " AND status = 'SUCCESS'" : "")
				+ " ORDER BY measured_at DESC, report_id DESC LIMIT 1")
			.param("s", serviceId)
			.param("u", viewer)
			.param("d", device)
			.param("url", url)
			.query(this::map)
			.optional();
	}

	private int successesToday(Long serviceId, UUID viewer) {
		return jdbc.sql("SELECT count(*) FROM service_quality_reports WHERE " + scope(serviceId)
				+ " AND status = 'SUCCESS' AND measured_at >= now() - interval '24 hours'")
			.param("s", serviceId)
			.param("u", viewer)
			.query(Integer.class)
			.single();
	}

	/** 서비스가 있으면 서비스 기준, 없으면(등록 전 Launch Check) 요청한 회원 기준으로 센다. */
	private static String scope(Long serviceId) {
		return serviceId == null ? "(service_id IS NULL AND requested_by = :u)" : "service_id = :s";
	}

	private int callsToday() {
		return jdbc.sql("SELECT count(*) FROM service_quality_reports WHERE measured_at >= now() - interval '24 hours'")
			.query(Integer.class)
			.single();
	}

	private Report map(ResultSet rs, int row) throws SQLException {
		boolean ok = "SUCCESS".equals(rs.getString("status"));
		Scores scores = ok ? new Scores(nullable(rs, "performance_score"), nullable(rs, "accessibility_score"),
				nullable(rs, "best_practices_score"), nullable(rs, "seo_score")) : null;
		Details details = ok ? JSON.readValue(rs.getString("details"), Details.class) : null;
		return new Report(rs.getLong("report_id"), rs.getString("url"), rs.getString("device"), rs.getString("status"),
				rs.getString("failure_code"), scores, details,
				rs.getObject("measured_at", OffsetDateTime.class).toInstant(), false);
	}

	private static Integer nullable(ResultSet rs, String column) throws SQLException {
		int v = rs.getInt(column);
		return rs.wasNull() ? null : v;
	}

}
