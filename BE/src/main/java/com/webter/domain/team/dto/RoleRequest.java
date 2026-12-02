package com.webter.domain.team.dto;

import com.webter.domain.team.entity.TeamRole;
import jakarta.validation.constraints.NotNull;

public record RoleRequest(@NotNull TeamRole role) {
}
