package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InMemoryRosterTemplates;
import com.jaeychoi.omnime.domain.roster.InMemoryRosters;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;

/** 근무표 유스케이스를 한 자리에 엮는다 — 모임 하나(모임장 + 멤버 24명), 카페 근무 규칙 하나. */
final class RosterWorld {

    static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");
    static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);

    final UUID teamId = UUID.randomUUID();
    final UUID owner = UUID.randomUUID();
    final List<UUID> people;
    final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    final InMemoryRosters rosters = new InMemoryRosters();
    final InMemoryRosterTemplates templates = new InMemoryRosterTemplates();
    final FixedRosterTeams teams = new FixedRosterTeams();
    final RosterLimits limits = new RosterLimits(20, 1240, 62);
    final RosterGate gate = new RosterGate(rosters, teams);
    final CheckRoster check = new CheckRoster(rosters, gate, (from, to) -> Set.of());
    final CreateRoster create = new CreateRoster(rosters, templates, teams, limits, clock);
    final EditRosterMembers members = new EditRosterMembers(rosters, gate, limits, clock);
    final SetRosterDayDemand dayDemand = new SetRosterDayDemand(rosters, gate, limits, clock);
    final StartRosterEditing start = new StartRosterEditing(rosters, gate, clock);
    final AssignRosterShifts assign = new AssignRosterShifts(rosters, gate, check, limits, clock);
    final DeleteRoster delete = new DeleteRoster(rosters, gate, clock);
    final ViewRosters view = new ViewRosters(rosters, teams, gate);
    final RosterTemplate template;

    RosterWorld() {
        people = java.util.stream.Stream.generate(UUID::randomUUID).limit(24).toList();
        Set<UUID> everyone = new HashSet<>(people);
        everyone.add(owner);
        teams.team(teamId, owner, everyone);
        template = RosterTemplate.create(teamId, owner, "카페 기본", RosterFixtures.cafe(), NOW);
        templates.insert(template);
    }

    NewRoster december(List<MemberInput> members, List<DayDemand> dayDemands) {
        return new NewRoster(
                "12월 근무표",
                DEC_1,
                LocalDate.of(2026, 12, 31),
                RosterMode.DIRECT,
                template.id(),
                null,
                members,
                dayDemands);
    }

    MemberInput barista(UUID userId) {
        return new MemberInput(userId, List.of(RosterFixtures.BARISTA), null);
    }

    /** 바리스타 둘로 만들고 다듬기에 들어간 근무표. */
    Roster editingRoster() {
        Roster roster = create.create(
                owner, teamId, december(List.of(barista(people.get(0)), barista(people.get(1))), List.of()));
        return start.start(owner, roster.id());
    }
}
