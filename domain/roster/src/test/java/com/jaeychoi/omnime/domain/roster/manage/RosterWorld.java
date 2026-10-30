package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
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
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.ask.InMemoryRosterAsks;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.publish.InMemoryRosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.publish.RosterAnnouncement;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.roster.publish.RosterMemberLeft;
import com.jaeychoi.omnime.domain.roster.request.AdvanceRosterRequests;
import com.jaeychoi.omnime.domain.roster.request.InMemoryRosterRequests;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestEvents;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestWindow;
import com.jaeychoi.omnime.domain.roster.request.SubmitRosterRequest;
import com.jaeychoi.omnime.domain.roster.request.ViewRosterRequests;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.view.ListRosterCards;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;

/** 근무표 유스케이스를 한 자리에 엮는다 — 모임 하나(모임장 + 멤버 24명), 카페 근무 규칙 하나. */
final class RosterWorld {

    static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");
    static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);

    final UUID teamId = UUID.randomUUID();
    final UUID owner = UUID.randomUUID();
    final List<UUID> people;
    final MutableClock clock = new MutableClock(NOW);
    final InMemoryRosters rosters = new InMemoryRosters();
    final InMemoryRosterTemplates templates = new InMemoryRosterTemplates();
    final FixedRosterTeams teams = new FixedRosterTeams();
    final RosterLimits limits = new RosterLimits(20, 1240, 62);
    final RosterGate gate = new RosterGate(rosters, teams);
    final InMemoryRosterRequests requests = new InMemoryRosterRequests();
    final InMemoryRosterAsks asks = new InMemoryRosterAsks();
    final CheckRoster check = new CheckRoster(rosters, gate, (from, to) -> Set.of(), requests);
    final CreateRoster create = new CreateRoster(rosters, templates, teams, limits, userId -> 500, clock);
    final UpdateRoster update = new UpdateRoster(rosters, gate, userId -> 500, clock);
    final InMemoryRosterCalendar calendar = new InMemoryRosterCalendar();
    final List<RosterAnnouncement> announced = new ArrayList<>();
    final List<RosterMemberLeft> leftNotices = new ArrayList<>();
    final RosterEvents events = new RosterEvents() {
        @Override
        public void announce(RosterAnnouncement announcement) {
            announced.add(announcement);
        }

        @Override
        public void memberLeft(RosterMemberLeft left) {
            leftNotices.add(left);
        }
    };
    final EditRosterMembers members = new EditRosterMembers(rosters, gate, limits, calendar, events, clock);
    final SetRosterDayDemand dayDemand = new SetRosterDayDemand(rosters, gate, limits, clock);
    final StartRosterEditing start = new StartRosterEditing(rosters, gate, check, clock);
    final AssignRosterShifts assign = new AssignRosterShifts(rosters, gate, check, limits, clock);
    final DeleteRoster delete = new DeleteRoster(rosters, gate, calendar, clock);
    final PublishRoster publish = new PublishRoster(rosters, gate, check, calendar, events, clock);
    final ViewPublishedRoster published = new ViewPublishedRoster(gate, check, clock);
    final ListRosterCards cards = new ListRosterCards(rosters, teams, check, requests, clock);
    /** 신청 받기 알림 — 무엇을 누구에게 보냈는지 적어 둔다. */
    final List<String> requestNotices = new ArrayList<>();

    final RosterRequestEvents requestEvents = new RosterRequestEvents() {
        @Override
        public void opened(Roster roster, java.util.Collection<UUID> recipients) {
            recipients.forEach(user -> requestNotices.add("opened:" + user));
        }

        @Override
        public void due(Roster roster, java.util.Collection<UUID> recipients) {
            recipients.forEach(user -> requestNotices.add("due:" + user));
        }

        @Override
        public void reminded(Roster roster, LocalDate day, java.util.Collection<UUID> recipients) {
            recipients.forEach(user -> requestNotices.add("reminded:" + day + ":" + user));
        }

        @Override
        public void closed(Roster roster) {
            requestNotices.add("closed:" + roster.id());
        }

        @Override
        public void asked(Roster roster, RosterAsk ask) {
            requestNotices.add("asked:" + ask.userId());
        }

        @Override
        public void answered(Roster roster, RosterAsk ask) {
            requestNotices.add(ask.status() + ":" + ask.userId());
        }
    };
    final RosterRequestWindow window =
            new RosterRequestWindow(rosters, gate, teams, check, requests, requestEvents, clock);
    final AdvanceRosterRequests advance = new AdvanceRosterRequests(rosters, window, clock);
    final SubmitRosterRequest submit = new SubmitRosterRequest(rosters, teams, requests, clock);
    final ViewRosterRequests requestStatus = new ViewRosterRequests(rosters, gate, requests, clock);
    final AskRosterMember ask = new AskRosterMember(rosters, gate, teams, asks, requests, requestEvents, clock);
    final ViewRosters view = new ViewRosters(rosters, teams, gate);
    final RosterTemplate template;

    /** 오픈 바리스타 하루 한 명뿐인 근무 규칙(마감은 있지만 필요 인원 0) — 바리스타 둘이면 사전 점검을 지난다. */
    final RosterTemplate light;

    RosterWorld() {
        people = java.util.stream.Stream.generate(UUID::randomUUID).limit(24).toList();
        Set<UUID> everyone = new HashSet<>(people);
        everyone.add(owner);
        teams.team(teamId, owner, everyone);
        template = RosterTemplate.create(teamId, owner, "카페 기본", RosterFixtures.cafe(), NOW);
        templates.insert(template);
        light = RosterTemplate.create(
                teamId,
                owner,
                "오픈만",
                RuleBook.of(
                        List.of(RosterFixtures.positions().getFirst()),
                        RosterFixtures.shifts().subList(0, 2),
                        List.of(
                                new Demand(RosterFixtures.OPEN, RosterFixtures.BARISTA, 1, 1),
                                new Demand(RosterFixtures.CLOSE, RosterFixtures.BARISTA, 0, 0)),
                        HolidayMode.WEEKEND,
                        null,
                        List.of()),
                NOW);
        templates.insert(light);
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

    /** 신청 받기 근무표 — 12월 1일부터 {@code days}일, 서울 시간대, 마감은 {@code deadline}. */
    NewRoster requestsRoster(UUID templateId, int days, Instant deadline, List<MemberInput> members) {
        return new NewRoster(
                "신청 근무표",
                DEC_1,
                DEC_1.plusDays(days - 1),
                RosterMode.REQUESTS,
                templateId,
                deadline,
                members,
                List.of(),
                null,
                null,
                null,
                "Asia/Seoul");
    }

    MemberInput barista(UUID userId) {
        return new MemberInput(userId, List.of(RosterFixtures.BARISTA), null);
    }

    /**
     * 바리스타 둘로 만들고 다듬기에 들어간 카페 근무표. 카페 규칙은 바리스타 둘로는 사전 점검을 지나지 못해 상태를 바로 심는다 — 칠하기·경고를
     * 보는 시험이 쓴다. 사전 점검으로 다듬기를 여는 길은 {@link #lightRoster}로 본다.
     */
    Roster editingRoster() {
        Roster roster = create.create(
                owner, teamId, december(List.of(barista(people.get(0)), barista(people.get(1))), List.of()));
        return seedEditing(roster);
    }

    /** 근무표의 상태를 바로 심는다(신청 받기 흐름은 아직 없다). */
    Roster seedStatus(Roster roster, RosterStatus status) {
        return rosters.locked(roster.id(), locked -> {
                    locked.updateStatus(status, NOW);
                    return locked.snapshot().roster();
                })
                .orElseThrow();
    }

    /** 만든 근무표를 사전 점검 없이 다듬기로 둔다(시험의 심기). */
    Roster seedEditing(Roster roster) {
        return rosters.locked(roster.id(), locked -> {
                    locked.updateStatus(RosterStatus.EDITING, NOW);
                    return locked.snapshot().roster();
                })
                .orElseThrow();
    }

    /** 오픈만 근무 규칙에 바리스타 둘 — 사전 점검을 지나 정상 길로 다듬기를 연다. 시간대 Asia/Seoul로 게시한다. */
    NewRoster lightRoster(List<UUID> baristas) {
        return new NewRoster(
                "12월 근무표",
                DEC_1,
                LocalDate.of(2026, 12, 31),
                RosterMode.DIRECT,
                light.id(),
                null,
                baristas.stream().map(this::barista).toList(),
                List.of());
    }
}
