package com.webter.domain.wallet.service;

import com.webter.domain.analytics.service.CreatorReportService.Report;
import com.webter.domain.wallet.exception.WalletErrorCode;
import com.webter.global.exception.BusinessException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 분석·리포트 권한. 일반 회원과 테스트 모드가 아닌 계정은 기존처럼 제한이 없다(무료).
 * 승인된 테스트 계정이 테스트 모드를 켠 동안만 분석 조회는 활성 기간권, 리포트 생성은 활성 기간권(하루 새 리포트 10개) 또는 리포트 1회권을 요구한다.
 * 같은 대상·기간의 생성본은 24시간 동안 같은 형식을 다시 받을 때 추가 차감이나 재집계를 하지 않고, 다른 형식은 차감 없이 같은 생성본에 붙인다. 생성이 실패하면 차감을 되돌린다(미차감).
 */
@Service
@RequiredArgsConstructor
public class ReportAccess {

	private static final long STALE_PENDING_SECONDS = 120;

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final TestAccounts testAccounts;

	private final PassService passes;

	/** 대시보드·비교 등 분석 조회. 테스트 모드에서만 활성 기간권을 요구한다. */
	public void requireAnalysis(UUID userId) {
		if (testAccounts.testMode(userId) && !passes.hasActivePass(userId)) {
			throw new BusinessException(WalletErrorCode.PASS_REQUIRED);
		}
	}

	/**
	 * 리포트 생성·다운로드. 테스트 모드가 아니면 build를 그대로 부른다. 테스트 모드면 24시간 생성본을 재사용하거나 권한을 확인해 새로 만든다.
	 * build는 형식(pdf·csv)을 받아 리포트를 만든다.
	 */
	public Report report(UUID userId, String genKey, String format, Function<String, Report> build) {
		if (!testAccounts.testMode(userId)) {
			return build.apply(format);
		}
		String fmt = format == null ? "" : format.toLowerCase();
		if (!fmt.equals("pdf") && !fmt.equals("csv")) {
			return build.apply(format);
		}
		Optional<Report> cached = cached(userId, genKey, fmt);
		if (cached.isPresent()) {
			return cached.get();
		}
		// 같은 생성본(24시간 안)의 다른 형식은 차감 없이 만들어 같은 생성본에 붙인다
		Long existing = readyGeneration(userId, genKey);
		if (existing != null) {
			Report extra = build.apply(fmt);
			store(existing, fmt, extra);
			return extra;
		}
		long generation;
		try {
			generation = reserve(userId, genKey);
		}
		catch (BusinessException e) {
			if (e.getErrorCode() == WalletErrorCode.REPORT_IN_PROGRESS) {
				// 같은 생성본이 방금 끝났다면 그것을 돌려준다
				var done = cached(userId, genKey, fmt);
				if (done.isPresent()) {
					return done.get();
				}
			}
			throw e;
		}
		try {
			// 기존 리포트 생성 한도(회원당 간격·횟수)를 지키도록 요청한 형식만 만든다
			Report made = build.apply(fmt);
			tx.executeWithoutResult(s -> {
				store(generation, fmt, made);
				jdbc.sql("UPDATE report_generations SET status = 'READY' WHERE generation_id = :g").param("g", generation).update();
			});
			return made;
		}
		catch (RuntimeException e) {
			release(generation);
			throw e;
		}
	}

	private Long readyGeneration(UUID userId, String genKey) {
		return jdbc.sql("SELECT generation_id FROM report_generations WHERE user_id = :u AND gen_key = :k AND status = 'READY' AND expires_at > now()")
			.param("u", userId)
			.param("k", genKey)
			.query(Long.class)
			.optional()
			.orElse(null);
	}

