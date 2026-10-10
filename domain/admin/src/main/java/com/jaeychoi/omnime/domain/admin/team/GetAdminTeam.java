package com.jaeychoi.omnime.domain.admin.team;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 모임 상세(가림)와 원문 보기. 상세는 이름·설명이 가려져 있어 남기지 않고, 원문은 사용자가 쓴 글을 연 순간이라 감사 로그
 * {@code VIEW_TEAM_ORIGINAL}을 남긴다.
 */
@RequiredArgsConstructor
public class GetAdminTeam {

    static final String TARGET_TYPE = "team";

    private final AdminTeamRepository teams;
    private final RecordAdminAction audit;
    private final Clock clock;

    /** @throws AdminTeamNotFoundException 없는 모임이다(404) */
    public AdminTeamDetail detail(UUID teamId) {
        return teams.detail(teamId, clock.instant()).orElseThrow(() -> new AdminTeamNotFoundException(teamId));
    }

    /** @throws AdminTeamNotFoundException 없는 모임이다(404) */
    public AdminTeamOriginal original(UUID adminId, UUID teamId, String ip) {
        AdminTeamOriginal original = teams.original(teamId).orElseThrow(() -> new AdminTeamNotFoundException(teamId));
        audit.record(adminId, AdminAuditAction.VIEW_TEAM_ORIGINAL, TARGET_TYPE, teamId, ip);
        return original;
    }
}
