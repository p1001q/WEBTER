package com.webter.domain.admin.service;

import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import com.webter.global.security.SessionPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.util.UrlPathHelper;

/**
 * 모든 /api/admin/** 요청이 컨트롤러에 닿기 전에 서버의 현재 운영진 권한을 다시 확인한다(정책 Q346·Q350).
 * Spring Security의 역할은 로그인 시점의 값이라, 권한을 회수한 뒤에도 기존 세션이 남아 있을 수 있다. 이 검사가 그 틈을 막는다.
 * 새 관리자 API를 만들 때 개별 컨트롤러가 이 검사를 빠뜨려도 경로 규칙으로 걸러진다.
 */
@Component
@RequiredArgsConstructor
public class AdminAccessInterceptor implements HandlerInterceptor, WebMvcConfigurer {

	private static final UrlPathHelper PATHS = new UrlPathHelper();

	private final AdminGuard guard;

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/**");
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if ("OPTIONS".equals(request.getMethod()) || !isAdminPath(request)) {
			return true;
		}
		var auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !(auth.getPrincipal() instanceof SessionPrincipal.Member member)) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		guard.require(member.userId());
		return true;
	}

	// 컨트롤러 매핑처럼 퍼센트 인코딩을 풀고 세미콜론 내용을 지운 경로로 판정한다(인코딩으로 검사를 피하지 못하게 한다).
	private static boolean isAdminPath(HttpServletRequest request) {
		String path;
		try {
			path = PATHS.getPathWithinApplication(request);
		}
		catch (IllegalArgumentException ex) {
			path = request.getRequestURI();
		}
		String lower = path.toLowerCase(java.util.Locale.ROOT);
		return lower.equals("/api/admin") || lower.startsWith("/api/admin/");
	}

}
