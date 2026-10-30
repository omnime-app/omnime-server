package com.jaeychoi.omnime.domain.roster.template;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterTeams;

import lombok.RequiredArgsConstructor;

/** 모임의 근무 규칙 보기. 지금은 모임장만 본다 — 근무 규칙을 만들고 쓰는 사람이 모임장뿐이다(Q2-3). */
@RequiredArgsConstructor
public class ListRosterTemplates {

    private final RosterTemplates templates;
    private final RosterTeams teams;

    public List<RosterTemplate> list(UUID userId, UUID teamId) {
        teams.requireOwner(userId, teamId);
        return templates.listByTeam(teamId);
    }

    /** @throws RosterTemplateNotFoundException 그 모임에 없다 */
    public RosterTemplate get(UUID userId, UUID teamId, UUID templateId) {
        teams.requireOwner(userId, teamId);
        return templates.find(teamId, templateId).orElseThrow(() -> new RosterTemplateNotFoundException(templateId));
    }
}
