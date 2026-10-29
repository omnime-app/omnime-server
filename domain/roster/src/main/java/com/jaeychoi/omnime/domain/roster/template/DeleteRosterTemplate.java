package com.jaeychoi.omnime.domain.roster.template;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterTeams;

import lombok.RequiredArgsConstructor;

/** 근무 규칙을 지운다(지움 표시). 이 규칙으로 만든 근무표는 규칙을 복사해 들고 있어 그대로다. */
@RequiredArgsConstructor
public class DeleteRosterTemplate {

    private final RosterTemplates templates;
    private final RosterTeams teams;
    private final Clock clock;

    /** @throws RosterTemplateNotFoundException 그 모임에 없다(이미 지웠어도) */
    public void delete(UUID userId, UUID teamId, UUID templateId) {
        teams.requireActiveOwner(userId, teamId);
        if (!templates.softDelete(teamId, templateId, clock.instant())) {
            throw new RosterTemplateNotFoundException(templateId);
        }
    }
}
