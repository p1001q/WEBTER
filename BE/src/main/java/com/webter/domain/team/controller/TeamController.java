package com.webter.domain.team.controller;

import static com.webter.global.security.CurrentViewer.admin;
import static com.webter.global.security.CurrentViewer.id;
import static com.webter.global.security.CurrentViewer.require;

import com.webter.domain.stats.service.ClientIpHmac;
import com.webter.domain.team.dto.CandidateView;
import com.webter.domain.team.dto.InvitationList;
import com.webter.domain.team.dto.InvitationResponse;
import com.webter.domain.team.dto.InvitationView;
import com.webter.domain.team.dto.InviteRequest;
import com.webter.domain.team.dto.JoinCodeView;
import com.webter.domain.team.dto.JoinRequest;
import com.webter.domain.team.dto.MyTeams;
import com.webter.domain.team.dto.PublicIdRequest;
import com.webter.domain.team.dto.RoleRequest;
import com.webter.domain.team.dto.TeamCreateRequest;
import com.webter.domain.team.dto.TeamDetail;
import com.webter.domain.team.dto.TeamMemberView;
import com.webter.domain.team.dto.TeamSummary;
import com.webter.domain.team.dto.TeamUpdateRequest;
import com.webter.domain.team.service.TeamInvitationService;
import com.webter.domain.team.service.TeamJoinService;
import com.webter.domain.team.service.TeamManagementService;
import com.webter.global.response.ApiResponse;
import com.webter.global.response.PageResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 팀 프로필·구성원·초대·가입 코드. 조회 일부는 비로그인에게도 공개이고 변경은 서버가 역할을 검사한다. */
@RestController
@RequiredArgsConstructor
public class TeamController {

	private final TeamManagementService teams;

	private final TeamInvitationService invitations;

	private final TeamJoinService joins;

	private final ClientIpHmac ips;

