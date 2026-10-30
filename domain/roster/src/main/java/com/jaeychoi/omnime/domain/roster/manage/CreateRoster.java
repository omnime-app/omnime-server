package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterNotesLimit;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplateNotFoundException;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplates;

import lombok.RequiredArgsConstructor;

/**
 * 근무표를 만든다(모임장만, Q1). 고른 근무 규칙을 <b>복사해</b> 들고, 만드는 중(DRAFT)에서 시작한다. 직접 배정은 {@link
 * StartRosterEditing}으로 다듬기에 들어간다.
 *
 * <p>근무할 멤버는 상한(S7)을 여기서 막는다 — 근무표당 사람 수와 사람 × 날 수.
 */
@RequiredArgsConstructor
public class CreateRoster {

    private final Rosters rosters;
    private final RosterTemplates templates;
    private final RosterTeams teams;
    private final RosterLimits limits;
    private final RosterNotesLimit notesLimit;
    private final Clock clock;

    /**
     * @throws RosterTemplateNotFoundException 그 모임에 그런 근무 규칙이 없다
     * @throws com.jaeychoi.omnime.domain.roster.InvalidRosterException 신청 받기인데 시간대가 없거나 마감이 범위 밖이다
     */
    public Roster create(UUID userId, UUID teamId, NewRoster input) {
        RosterTeam team = teams.requireActiveOwner(userId, teamId);
        RosterTemplate template = templates
                .find(teamId, input.templateId())
                .orElseThrow(() -> new RosterTemplateNotFoundException(input.templateId()));
        Instant now = clock.instant();
        Roster roster = Roster.create(
                teamId,
                userId,
                input.title(),
                input.startDate(),
                input.endDate(),
                input.mode(),
                input.requestDeadline(),
                template.body(),
                template.id(),
                limits,
                RosterDetails.validated(
                        input.location(), input.notes(), input.reminderMinutesBefore(), notesLimit.maxNotesFor(userId)),
                Roster.zoneOf(input.timezone()),
                now);
        RosterInputs inputs = new RosterInputs(roster, limits);
        RosterInputs.requireDistinct(
                input.members().stream().map(MemberInput::userId).toList());
        inputs.requireWithinLimits(input.members().size());
        List<RosterMember> members = input.members().stream()
                .map(member -> inputs.member(team, member, MemberJoin.START))
                .toList();
        List<DayDemand> dayDemands = inputs.dayDemands(input.dayDemands());
        rosters.insert(roster, members, dayDemands);
        return roster;
    }
}
