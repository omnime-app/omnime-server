package com.jaeychoi.omnime.domain.admin.team;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminPageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/** 모임 목록 — 모임 id·모임장 id로만 찾는다(이름 검색은 원문이라 하지 않는다). 이름이 가려져 있어 감사 로그를 남기지 않는다. */
@RequiredArgsConstructor
public class ListAdminTeams {

    private final AdminTeamRepository teams;
    private final Clock clock;

    public PageResult<AdminTeamSummary> list(UUID teamId, UUID ownerId, boolean hiddenOnly, AdminPageRequest page) {
        return teams.find(teamId, ownerId, hiddenOnly, clock.instant(), page.toPageRequest());
    }
}