	@PostMapping("/api/teams")
	public ResponseEntity<ApiResponse<TeamDetail>> create(@Valid @RequestBody TeamCreateRequest body,
			Authentication authentication) {
		UUID user = require(authentication);
		long id = teams.create(user, body);
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(teams.detail(id, user, false)));
	}

	@GetMapping("/api/teams/{id}")
	public ApiResponse<TeamDetail> detail(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(teams.detail(id, id(authentication), admin(authentication)));
	}

	@GetMapping("/api/teams/by-handle/{publicId}")
	public ApiResponse<TeamDetail> byHandle(@PathVariable String publicId, Authentication authentication) {
		return ApiResponse.ok(teams.detailByHandle(publicId, id(authentication), admin(authentication)));
	}

	@GetMapping("/api/teams")
	public ApiResponse<PageResult<TeamSummary>> search(@RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
			Authentication authentication) {
		return ApiResponse.ok(teams.search(q, page, size, id(authentication)));
	}

	@GetMapping("/api/teams/handle-available")
	public ApiResponse<Map<String, Boolean>> handleAvailable(@RequestParam String publicId, Authentication authentication) {
		require(authentication);
		return ApiResponse.ok(Map.of("available", teams.handleAvailable(publicId)));
	}

	@PutMapping("/api/teams/{id}")
	public ApiResponse<TeamDetail> update(@PathVariable long id, @Valid @RequestBody TeamUpdateRequest body,
			Authentication authentication) {
		return ApiResponse.ok(teams.update(id, require(authentication), body));
	}

	@PutMapping("/api/teams/{id}/public-id")
	public ApiResponse<TeamDetail> publicId(@PathVariable long id, @Valid @RequestBody PublicIdRequest body,
			Authentication authentication) {
		return ApiResponse.ok(teams.changePublicId(id, require(authentication), body.publicId()));
	}

	@DeleteMapping("/api/teams/{id}")
	public ApiResponse<Void> delete(@PathVariable long id, @RequestParam(required = false) String confirm,
			Authentication authentication) {
		teams.delete(id, require(authentication), confirm);
		return ApiResponse.ok();
	}

	@PostMapping("/api/teams/{id}/keep")
	public ApiResponse<TeamDetail> keep(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(teams.keep(id, require(authentication)));
	}

	@GetMapping("/api/users/me/teams")
	public ApiResponse<MyTeams> mine(Authentication authentication) {
		return ApiResponse.ok(teams.mine(require(authentication)));
	}

	@GetMapping("/api/users/{userId}/teams")
	public ApiResponse<List<TeamSummary>> teamsOf(@PathVariable UUID userId, Authentication authentication) {
		return ApiResponse.ok(teams.teamsOf(userId, id(authentication)));
	}

	@GetMapping("/api/teams/{id}/members")
	public ApiResponse<PageResult<TeamMemberView>> members(@PathVariable long id,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
			Authentication authentication) {
		return ApiResponse.ok(teams.members(id, page, size, id(authentication), admin(authentication)));
	}

	@PutMapping("/api/teams/{id}/members/{userId}/role")
	public ApiResponse<TeamMemberView> role(@PathVariable long id, @PathVariable UUID userId,
			@Valid @RequestBody RoleRequest body, Authentication authentication) {
		return ApiResponse.ok(teams.changeRole(id, userId, body.role(), require(authentication)));
	}

	@DeleteMapping("/api/teams/{id}/members/me")
	public ApiResponse<Void> leave(@PathVariable long id, Authentication authentication) {
		teams.leave(id, require(authentication));
		return ApiResponse.ok();
	}

	@DeleteMapping("/api/teams/{id}/members/{userId}")
	public ApiResponse<Void> remove(@PathVariable long id, @PathVariable UUID userId, Authentication authentication) {
		teams.removeMember(id, userId, require(authentication));
		return ApiResponse.ok();
	}

	// ---------- 초대 ----------

	@PostMapping("/api/teams/{id}/invitations")
	public ResponseEntity<ApiResponse<InvitationView>> invite(@PathVariable long id,
			@Valid @RequestBody InviteRequest body, Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(ApiResponse.ok(invitations.invite(id, require(authentication), body.username())));
	}

	@GetMapping("/api/teams/{id}/invitations")
	public ApiResponse<InvitationList> invitationList(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(invitations.list(id, require(authentication)));
	}

	@GetMapping("/api/teams/{id}/invitation-candidates")
	public ApiResponse<List<CandidateView>> candidates(@PathVariable long id, @RequestParam String q,
			Authentication authentication) {
		return ApiResponse.ok(invitations.candidates(id, require(authentication), q));
	}

	@PostMapping("/api/teams/{id}/invitations/{invitationId}/resend")
	public ApiResponse<InvitationView> resend(@PathVariable long id, @PathVariable long invitationId,
			Authentication authentication) {
		return ApiResponse.ok(invitations.resend(id, invitationId, require(authentication)));
	}

	@DeleteMapping("/api/teams/{id}/invitations/{invitationId}")
	public ApiResponse<Void> cancel(@PathVariable long id, @PathVariable long invitationId,
			Authentication authentication) {
		invitations.cancel(id, invitationId, require(authentication));
		return ApiResponse.ok();
	}

	@PostMapping("/api/invitations/{invitationId}/accept")
	public ApiResponse<InvitationResponse> accept(@PathVariable long invitationId, Authentication authentication) {
		return ApiResponse.ok(invitations.accept(invitationId, require(authentication)));
	}

	@PostMapping("/api/invitations/{invitationId}/decline")
	public ApiResponse<InvitationResponse> decline(@PathVariable long invitationId, Authentication authentication) {
		return ApiResponse.ok(invitations.decline(invitationId, require(authentication)));
	}

	// ---------- 가입 코드 ----------

	@GetMapping("/api/teams/{id}/join-code")
	public ApiResponse<JoinCodeView> joinCode(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(joins.current(id, require(authentication)));
	}

	@PostMapping("/api/teams/{id}/join-code")
	public ApiResponse<JoinCodeView> issueJoinCode(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(joins.issue(id, require(authentication)));
	}

	@DeleteMapping("/api/teams/{id}/join-code")
	public ApiResponse<Void> deactivateJoinCode(@PathVariable long id, Authentication authentication) {
		joins.deactivate(id, require(authentication));
		return ApiResponse.ok();
	}

	@PostMapping("/api/teams/join")
	public ApiResponse<TeamSummary> join(@Valid @RequestBody JoinRequest body, Authentication authentication,
			HttpServletRequest request) {
		return ApiResponse.ok(joins.join(require(authentication), body.code(), ips.hash(request.getRemoteAddr())));
	}

}
