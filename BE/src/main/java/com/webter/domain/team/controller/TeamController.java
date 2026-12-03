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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "팀", description = "팀 관련 API")
@RestController
@RequiredArgsConstructor
public class TeamController {

	private final TeamManagementService teams;

	private final TeamInvitationService invitations;

	private final TeamJoinService joins;

	private final ClientIpHmac ips;

	@PostMapping("/api/teams")
	@Operation(operationId = "Team_create",
		summary = "팀 생성",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. name·publicId와 선택한 소개·이미지·연락처로 독립 팀을 생성한다. 생성한 회원이 소유자가 된다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	public ResponseEntity<ApiResponse<TeamDetail>> create(@Valid @RequestBody TeamCreateRequest body,
			Authentication authentication) {
		UUID user = require(authentication);
		long id = teams.create(user, body);
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(teams.detail(id, user, false)));
	}

	@GetMapping("/api/teams/{id}")
	@Operation(operationId = "Team_detail",
		summary = "팀 상세 조회",
		description = "로그인 없이 호출할 수 있다. 팀 프로필과 조회자가 사용할 수 있는 팀 정보를 조회한다.")
	public ApiResponse<TeamDetail> detail(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(teams.detail(id, id(authentication), admin(authentication)));
	}

	@GetMapping("/api/teams/by-handle/{publicId}")
	@Operation(operationId = "Team_byHandle",
		summary = "공개 아이디로 팀 조회",
		description = "로그인 없이 호출할 수 있다. 공개 아이디로 팀을 조회한다.")
	public ApiResponse<TeamDetail> byHandle(@PathVariable String publicId, Authentication authentication) {
		return ApiResponse.ok(teams.detailByHandle(publicId, id(authentication), admin(authentication)));
	}

	@GetMapping("/api/teams")
	@Operation(operationId = "Team_search",
		summary = "팀 목록 검색",
		description = "로그인 없이 호출할 수 있다. 검색어 q로 팀을 검색한다. page는 0부터 시작하고 size 기본값은 20이다.")
	public ApiResponse<PageResult<TeamSummary>> search(@RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
			Authentication authentication) {
		return ApiResponse.ok(teams.search(q, page, size, id(authentication)));
	}