	private Optional<Report> cached(UUID userId, String genKey, String fmt) {
		return jdbc.sql("""
				SELECT f.content, f.filename, f.content_type FROM report_generations g
				JOIN report_generation_files f ON f.generation_id = g.generation_id AND f.format = :f
				WHERE g.user_id = :u AND g.gen_key = :k AND g.status = 'READY' AND g.expires_at > now()""")
			.param("u", userId)
			.param("k", genKey)
			.param("f", fmt)
			.query((rs, i) -> new Report(rs.getBytes(1), rs.getString(2), rs.getString(3)))
			.optional();
	}

	private void store(long generation, String fmt, Report r) {
		jdbc.sql("INSERT INTO report_generation_files (generation_id, format, filename, content_type, content) VALUES (:g, :f, :n, :t, :c)")
			.param("g", generation)
			.param("f", fmt)
			.param("n", r.filename())
			.param("t", r.contentType())
			.param("c", r.bytes())
			.update();
	}

	private long reserve(UUID userId, String genKey) {
		Long id = tx.execute(s -> {
			// 같은 회원의 예약은 한 줄로 세운다(동시 요청의 한도·1회권 이중 사용 방지)
			jdbc.sql("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(:k))) t").param("k", "report:" + userId).query(Integer.class).single();
			jdbc.sql("""
					DELETE FROM report_generations WHERE user_id = :u AND (expires_at <= now()
					   OR (status = 'PENDING' AND created_at < now() - make_interval(secs => :stale)))""")
				.param("u", userId)
				.param("stale", STALE_PENDING_SECONDS)
				.update();
			var existing = jdbc.sql("SELECT status, expires_at FROM report_generations WHERE user_id = :u AND gen_key = :k")
				.param("u", userId)
				.param("k", genKey)
				.query((rs, i) -> new Object[] {rs.getString(1), rs.getTimestamp(2).toInstant()})
				.optional();
			if (existing.isPresent()) {
				// 다른 요청이 방금 만든 생성본: 끝났다면 다시 읽도록, 만드는 중이면 잠시 기다리게 한다
				throw new BusinessException(WalletErrorCode.REPORT_IN_PROGRESS);
			}
			Long ticket = null;
			String source;
			if (passes.hasActivePass(userId) && passes.reportsToday(userId) < PassService.DAILY_REPORT_LIMIT) {
				source = "PASS";
			}
			else {
				ticket = jdbc.sql("""
						UPDATE report_tickets SET status = 'USED', used_at = now() WHERE ticket_id = (
						  SELECT ticket_id FROM report_tickets WHERE user_id = :u AND status = 'UNUSED' ORDER BY ticket_id LIMIT 1 FOR UPDATE SKIP LOCKED)
						RETURNING ticket_id""")
					.param("u", userId)
					.query(Long.class)
					.optional()
					.orElse(null);
				if (ticket == null) {
					throw new BusinessException(passes.hasActivePass(userId) ? WalletErrorCode.REPORT_LIMIT : WalletErrorCode.PASS_REQUIRED);
				}
				source = "TICKET";
			}
			return jdbc.sql("""
					INSERT INTO report_generations (user_id, gen_key, source, ticket_id, expires_at) VALUES (:u, :k, :s, :t, :e)
					RETURNING generation_id""")
				.param("u", userId)
				.param("k", genKey)
				.param("s", source)
				.param("t", ticket)
				.param("e", java.sql.Timestamp.from(Instant.now().plusSeconds(24 * 3600)))
				.query(Long.class)
				.single();
		});
		return id;
	}

	/** 생성 실패: 예약한 생성본을 지우고 사용한 1회권을 되돌린다(한도에서도 빠진다). */
	private void release(long generation) {
		tx.executeWithoutResult(s -> {
			jdbc.sql("""
					UPDATE report_tickets SET status = 'UNUSED', used_at = NULL
					WHERE ticket_id = (SELECT ticket_id FROM report_generations WHERE generation_id = :g) AND status = 'USED'""")
				.param("g", generation)
				.update();
			jdbc.sql("DELETE FROM report_generations WHERE generation_id = :g").param("g", generation).update();
		});
	}

}
