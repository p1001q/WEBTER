package com.webter.domain.user.service;

import com.webter.domain.category.entity.Category;
import com.webter.domain.category.service.CategoryService;
import com.webter.domain.policy.entity.DocumentType;
import com.webter.domain.policy.entity.PolicyDocument;
import com.webter.domain.policy.service.PolicyService;
import com.webter.domain.team.service.PublicHandles;
import com.webter.domain.user.dto.ConsentRequest;
import com.webter.domain.user.dto.SignupRequest;
import com.webter.domain.user.entity.OAuthIdentity;
import com.webter.domain.user.entity.OAuthProvider;
import com.webter.domain.user.entity.User;
import com.webter.domain.user.entity.UserConsent;
import com.webter.domain.user.entity.UserInterest;
import com.webter.domain.user.exception.UserErrorCode;
import com.webter.domain.user.repository.OAuthIdentityRepository;
import com.webter.domain.user.repository.UserConsentRepository;
import com.webter.domain.user.repository.UserInterestRepository;
import com.webter.domain.user.repository.UserRepository;
import com.webter.domain.user.validation.NicknamePolicy;
import com.webter.domain.user.validation.PublicIdPolicy;
import com.webter.global.exception.BusinessException;
import com.webter.global.security.SessionPrincipal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 온보딩 최종 제출 처리. 회원·구글 계정 연결·동의 이력·관심 카테고리를 한 트랜잭션으로 저장하고,
 * 하나라도 실패하면 아무것도 저장하지 않는다(정책서 2.1 가입 완료 처리).
 */
@Service
@RequiredArgsConstructor
public class SignupService {

	/** 가입 때 반드시 동의받는 문서. SERVICE_REGISTRATION은 서비스 등록 때 받는다. */
	private static final List<DocumentType> REQUIRED = List.of(DocumentType.TERMS, DocumentType.PRIVACY,
			DocumentType.AGE_CONFIRMATION);

	private final UserRepository users;

	private final OAuthIdentityRepository identities;

	private final UserConsentRepository consents;

	private final UserInterestRepository interests;

	private final CategoryService categories;

	private final PolicyService policies;

	private final com.webter.domain.analytics.service.AnalyticsConsentService analyticsConsents;

	private final PublicHandles handles;

	private final com.webter.domain.wallet.service.WalletRewards rewards;

	@Transactional
	public User signup(SessionPrincipal.PendingSignup pending, SignupRequest request) {
		List<PolicyDocument> agreed = validateConsents(request.consents());
		boolean analytics = request.consents().stream().anyMatch(c -> c.documentType() == DocumentType.ANALYTICS_OPTIONAL);
		List<Category> selected = categories.resolveActive(request.interests());
		String username = request.username() == null ? generateUsername() : PublicIdPolicy.normalize(request.username());
		if (request.username() != null && handles.isTaken(username)) {
			throw new BusinessException(UserErrorCode.USERNAME_DUPLICATED);
		}
		if (identities.findByProviderAndProviderSubject(OAuthProvider.GOOGLE, pending.googleSubject()).isPresent()) {
			throw new BusinessException(UserErrorCode.ALREADY_REGISTERED);
		}
		try {
			User user = users.saveAndFlush(User.builder()
				.username(username)
				.nickname(request.nickname() == null ? NicknamePolicy.generate() : request.nickname())
				.email(pending.email())
				.build());
			identities.saveAndFlush(OAuthIdentity.builder().user(user).providerSubject(pending.googleSubject()).build());
			agreed.forEach(document -> consents.save(UserConsent.builder().user(user).policyDocument(document).build()));
			if (analytics) {
				analyticsConsents.grant(user.getId());
			}
			short order = 1;
			for (Category category : selected) {
				interests.save(UserInterest.builder().user(user).category(category).sortOrder(order++).build());
			}
			interests.flush();
			// 신규 가입 보상(커밋 뒤 별도 트랜잭션으로 지급해 가입을 막지 않는다)
			rewards.afterSignup(user.getId(), pending.googleSubject());
			return user;
		}
		catch (DataIntegrityViolationException e) {
			// 사전 확인과 저장 사이에 같은 아이디·계정이 먼저 저장된 경우(동시 제출)
			String detail = String.valueOf(e.getMostSpecificCause().getMessage());
			if (PublicHandles.isDuplicateViolation(e)) {
				throw new BusinessException(UserErrorCode.USERNAME_DUPLICATED);
			}
			if (detail.contains("oauth_identities")) {
				throw new BusinessException(UserErrorCode.ALREADY_REGISTERED);
			}
			throw e;
		}
	}

	private String generateUsername() {
		String candidate;
		do {
			candidate = "user" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
		}
		while (handles.isTaken(candidate));
		return candidate;
	}

	// 필수 3종이 각각 한 번씩, 현재 버전으로 들어왔는지 확인한다
	private List<PolicyDocument> validateConsents(List<ConsentRequest> requested) {
		Map<DocumentType, String> versions = new EnumMap<>(DocumentType.class);
		for (ConsentRequest consent : requested) {
			boolean optional = consent.documentType() == DocumentType.ANALYTICS_OPTIONAL;
			if (!(REQUIRED.contains(consent.documentType()) || optional)
					|| versions.put(consent.documentType(), consent.version()) != null) {
				throw new BusinessException(UserErrorCode.CONSENT_REQUIRED);
			}
			if (optional) {
				// 선택 동의는 현재 버전일 때만 받는다. 버전이 다르면 사용자가 본 문구와 다르므로 다시 받는다
				var current = policies.current(DocumentType.ANALYTICS_OPTIONAL)
					.orElseThrow(() -> new BusinessException(UserErrorCode.CONSENT_REQUIRED));
				if (!current.getVersion().equals(consent.version())) {
					throw new BusinessException(UserErrorCode.POLICY_VERSION_CHANGED);
				}
			}
		}
		if (!versions.keySet().containsAll(REQUIRED)) {
			throw new BusinessException(UserErrorCode.CONSENT_REQUIRED);
		}
		return REQUIRED.stream().map(type -> {
			PolicyDocument current = policies.current(type)
				.orElseThrow(() -> new BusinessException(UserErrorCode.CONSENT_REQUIRED));
			if (!current.getVersion().equals(versions.get(type))) {
				throw new BusinessException(UserErrorCode.POLICY_VERSION_CHANGED);
			}
			return current;
		}).toList();
	}

}
