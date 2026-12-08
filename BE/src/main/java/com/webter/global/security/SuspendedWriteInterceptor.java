package com.webter.global.security;

import com.webter.domain.community.exception.CommunityErrorCode;
import com.webter.domain.follow.exception.FollowErrorCode;
import com.webter.domain.inquiry.exception.InquiryErrorCode;
import com.webter.domain.redeploy.exception.RedeployErrorCode;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 이용 제한(SUSPENDED) 계정의 상태 변경 요청(POST·PUT·PATCH·DELETE)을 컨트롤러에 닿기 전에 DB의 현재 상태로 막는다.
 * 세션에는 상태가 없으므로 요청마다 확인하고, 제한이 걸리거나 풀린 직후 요청부터 바로 반영된다. 읽기(GET)는 막지 않는다.
 * 새 쓰기 API를 만들어도 개별 검사를 빠뜨려 열리지 않도록 경로가 아니라 요청 방식으로 판정한다.
 * 허용은 아래 예외뿐이며(이의 제기, 탈퇴, 공개 수집과 개인 식별 정보를 만들지 않는 동작), 오류 응답은 기존 개별 검사와 같은 403(COMMON_403_01)이다.
 */
@Component
@RequiredArgsConstructor
public class SuspendedWriteInterceptor implements HandlerInterceptor, WebMvcConfigurer {

	private static final Set<String> WRITES = Set.of("POST", "PUT", "PATCH", "DELETE");

	// 제재 이의 제기 경로 전체(Q356)
	private static final Pattern APPEAL = Pattern.compile("/api/me/sanction(/.*)?");

	// 이의 제기 문의를 답변 전에 고치거나 취소하는 경로. 일반 문의는 서비스가 USE_APPEAL로 거절한다.
	private static final Pattern APPEAL_EDIT = Pattern.compile("/api/inquiries/[0-9]+");

	// 회원 본인 탈퇴(이용약관·개인정보 처리 안내의 "언제든지 탈퇴" 항목)
	private static final String WITHDRAW = "/api/users/me";

	// 비로그인과 같은 공개 수집(분석 이벤트, 컬렉션 이동 집계). 서비스 조회·실행 집계는 서비스가 회원 상태를 따로 검사하므로 예외에 넣지 않는다.
	private static final Pattern COLLECT = Pattern.compile("/api/(analytics/events|collections/[^/]+/service-clicks|hype/events)");

	// 본인 알림 읽음 처리(개별·전체). 알림 삭제·수신 설정은 막는다. 다른 회원 알림은 서비스가 소유자를 확인해 거절한다.
	private static final Pattern NOTIFICATION_READ = Pattern.compile("/api/notifications/([0-9]+/read|read-all)");

	// 개인 식별 정보를 만들지 않는 동작: 서비스 조회·이용하기 집계, 반응(저장·추천 등), 컬렉션 좋아요·저장,
	// 본인만 보는 저장 폴더(컬렉션으로 복사 제외)·개인 기록, 알림 설정·삭제, 분석 동의. 사용자 결정으로 정지 회원도 허용한다.
	private static final Pattern EVENTS = Pattern.compile("/api/services/[0-9]+/events/(VIEW|LAUNCH)");
	private static final Pattern REACTIONS = Pattern.compile("/api/services/[0-9]+/reactions/[A-Za-z_]+");
	private static final Pattern COLLECTION_REACTIONS = Pattern.compile("/api/collections/[0-9]+/(like|save)");
	private static final Pattern PRIVATE_SPACE = Pattern
		.compile("/api/users/me/(folders(/(?!.*copy-to-collection).*)?|reflections(/.*)?)");
	private static final Pattern PREFERENCES = Pattern
		.compile("/api/(users/me/analytics-consent|notifications/settings/[A-Za-z_]+|notifications(/[0-9]+)?)");

	private final JdbcClient jdbc;

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/**");
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		String method = request.getMethod();
		if (!WRITES.contains(method)) {
			return true;
		}
		var auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !(auth.getPrincipal() instanceof SessionPrincipal.Member member)) {
			return true;
		}
		String path = RequestPaths.of(request);
		if (allowed(method, path)) {
			return true;
		}
		boolean suspended = jdbc.sql("SELECT account_status = 'SUSPENDED' FROM users WHERE user_id = :u")
			.param("u", member.userId())
			.query(Boolean.class)
			.optional()
			.orElse(false);
		if (suspended) {
			throw new BusinessException(errorFor(path));
		}
		return true;
	}

	// 개별 기능이 이미 정지 계정에 쓰던 오류 코드가 있으면 같은 코드로, 없으면 공통 403으로 답한다.
	static ErrorCode errorFor(String path) {
		if (path.startsWith("/api/community/")) {
			return CommunityErrorCode.RESTRICTED;
		}
		if (path.startsWith("/api/inquiries")) {
			return InquiryErrorCode.USE_APPEAL;
		}
		if (path.matches("/api/(users/[^/]+|teams/[0-9]+)/follow")) {
			return FollowErrorCode.RESTRICTED;
		}
		if (path.matches("/api/services/[0-9]+/redeploy-requests")) {
			return RedeployErrorCode.RESTRICTED;
		}
		return CommonErrorCode.FORBIDDEN;
	}

	static boolean allowed(String method, String path) {
		if (APPEAL.matcher(path).matches()) {
			return true;
		}
		if ((method.equals("PUT") || method.equals("DELETE")) && APPEAL_EDIT.matcher(path).matches()) {
			return true;
		}
		if (method.equals("PUT") && NOTIFICATION_READ.matcher(path).matches()) {
			return true;
		}
		if (method.equals("DELETE") && path.equals(WITHDRAW)) {
			return true;
		}
		if (method.equals("POST") && EVENTS.matcher(path).matches()) {
			return true;
		}
		if ((method.equals("PUT") || method.equals("DELETE"))
				&& (REACTIONS.matcher(path).matches() || COLLECTION_REACTIONS.matcher(path).matches())) {
			return true;
		}
		if (PRIVATE_SPACE.matcher(path).matches()) {
			return true;
		}
		if (PREFERENCES.matcher(path).matches() && !method.equals("POST")) {
			return true;
		}
		return method.equals("POST") && COLLECT.matcher(path).matches();
	}

}
