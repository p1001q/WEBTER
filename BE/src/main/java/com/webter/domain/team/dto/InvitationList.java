package com.webter.domain.team.dto;

import java.util.List;

public record InvitationList(List<InvitationView> items, TeamDetail.InviteQuota quota) {
}
