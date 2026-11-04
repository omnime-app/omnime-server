package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
import com.jaeychoi.omnime.domain.roster.publish.RosterGuestConverted;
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
import com.jaeychoi.omnime.domain.roster.solve.ChooseRosterCandidate;
import com.jaeychoi.omnime.domain.roster.solve.GreedyRosterSolver;
import com.jaeychoi.omnime.domain.roster.solve.InMemoryRosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.solve.QueueRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveEvents;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveQueue;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveSettings;
import com.jaeychoi.omnime.domain.roster.solve.RunRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.StartRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.SweepRosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.solve.ViewRosterSolve;
import com.jaeychoi.omnime.domain.roster.swap.AnswerRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.CloseStaleRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.ExpireRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.InMemoryRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterBlocks;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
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
    final InMemoryRosterCalendar calendar = new InMemoryRosterCalendar();
    final List<RosterAnnouncement> announced = new ArrayList<>();
    final List<RosterMemberLeft> leftNotices = new ArrayList<>();
    final List<RosterGuestConverted> converted = new ArrayList<>();
    final RosterEvents events = new RosterEvents() {
        @Override
        public void announce(RosterAnnouncement announcement) {
            announced.add(announcement);
        }

        @Override
        public void memberLeft(RosterMemberLeft left) {
            leftNotices.add(left);
        }

        @Override
        public void guestConverted(RosterGuestConverted conversion) {
            converted.add(conversion);
        }
    };
    final InMemoryRosterSwaps swaps = new InMemoryRosterSwaps(rosters);
    /** 근무 바꾸기 알림 — "일:상태:요청". */
    final List<String> swapNotices = new ArrayList<>();

    final RosterSwapEvents swapEvents = new RosterSwapEvents() {
        @Override
        public void requested(Roster roster, RosterSwap swap) {
            swapNotices.add("requested:" + swap.status());
        }

        @Override
        public void awaitingApproval(Roster roster, RosterSwap swap) {
            swapNotices.add("approval:" + swap.status());
        }

        @Override
        public void applied(Roster roster, RosterSwap swap) {
            swapNotices.add("applied:" + swap.status());
        }

        @Override
        public void invited(Roster roster, RosterSwap swap, List<UUID> invitees) {
            swapNotices.add("invited:" + invitees.size());
        }

        @Override
        public void taken(Roster roster, RosterSwap swap) {
            swapNotices.add("taken:" + swap.status());
        }

        @Override
        public void allDeclined(Roster roster, RosterSwap swap) {
            swapNotices.add("allDeclined:" + swap.status());
        }

        @Override
        public void ownerAlerted(Roster roster, RosterSwap swap) {
            swapNotices.add("ownerAlerted:" + swap.status());
        }

        @Override
        public void closed(Roster roster, RosterSwap swap, UUID by) {
            swapNotices.add("closed:" + swap.status());
        }

        @Override
        public void shiftOwnerAlerted(Roster roster, UUID requesterId, LocalDate date, String shiftId) {
            swapNotices.add("shiftOwnerAlerted:" + date + ":" + shiftId);
        }
    };
    /** 차단 관계 — 어느 쪽이든. {@link #block}으로 건다. */
    final Map<UUID, Set<UUID>> blocked = new HashMap<>();

    final RosterBlocks blocks = userId -> blocked.getOrDefault(userId, Set.of());
    final CloseStaleRosterSwaps staleSwaps = new CloseStaleRosterSwaps(swaps, swapEvents);
    final EditRosterMembers members =
            new EditRosterMembers(rosters, gate, templates, limits, calendar, events, staleSwaps, clock);
    final SetRosterDayDemand dayDemand = new SetRosterDayDemand(rosters, gate, limits, clock);
    final StartRosterEditing start = new StartRosterEditing(rosters, gate, check, clock);
    final AssignRosterShifts assign = new AssignRosterShifts(rosters, gate, check, limits, clock);
    final DeleteRoster delete = new DeleteRoster(rosters, gate, calendar, staleSwaps, clock);
    final PublishRoster publish = new PublishRoster(rosters, gate, check, calendar, events, clock);
    final EditRosterCells editCells = new EditRosterCells(rosters, gate, check, publish, limits, clock);
    final ViewPublishedRoster published = new ViewPublishedRoster(gate, check, clock);
    final InMemoryRosterSolveRuns solveRuns = new InMemoryRosterSolveRuns();
    /** 대기열에 실린 계산 id — 차례대로. */
    final List<UUID> queued = new ArrayList<>();

    final RosterSolveQueue solveQueue = new RosterSolveQueue() {
        @Override
        public void enqueue(UUID runId) {
            queued.add(runId);
        }

        @Override
        public java.util.Optional<UUID> poll(java.time.Duration timeout) {
            return queued.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(queued.removeFirst());
        }
    };
    /** 계산 알림 — "결과:대안 수". */
    final List<String> solveNotices = new ArrayList<>();

    final RosterSolveEvents solveEvents =
            (roster, run, candidates) -> solveNotices.add(run.outcome() + ":" + candidates);
    final RosterSolveSettings solveSettings = RosterSolveSettings.defaults();
    final GreedyRosterSolver solver = new GreedyRosterSolver();
    final QueueRosterSolve queueSolve =
            new QueueRosterSolve(solveRuns, solveQueue, solveEvents, check, Runnable::run, solveSettings);
    final StartRosterSolve startSolve =
            new StartRosterSolve(rosters, gate, check, solveRuns, queueSolve, solveSettings, clock);
    final RunRosterSolve runSolve =
            new RunRosterSolve(rosters, solveRuns, solver, check, solveEvents, solveSettings, clock);
    final SweepRosterSolveRuns sweepSolve = new SweepRosterSolveRuns(solveRuns, solveQueue, solveSettings, clock);
    final ViewRosterSolve viewSolve = new ViewRosterSolve(rosters, gate, solveRuns, check);
    final ConvertRosterGuest convert =
            new ConvertRosterGuest(rosters, gate, templates, check, solveRuns, calendar, events, clock);
    final ChooseRosterCandidate choose = new ChooseRosterCandidate(rosters, gate, solveRuns, check, clock);
    final ViewRosterSwaps viewSwaps = new ViewRosterSwaps(rosters, gate, teams, check, swaps, blocks);
    final ListRosterCards cards =
            new ListRosterCards(rosters, teams, check, requests, solveRuns, swaps, clock, viewSwaps);
    final RequestRosterSwap requestSwap = new RequestRosterSwap(rosters, gate, check, swaps, blocks, swapEvents, clock);
    final AnswerRosterSwap answerSwap =
            new AnswerRosterSwap(rosters, gate, teams, check, swaps, blocks, publish, swapEvents, clock);
    final ExpireRosterSwaps expireSwaps = new ExpireRosterSwaps(rosters, swaps, swapEvents, clock);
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
        public void deadlineChanged(Roster roster, java.util.Collection<UUID> recipients) {
            recipients.forEach(user -> requestNotices.add("deadline:" + roster.requestDeadline() + ":" + user));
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
    final UpdateRoster update = new UpdateRoster(rosters, gate, userId -> 500, requestEvents, clock);
    final RosterRequestWindow window =
            new RosterRequestWindow(rosters, gate, teams, check, requests, requestEvents, queueSolve, clock);
    final AdvanceRosterRequests advance = new AdvanceRosterRequests(rosters, window, clock);
    final SubmitRosterRequest submit = new SubmitRosterRequest(rosters, teams, requests, clock);
    final ViewRosterRequests requestStatus = new ViewRosterRequests(rosters, gate, requests, clock);
    final AskRosterMember ask =
            new AskRosterMember(rosters, gate, teams, asks, requests, requestEvents, queueSolve, clock);
    final ViewRosters view = new ViewRosters(rosters, teams, gate);
    final RosterTemplate template;

    /** 오픈 바리스타 하루 한 명뿐인 근무 규칙(마감은 있지만 필요 인원 0) — 바리스타 둘이면 사전 점검을 지난다. */
    final RosterTemplate light;

    RosterWorld() {
        rosters.onPublish = solveRuns::pruneUnchosen;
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

    /** 두 사람을 차단 관계로 둔다 — 방향을 보지 않는다. */
    void block(UUID a, UUID b) {
        blocked.computeIfAbsent(a, any -> new HashSet<>()).add(b);
        blocked.computeIfAbsent(b, any -> new HashSet<>()).add(a);
    }

    /**
     * 이 근무표에서 그 회원의 근무 멤버 번호. 새로 넣은 멤버는 회원 번호와 다른 번호를 받는다 — 칸·신청·계산 결과를 회원으로 가리킬 때 쓴다.
     */
    UUID member(UUID rosterId, UUID userId) {
        return rosters.snapshot(rosterId)
                .flatMap(snapshot -> snapshot.memberOf(userId))
                .map(com.jaeychoi.omnime.domain.roster.RosterMember::memberId)
                .orElseThrow(() -> new IllegalStateException("not a member of roster " + rosterId + ": " + userId));
    }

    /** 칸·신청의 근무 멤버 번호가 가리키는 회원 번호 — 칸을 회원으로 읽는 시험이 쓴다. */
    UUID accountOf(UUID memberId) {
        return rosters.accountOfMember(memberId)
                .orElseThrow(() -> new IllegalStateException("no roster member " + memberId));
    }

    /** 이 칸(근무 멤버 번호)이 그 회원의 것인가. */
    boolean isAccount(UUID memberId, UUID userId) {
        return rosters.accountOfMember(memberId).map(userId::equals).orElse(false);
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

    /** 대기열의 계산을 모두 돌린다(워커 대신). */
    void drainSolves() {
        while (!queued.isEmpty()) {
            runSolve.run(queued.removeFirst());
        }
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
