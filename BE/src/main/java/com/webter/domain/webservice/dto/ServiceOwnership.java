package com.webter.domain.webservice.dto;

import com.webter.domain.team.dto.TeamCreateRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * 서비스 등록 때 고르는 소유 주체. PERSONAL은 개인, TEAM은 내가 구성원인 기존 팀(teamId), NEW_TEAM은 등록하면서 새로 만드는 팀(team)이다.
 * 한 번 정하면 바꿀 수 없다.
 */
public record ServiceOwnership(@NotNull Type type, Long teamId, @Valid TeamCreateRequest team) {

	public enum Type {
		PERSONAL, TEAM, NEW_TEAM
	}

	public static ServiceOwnership personal() {
		return new ServiceOwnership(Type.PERSONAL, null, null);
	}

}
