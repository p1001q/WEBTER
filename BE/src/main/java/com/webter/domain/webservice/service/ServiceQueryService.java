package com.webter.domain.webservice.service;

import com.webter.domain.team.dto.TeamBrief;
import com.webter.domain.team.entity.TeamRole;
import com.webter.domain.user.entity.User;
import com.webter.domain.webservice.dto.ServicePageResponse;
import com.webter.domain.webservice.dto.ServiceResponse;
import com.webter.domain.webservice.dto.ServiceSearchCondition;
import com.webter.domain.webservice.dto.ServiceSort;
import com.webter.domain.webservice.entity.ServiceVersion;
import com.webter.domain.webservice.entity.WebService;
import com.webter.domain.webservice.exception.ServiceErrorCode;
import com.webter.domain.webservice.repository.ServiceQueryRepository;
import com.webter.domain.webservice.repository.ServiceQueryRepository.Counts;
import com.webter.domain.webservice.repository.ServiceVersionRepository;
import com.webter.domain.webservice.repository.WebServiceRepository;
import com.webter.global.entity.VisibilityStatus;
import com.webter.global.exception.BusinessException;
import java.time.Instant;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 서비스 목록·상세 조회. 비공개 서비스는 제작자 본인과 관리자만 상세로 볼 수 있다. */
@Service
@RequiredArgsConstructor
public class ServiceQueryService {

	private final WebServiceRepository services;

	private final ServiceVersionRepository versions;

	private final ServiceQueryRepository queries;

	private final com.webter.global.cache.ListCache listCache;

	private final org.springframework.jdbc.core.simple.JdbcClient jdbc;

	/** 조회하는 사람. 비로그인이면 null이다. */
	public record Viewer(UUID userId, boolean admin) {
	}