	@GetMapping("/api/teams/handle-available")
	@Operation(operationId = "Team_handleAvailable",
		summary = "팀 공개 아이디 중복 확인",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 로그인 회원이 팀 공개 아이디 사용 가능 여부를 확인한다. 회원·팀 전체의 중복 여부를 검사한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Map<String, Boolean>> handleAvailable(@RequestParam String publicId, Authentication authentication) {
		require(authentication);
		return ApiResponse.ok(Map.of("available", teams.handleAvailable(publicId)));
	}

	@PutMapping("/api/teams/{id}")
	@Operation(operationId = "Team_update",
		summary = "팀 정보 수정",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀 이름·소개·이미지·링크 등 기본 정보를 수정한다. 팀 관리 권한이 필요하다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<TeamDetail> update(@PathVariable long id, @Valid @RequestBody TeamUpdateRequest body,
			Authentication authentication) {
		return ApiResponse.ok(teams.update(id, require(authentication), body));
	}

	@PutMapping("/api/teams/{id}/public-id")
	@Operation(operationId = "Team_publicId",
		summary = "팀 공개 아이디 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀의 publicId를 변경한다. 팀 소유 권한과 아이디 변경 정책을 검사한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<TeamDetail> publicId(@PathVariable long id, @Valid @RequestBody PublicIdRequest body,
			Authentication authentication) {
		return ApiResponse.ok(teams.changePublicId(id, require(authentication), body.publicId()));
	}

	@DeleteMapping("/api/teams/{id}")
	@Operation(operationId = "Team_delete",
		summary = "팀 삭제",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀 삭제 권한과 confirm 값을 확인해 삭제한다. 공개 아이디 확인이 필요한 경우 confirm에 전달한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> delete(@PathVariable long id, @RequestParam(required = false) String confirm,
			Authentication authentication) {
		teams.delete(id, require(authentication), confirm);
		return ApiResponse.ok();
	}

	@PostMapping("/api/teams/{id}/keep")
	@Operation(operationId = "Team_keep",
		summary = "팀 유지 처리",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀을 유지 처리한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<TeamDetail> keep(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(teams.keep(id, require(authentication)));
	}

	@GetMapping("/api/users/me/teams")
	@Operation(operationId = "Team_mine",
		summary = "내 소속 팀 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 내 소속 팀을 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<MyTeams> mine(Authentication authentication) {
		return ApiResponse.ok(teams.mine(require(authentication)));
	}

	@GetMapping("/api/users/{userId}/teams")
	@Operation(operationId = "Team_teamsOf",
		summary = "회원 소속 팀 조회",
		description = "로그인 없이 호출할 수 있다. 회원 소속 팀을 조회한다.")
	public ApiResponse<List<TeamSummary>> teamsOf(@PathVariable UUID userId, Authentication authentication) {
		return ApiResponse.ok(teams.teamsOf(userId, id(authentication)));
	}

	@GetMapping("/api/teams/{id}/members")
	@Operation(operationId = "Team_members",
		summary = "팀 구성원 목록 조회",
		description = "로그인 없이 호출할 수 있다. 팀 구성원 목록을 조회한다.")
	public ApiResponse<PageResult<TeamMemberView>> members(@PathVariable long id,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
			Authentication authentication) {
		return ApiResponse.ok(teams.members(id, page, size, id(authentication), admin(authentication)));
	}

	@PutMapping("/api/teams/{id}/members/{userId}/role")
	@Operation(operationId = "Team_role",
		summary = "팀 구성원 역할 변경",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀 관리 권한을 검사해 구성원 역할을 바꾼다. 마지막 소유자를 제거하는 변경은 허용하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<TeamMemberView> role(@PathVariable long id, @PathVariable UUID userId,
			@Valid @RequestBody RoleRequest body, Authentication authentication) {
		return ApiResponse.ok(teams.changeRole(id, userId, body.role(), require(authentication)));
	}

	@DeleteMapping("/api/teams/{id}/members/me")
	@Operation(operationId = "Team_leave",
		summary = "팀 탈퇴",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인이 팀에서 탈퇴한다. 마지막 소유자는 탈퇴할 수 없다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> leave(@PathVariable long id, Authentication authentication) {
		teams.leave(id, require(authentication));
		return ApiResponse.ok();
	}

	@DeleteMapping("/api/teams/{id}/members/{userId}")
	@Operation(operationId = "Team_remove",
		summary = "팀 구성원 내보내기",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 지정한 회원을 팀에서 내보낸다. 팀 역할별 권한과 마지막 소유자 보호 규칙을 검사한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> remove(@PathVariable long id, @PathVariable UUID userId, Authentication authentication) {
		teams.removeMember(id, userId, require(authentication));
		return ApiResponse.ok();
	}

	// ---------- 초대 ----------

	@PostMapping("/api/teams/{id}/invitations")
	@Operation(operationId = "Team_invite",
		summary = "팀 초대 발송",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀 관리 권한으로 username에 해당하는 회원을 초대한다. 성공 시 201을 반환한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 완료", useReturnTypeSchema = true)
	public ResponseEntity<ApiResponse<InvitationView>> invite(@PathVariable long id,
			@Valid @RequestBody InviteRequest body, Authentication authentication) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(ApiResponse.ok(invitations.invite(id, require(authentication), body.username())));
	}

	@GetMapping("/api/teams/{id}/invitations")
	@Operation(operationId = "Team_invitationList",
		summary = "팀 초대 목록 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀에 발송한 초대의 상태를 조회한다. 팀 초대 권한이 필요하다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<InvitationList> invitationList(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(invitations.list(id, require(authentication)));
	}

	@GetMapping("/api/teams/{id}/invitation-candidates")
	@Operation(operationId = "Team_candidates",
		summary = "팀 초대 후보 검색",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 검색어 q로 초대할 회원 후보를 조회한다. 팀 초대 권한이 필요하다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<List<CandidateView>> candidates(@PathVariable long id, @RequestParam String q,
			Authentication authentication) {
		return ApiResponse.ok(invitations.candidates(id, require(authentication), q));
	}

	@PostMapping("/api/teams/{id}/invitations/{invitationId}/resend")
	@Operation(operationId = "Team_resend",
		summary = "팀 초대 재발송",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀 초대 재발송한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<InvitationView> resend(@PathVariable long id, @PathVariable long invitationId,
			Authentication authentication) {
		return ApiResponse.ok(invitations.resend(id, invitationId, require(authentication)));
	}

	@DeleteMapping("/api/teams/{id}/invitations/{invitationId}")
	@Operation(operationId = "Team_cancel",
		summary = "팀 초대 취소",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀 초대를 취소한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> cancel(@PathVariable long id, @PathVariable long invitationId,
			Authentication authentication) {
		invitations.cancel(id, invitationId, require(authentication));
		return ApiResponse.ok();
	}

	@PostMapping("/api/invitations/{invitationId}/accept")
	@Operation(operationId = "Team_accept",
		summary = "팀 초대 수락",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인에게 온 팀 초대를 수락한다. 유효한 초대인지 서버에서 확인한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<InvitationResponse> accept(@PathVariable long invitationId, Authentication authentication) {
		return ApiResponse.ok(invitations.accept(invitationId, require(authentication)));
	}

	@PostMapping("/api/invitations/{invitationId}/decline")
	@Operation(operationId = "Team_decline",
		summary = "팀 초대 거절",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 본인에게 온 팀 초대를 거절한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<InvitationResponse> decline(@PathVariable long invitationId, Authentication authentication) {
		return ApiResponse.ok(invitations.decline(invitationId, require(authentication)));
	}

	// ---------- 가입 코드 ----------

	@GetMapping("/api/teams/{id}/join-code")
	@Operation(operationId = "Team_joinCode",
		summary = "팀 가입 코드 조회",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀 가입 코드를 조회한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<JoinCodeView> joinCode(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(joins.current(id, require(authentication)));
	}

	@PostMapping("/api/teams/{id}/join-code")
	@Operation(operationId = "Team_issueJoinCode",
		summary = "팀 가입 코드 발급·갱신",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 팀 가입 코드를 발급하거나 갱신한다. 팀 관리 권한이 필요하다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<JoinCodeView> issueJoinCode(@PathVariable long id, Authentication authentication) {
		return ApiResponse.ok(joins.issue(id, require(authentication)));
	}

	@DeleteMapping("/api/teams/{id}/join-code")
	@Operation(operationId = "Team_deactivateJoinCode",
		summary = "팀 가입 코드 비활성화",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 현재 팀 가입 코드를 비활성화한다. 팀 관리 권한이 필요하다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Void> deactivateJoinCode(@PathVariable long id, Authentication authentication) {
		joins.deactivate(id, require(authentication));
		return ApiResponse.ok();
	}

	@PostMapping("/api/teams/join")
	@Operation(operationId = "Team_join",
		summary = "코드로 팀 가입",
		description = "가입을 완료한 회원의 로그인 세션이 필요하다. 가입 코드를 제출해 해당 팀의 일반 팀원으로를 가입한다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<TeamSummary> join(@Valid @RequestBody JoinRequest body, Authentication authentication,
			HttpServletRequest request) {
		return ApiResponse.ok(joins.join(require(authentication), body.code(), ips.hash(request.getRemoteAddr())));
	}

}
