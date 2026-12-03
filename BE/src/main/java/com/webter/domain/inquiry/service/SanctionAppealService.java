package com.webter.domain.inquiry.service;

import com.webter.domain.community.service.CommunityMembers;
import com.webter.domain.inquiry.dto.InquiryDto.Detail;
import com.webter.domain.inquiry.dto.InquiryDto.SanctionAction;
import com.webter.domain.inquiry.dto.InquiryDto.SanctionOverview;
import com.webter.domain.inquiry.dto.InquiryDto.Summary;
import com.webter.domain.inquiry.exception.InquiryErrorCode;
import com.webter.global.exception.BusinessException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 제재 회원의 제한적 이의 제기(정책 Q356). 로그인한 본인에 대해서만 (1) 자신의 제재 현황·내역 확인, (2) 이의 제기 등록,
 * (3) 이의 제기 문의와 운영진 답변 확인을 제공한다. 정지 계정이 일반 문의·소통터·서비스 등록을 쓰게 하지 않고(각 기능이 정지 계정을
 * 거절한다), 이 경로를 쓴다고 다른 기능의 제재가 풀리지도 않는다. 조회 대상은 항상 세션의 본인이고 요청에 다른 회원 ID를 받지
 * 않는다. 반복 제출은 답변 대기 중에는 1건, 하루 3건으로 제한한다.
 */
@Service
@RequiredArgsConstructor
public class SanctionAppealService {

	public static final int DAILY_LIMIT = 3;

	private final JdbcClient jdbc;

	private final CommunityMembers members;

	private final InquiryService inquiries;

	@Transactional(readOnly = true)
	public SanctionOverview overview(UUID me) {
		members.find(me);
		var status = jdbc.sql("SELECT account_status, restriction_reason FROM users WHERE user_id = :u")
			.param("u", me)
			.query((rs, i) -> new String[] { rs.getString(1), rs.getString(2) })
			.single();
		List<SanctionAction> history = jdbc.sql("""
				SELECT action_type, reason, created_at FROM moderation_actions
				WHERE target_type = 'PROFILE' AND target_key = :k AND NOT is_automatic
				ORDER BY created_at DESC, moderation_action_id DESC LIMIT 20""")
			.param("k", me.toString())
			.query((rs, i) -> new SanctionAction(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()))
			.list();
		List<Summary> appeals = jdbc.sql("""
				SELECT inquiry_id, kind, appeal, title, status, created_at, answered_at FROM inquiries
				WHERE author_id = :u AND appeal ORDER BY created_at DESC, inquiry_id DESC LIMIT 20""")
			.param("u", me)
			.query((rs, i) -> InquiryService.summary(rs, null))
			.list();
		return new SanctionOverview(status[0], status[1], history, appeals);
	}

	@Transactional
	public Detail appeal(UUID me, String body) {
		members.lockAny(me);
		String status = jdbc.sql("SELECT account_status FROM users WHERE user_id = :u")
			.param("u", me)
			.query(String.class)
			.single();
		boolean hadSanction = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM moderation_actions
				WHERE target_type = 'PROFILE' AND target_key = :k AND NOT is_automatic)""")
			.param("k", me.toString())
			.query(Boolean.class)
			.single();
		if ("ACTIVE".equals(status) && !hadSanction) {
			throw new BusinessException(InquiryErrorCode.APPEAL_NOT_ELIGIBLE);
		}
		boolean pending = jdbc.sql("SELECT EXISTS (SELECT 1 FROM inquiries WHERE author_id = :u AND appeal AND status <> 'ANSWERED')")
			.param("u", me)
			.query(Boolean.class)
			.single();
		if (pending) {
			throw new BusinessException(InquiryErrorCode.APPEAL_PENDING);
		}
		long today = jdbc.sql("""
				SELECT count(*) FROM inquiries WHERE author_id = :u AND appeal AND created_at > now() - interval '1 day'""")
			.param("u", me)
			.query(Long.class)
			.single();
		if (today >= DAILY_LIMIT) {
			throw new BusinessException(InquiryErrorCode.APPEAL_LIMIT);
		}
		long id = jdbc.sql("""
				INSERT INTO inquiries (author_id, kind, appeal, appeal_account_status, title, body)
				VALUES (:u, 'SANCTION', TRUE, :s, '제재 이의 제기', :b) RETURNING inquiry_id""")
			.param("u", me)
			.param("s", status)
			.param("b", body.strip())
			.query(Long.class)
			.single();
		return inquiries.read(id, false);
	}

	/** 내 이의 제기 한 건(본인 것만). */
	@Transactional(readOnly = true)
	public Detail appealDetail(UUID me, long id) {
		members.find(me);
		boolean mine = jdbc.sql("SELECT EXISTS (SELECT 1 FROM inquiries WHERE inquiry_id = :i AND author_id = :u AND appeal)")
			.param("i", id)
			.param("u", me)
			.query(Boolean.class)
			.single();
		if (!mine) {
			throw new BusinessException(InquiryErrorCode.NOT_FOUND);
		}
		return inquiries.read(id, false);
	}

}