	private static String sha(String value) {
		try {
			return java.util.HexFormat.of()
				.formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		}
		catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ServicePageResponse list(ServiceSearchCondition condition) {
		if (condition.sort() == ServiceSort.RELEVANCE && condition.query().isEmpty()) {
			throw new BusinessException(ServiceErrorCode.INVALID_SORT);
		}
		Instant now = Instant.now();
		// 검색어 없는 공개 목록(홈·인기·급상승·최신)은 정렬 결과만 5분간 캐시한다. 내용은 매번 읽고 공개 상태를 다시 확인한다
		if (condition.query().isEmpty() && listCache.enabled()) {
			String key = "services:list:" + sha(condition.toString());
			var hit = listCache.get(key);
			com.webter.global.cache.ListCache.Ids entry;
			if (hit.isPresent()) {
				entry = hit.get();
			}
			else {
				var fresh = queries.findPublicIds(condition, now);
				entry = new com.webter.global.cache.ListCache.Ids(fresh.ids(), fresh.total());
				listCache.put(key, entry);
			}
			return new ServicePageResponse(assemble(queries.publicAmong(entry.ids()), now, null), condition.page(),
					condition.size(), entry.total(), null);
		}
		var page = queries.findPublicIds(condition, now);
		ServicePageResponse.Search search = condition.query().isEmpty() ? null
				: new ServicePageResponse.Search(page.directTotal(), page.mappedCategories());
		return new ServicePageResponse(assemble(page.ids(), now, null), condition.page(), condition.size(),
				page.total(), search);
	}

	/** 사이드바의 카테고리별 서비스 수. 목록 일부가 아니라 서버가 전체 공개 서비스로 센다. */
	@Transactional(readOnly = true)
	public ServiceQueryRepository.CategoryCounts categoryCounts() {
		return queries.categoryCounts();
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ServiceResponse detail(long id, Viewer viewer) {
		WebService service = services.findAllWithOwnerByIdIn(List.of(id))
			.stream()
			.findFirst()
			.orElseThrow(() -> new BusinessException(ServiceErrorCode.SERVICE_NOT_FOUND));
		// 공개되지 않은 서비스는 있는지 여부도 알리지 않는다
		if (service.getVisibilityStatus() != VisibilityStatus.PUBLIC
				&& !canSeePrivate(service, viewer, teamRoles(viewer))) {
			throw new BusinessException(ServiceErrorCode.SERVICE_NOT_FOUND);
		}
		return assemble(List.of(id), Instant.now(), viewer, true).getFirst();
	}

	/** 탐색(유사 추천·랜덤 발견)이 고른 공개 서비스를 응답으로 만든다. 받은 순서를 유지하고 지금 공개가 아닌 서비스는 뺀다. */
	public List<ServiceResponse> publicServices(List<Long> ids) {
		return assemble(queries.publicAmong(ids), Instant.now(), null);
	}

	/** 내가 등록했거나 팀원으로 참여한 서비스 전체. 비공개·운영 중지도 포함하고 최신순이다. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public List<ServiceResponse> mine(Viewer viewer) {
		return assemble(queries.findOwnedIds(viewer.userId()), Instant.now(), viewer, true);
	}

	/** 프로필 서비스 탭: 한 회원의 개인 서비스·소속 팀 서비스(공개만). scope는 all·personal·team. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ServicePageResponse userServices(UUID userId, String scope, int page, int size) {
		String checked = scope == null ? "all" : scope;
		if (!Set.of("all", "personal", "team").contains(checked) || page < 0 || size < 1 || size > 100) {
			throw new BusinessException(com.webter.global.exception.CommonErrorCode.INVALID_INPUT_VALUE);
		}
		Instant now = Instant.now();
		var result = queries.findUserPublicIds(userId, checked, page, size);
		return new ServicePageResponse(assemble(result.ids(), now, null), page, size, result.total(), null);
	}

	/** 한 팀의 공개 서비스. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ServicePageResponse teamServices(long teamId, int page, int size) {
		if (page < 0 || size < 1 || size > 100) {
			throw new BusinessException(com.webter.global.exception.CommonErrorCode.INVALID_INPUT_VALUE);
		}
		Instant now = Instant.now();
		var result = queries.findTeamPublicIds(teamId, page, size);
		return new ServicePageResponse(assemble(result.ids(), now, null), page, size, result.total(), null);
	}

	// 비공개 정보를 볼 수 있는 사람: 관리자, 개인 소유자, 소유 팀의 구성원
	private static boolean canSeePrivate(WebService service, Viewer viewer, Map<Long, TeamRole> teamRoles) {
		if (viewer == null) {
			return false;
		}
		if (viewer.admin()) {
			return true;
		}
		if (service.getTeamId() != null) {
			return teamRoles.containsKey(service.getTeamId());
		}
		return service.getOwner() != null && service.getOwner().getId().equals(viewer.userId());
	}

	private Map<Long, TeamRole> teamRoles(Viewer viewer) {
		if (viewer == null) {
			return Map.of();
		}
		Map<Long, TeamRole> roles = new java.util.HashMap<>();
		jdbc.sql("SELECT team_id, role FROM team_members WHERE user_id = :u")
			.param("u", viewer.userId())
			.query((rs, i) -> {
				roles.put(rs.getLong(1), TeamRole.valueOf(rs.getString(2)));
				return null;
			})
			.list();
		return roles;
	}

	private Map<Long, TeamBrief> teamBriefs(Set<Long> teamIds) {
		Map<Long, TeamBrief> result = new java.util.HashMap<>();
		if (teamIds.isEmpty()) {
			return result;
		}
		jdbc.sql("SELECT team_id, public_id, name, avatar_url, visibility_status FROM teams WHERE team_id IN (:ids)")
			.param("ids", teamIds)
			.query((rs, i) -> {
				result.put(rs.getLong(1), TeamBrief.of(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
						rs.getString(5)));
				return null;
			})
			.list();
		return result;
	}

	// 정렬된 id 순서를 유지해 응답으로 만든다
	private List<ServiceResponse> assemble(List<Long> ids, Instant now, Viewer viewer) {
		return assemble(ids, now, viewer, false);
	}

	private List<ServiceResponse> assemble(List<Long> ids, Instant now, Viewer viewer, boolean withViewer) {
		if (ids.isEmpty()) {
			return List.of();
		}
		Map<Long, WebService> byId = services.findAllWithOwnerByIdIn(ids)
			.stream()
			.collect(Collectors.toMap(WebService::getId, s -> s));
		Map<Long, Counts> counts = queries.counts(ids, now);
		Map<Long, List<String>> categories = queries.categoryCodes(ids);
		Map<Long, List<String>> tags = queries.tagNames(ids);
		Map<Long, List<ServiceVersion>> versionsById = versions.findByWebServiceIdInOrderByCreatedAtDesc(ids)
			.stream()
			.collect(Collectors.groupingBy(v -> v.getWebService().getId()));
		Map<Long, TeamRole> roles = teamRoles(viewer);
		Set<Long> teamIds = byId.values()
			.stream()
			.map(WebService::getTeamId)
			.filter(java.util.Objects::nonNull)
			.collect(Collectors.toSet());
		Map<Long, TeamBrief> briefs = teamBriefs(teamIds);
		return ids.stream()
			.map(byId::get)
			.map(s -> toResponse(s, counts.getOrDefault(s.getId(), Counts.EMPTY), categories.getOrDefault(s.getId(), List.of()),
					tags.getOrDefault(s.getId(), List.of()), versionsById.getOrDefault(s.getId(), List.of()),
					s.getTeamId() == null ? null : briefs.get(s.getTeamId()), canSeePrivate(s, viewer, roles),
					withViewer ? viewerAccess(s, viewer, roles) : null))
			.toList();
	}

	private static ServiceResponse.Viewer viewerAccess(WebService s, Viewer viewer, Map<Long, TeamRole> roles) {
		if (viewer == null) {
			return new ServiceResponse.Viewer(false, false);
		}
		if (viewer.admin()) {
			return new ServiceResponse.Viewer(true, true);
		}
		if (s.getTeamId() != null) {
			TeamRole role = roles.get(s.getTeamId());
			return new ServiceResponse.Viewer(role != null, role != null && role.canManage());
		}
		boolean owner = s.getOwner() != null && s.getOwner().getId().equals(viewer.userId());
		return new ServiceResponse.Viewer(owner, owner);
	}

	private static ServiceResponse toResponse(WebService s, Counts c, List<String> categories, List<String> tags,
			List<ServiceVersion> versions, TeamBrief team, boolean privileged, ServiceResponse.Viewer viewerAccess) {
		User owner = s.getTeamId() == null ? s.getOwner() : null;
		return new ServiceResponse(String.valueOf(s.getId()), s.getName(), s.getTagline(), s.getDescriptionMarkdown(),
				s.getServiceUrl(), s.getGithubUrl(),
				owner == null ? null
						: new ServiceResponse.Owner(owner.getId().toString(), owner.getUsername(), owner.getPublicNickname()),
				team, s.getCreatedAt(), categories, tags, s.getProjectType(), s.getDeviceCodes(), s.getPriceType(),
				s.getLanguageCodes(), s.getAvailabilityStatus(),
				s.getUnavailableReason(), s.getVisibilityStatus(),
				s.getVisibilityStatus() != VisibilityStatus.PUBLIC && privileged ? s.getHiddenReason() : null,
				s.getIconUrl(), s.getThumbnailUrl(),
				s.getPreviewRatio(), s.getPreviewFit(), s.getPreviewImages(), s.isAllowGuestReviews(),
				s.isAllowAnonymousReviews(), s.isAllowAnonymousComments(), c.views(), c.clicks(), c.likes(), c.saves(),
				new ServiceResponse.ReviewCounts(c.up(), c.down(), c.none()),
				new ServiceResponse.Scores(c.score3(), c.scoreWeek(), c.scoreMonth(), c.scoreDay()),
				versions.stream()
					.map(v -> new ServiceResponse.VersionEntry(String.valueOf(v.getId()), v.getVersion(), v.getTitle(),
							v.getContent(), v.getCreatedAt()))
					.toList(),
				viewerAccess);
	}

}
