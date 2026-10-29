package com.jaeychoi.omnime.domain.roster.template;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;

import lombok.RequiredArgsConstructor;

/**
 * 근무 규칙을 만들고 고친다. 모임장만(Q2-3). 규칙 덩어리의 형 검사는 {@link RuleBook}이 이미 했다 — 여기서는 모임에 기대는 것만
 * 본다: 짝의 두 사람이 지금 모임 멤버인지.
 */
@RequiredArgsConstructor
public class SaveRosterTemplate {

    private final RosterTemplates templates;
    private final RosterTeams teams;
    private final Clock clock;

    public RosterTemplate create(UUID userId, UUID teamId, String name, RuleBook body) {
        RosterTeam team = teams.requireActiveOwner(userId, teamId);
        requirePairsInTeam(team, body);
        RosterTemplate template = RosterTemplate.create(teamId, userId, name, body, clock.instant());
        templates.insert(template);
        return template;
    }

    /** @throws RosterTemplateNotFoundException 그 모임에 없다 */
    public RosterTemplate edit(UUID userId, UUID teamId, UUID templateId, String name, RuleBook body) {
        RosterTeam team = teams.requireActiveOwner(userId, teamId);
        requirePairsInTeam(team, body);
        RosterTemplate edited = templates
                .find(teamId, templateId)
                .orElseThrow(() -> new RosterTemplateNotFoundException(templateId))
                .edited(name, body, clock.instant());
        if (!templates.update(edited)) {
            throw new RosterTemplateNotFoundException(templateId);
        }
        return edited;
    }

    private static void requirePairsInTeam(RosterTeam team, RuleBook body) {
        for (Pair pair : body.pairs()) {
            if (!team.memberIds().contains(pair.first()) || !team.memberIds().contains(pair.second())) {
                throw new InvalidRosterException(Reason.NOT_TEAM_MEMBER, "a pair names someone outside the team");
            }
        }
    }
}
