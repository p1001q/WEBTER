package com.webter.domain.team.dto;

import java.util.List;

public record MyTeams(List<TeamSummary> items, int teamLimit, int createdToday, int createLimit) {
}
