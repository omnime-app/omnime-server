package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantVisibility;
import com.jaeychoi.omnime.app.api.config.assistant.AutoApply;
import com.jaeychoi.omnime.app.api.config.assistant.DismissCardTool;
import com.jaeychoi.omnime.app.api.config.assistant.LastingActionFailures;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterConfirmTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterRuleConfirmTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionBackTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionCards;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionDesk;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionSetTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionStartTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessions;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationDrafts;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.InMemoryPendingActionStore;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InMemoryRosterTemplates;
import com.jaeychoi.omnime.domain.roster.InMemoryRosters;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.ask.InMemoryRosterAsks;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.manage.AssignRosterShifts;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.ConvertRosterGuest;
import com.jaeychoi.omnime.domain.roster.manage.CreateRoster;
import com.jaeychoi.omnime.domain.roster.manage.DayChange;
import com.jaeychoi.omnime.domain.roster.manage.DeleteRoster;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterCells;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.roster.manage.MemberInput;
import com.jaeychoi.omnime.domain.roster.manage.NewRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.manage.StartRosterEditing;
import com.jaeychoi.omnime.domain.roster.manage.UpdateRoster;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.publish.InMemoryRosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.publish.RosterAnnouncement;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.roster.publish.RosterGuestConverted;
import com.jaeychoi.omnime.domain.roster.request.InMemoryRosterRequests;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestEvents;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestWindow;
import com.jaeychoi.omnime.domain.roster.request.SubmitRosterRequest;
import com.jaeychoi.omnime.domain.roster.request.ViewRosterRequests;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.solve.InMemoryRosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.solve.QueueRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveQueue;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveSettings;
import com.jaeychoi.omnime.domain.roster.solve.StartRosterSolve;
import com.jaeychoi.omnime.domain.roster.swap.AnswerRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.CloseStaleRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.InMemoryRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterBlocks;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.domain.roster.template.ListRosterTemplates;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.SaveRosterTemplate;
import com.jaeychoi.omnime.domain.roster.view.ListRosterCards;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InMemoryAutomationSettings;

/**
 * 근무 에이전트 도구 시험의 한 자리 — 실제 근무표 유스케이스를 인메모리 저장소로 엮고, 도구는 관문을 지나 부른다(모델은 없다).
 *
 * <p>모임 "카페팀"(모임장 + 멤버 9명). 근무 규칙: 바리스타·캐셔, 오픈 07~15 · 마감 15~23, 반드시: 휴식 11시간 · 하루 한 근무, 필요 인원 0.
 *
 * <ul>
 *   <li>{@link #published} — 12월 1~14일, 직접 배정, 게시됨(서울). 민지 12일 오픈, 서연 12일 마감, 도윤 11일 마감(12일 오픈이면 휴식
 *       8시간), 하은 9일 오픈. 준호·민수는 쉰다, 유나는 캐셔만, 소라는 12일 "안 돼요". 지수는 모임 멤버지만 근무하지 않는다.
 *   <li>{@link #requesting} — 12월 15~28일, 신청 받는 중(마감 12월 1일 09:00 서울), 같은 멤버.
 * </ul>
 */
final class RosterAgentWorld {
    static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    static final String OPEN = "open";
    static final String CLOSE = "close";
    static final String BARISTA = "barista";
    static final String CASHIER = "cashier";

    /** 바꿀 수 있는 시계. */
    static final class MovableClock extends Clock {
        private Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        void set(Instant at) {
            now = at;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    final MovableClock clock = new MovableClock(NOW);
    final ObjectMapper json = new ObjectMapper();
    final UUID teamId = UUID.randomUUID();
    final UUID owner = UUID.randomUUID();
    final List<UUID> people = Stream.generate(UUID::randomUUID).limit(9).toList();
    final UUID minji = people.get(0);
    final UUID seoyeon = people.get(1);
    final UUID doyun = people.get(2);
    final UUID junho = people.get(3);
    final UUID yuna = people.get(4);
    final UUID sora = people.get(5);
    final UUID haeun = people.get(6);
    final UUID minsu = people.get(7);
    /** 모임 멤버지만 근무하지 않는다. */
    final UUID jisu = people.get(8);

    final Map<UUID, String> names = new LinkedHashMap<>();
    final FixedRosterTeams teams = new FixedRosterTeams();
    final InMemoryRosters rosters = new InMemoryRosters();
    final InMemoryRosterTemplates templates = new InMemoryRosterTemplates();
    final InMemoryRosterRequests requests = new InMemoryRosterRequests();
    final InMemoryRosterAsks asks = new InMemoryRosterAsks();
    final InMemoryRosterSwaps swaps = new InMemoryRosterSwaps(rosters);
    final InMemoryRosterCalendar calendar = new InMemoryRosterCalendar();
    final InMemoryRosterSolveRuns solveRuns = new InMemoryRosterSolveRuns();
    final RosterLimits limits = new RosterLimits(20, 1240, 62);
    final RosterGate gate = new RosterGate(rosters, teams);
    final CheckRoster check = new CheckRoster(rosters, gate, (from, to) -> Set.of(), requests);

    final List<RosterAnnouncement> announced = new ArrayList<>();
    final List<RosterGuestConverted> converted = new ArrayList<>();
    final RosterEvents events = new RosterEvents() {
        @Override
        public void announce(RosterAnnouncement announcement) {
            announced.add(announcement);
        }

        @Override
        public void guestConverted(RosterGuestConverted conversion) {
            converted.add(conversion);
        }
    };
    final List<String> swapNotices = new ArrayList<>();
    final RosterSwapEvents swapEvents = new RosterSwapEvents() {
        @Override
        public void requested(Roster roster, RosterSwap swap) {
            swapNotices.add("requested");
        }

        @Override
        public void applied(Roster roster, RosterSwap swap) {
            swapNotices.add("applied");
        }

        @Override
        public void shiftOwnerAlerted(Roster roster, UUID requesterId, LocalDate date, String shiftId) {
            swapNotices.add("shiftOwnerAlerted:" + date);
        }
    };
    final List<String> requestNotices = new ArrayList<>();
    final RosterRequestEvents requestEvents = new RosterRequestEvents() {
        @Override
        public void opened(Roster roster, Collection<UUID> recipients) {}

        @Override
        public void due(Roster roster, Collection<UUID> recipients) {}

        @Override
        public void reminded(Roster roster, LocalDate day, Collection<UUID> recipients) {
            recipients.forEach(user -> requestNotices.add("reminded:" + names.get(user)));
        }

        @Override
        public void deadlineChanged(Roster roster, Collection<UUID> recipients) {
            requestNotices.add("deadline:" + roster.requestDeadline());
        }

        @Override
        public void asked(Roster roster, RosterAsk ask) {
            requestNotices.add("asked:" + names.get(ask.userId()));
        }

        @Override
        public void answered(Roster roster, RosterAsk ask) {}
    };
    final Map<UUID, Set<UUID>> blocked = new HashMap<>();
    final RosterBlocks blocks = userId -> blocked.getOrDefault(userId, Set.of());
    final List<UUID> queued = new ArrayList<>();
    final RosterSolveQueue solveQueue = new RosterSolveQueue() {
        @Override
        public void enqueue(UUID runId) {
            queued.add(runId);
        }

        @Override
        public Optional<UUID> poll(Duration timeout) {
            return Optional.empty();
        }
    };

    final CloseStaleRosterSwaps staleSwaps = new CloseStaleRosterSwaps(swaps, swapEvents);
    final PublishRoster publish = new PublishRoster(rosters, gate, check, calendar, events, clock);
    final EditRosterCells editCells = new EditRosterCells(rosters, gate, check, publish, limits, clock);
    final AssignRosterShifts assign = new AssignRosterShifts(rosters, gate, check, limits, clock);
    final CreateRoster create = new CreateRoster(rosters, templates, teams, limits, userId -> 500, clock);
    final ViewRosters viewRosters = new ViewRosters(rosters, teams, gate);
    final ViewPublishedRoster viewPublished = new ViewPublishedRoster(gate, check, clock);
    final ViewRosterSwaps viewSwaps = new ViewRosterSwaps(rosters, gate, teams, check, swaps, blocks);
    final ListRosterCards cards =
            new ListRosterCards(rosters, teams, check, requests, solveRuns, swaps, clock, viewSwaps);
    final RequestRosterSwap requestSwap = new RequestRosterSwap(rosters, gate, check, swaps, blocks, swapEvents, clock);
    final AnswerRosterSwap answerSwap =
            new AnswerRosterSwap(rosters, gate, teams, check, swaps, blocks, publish, swapEvents, clock);
    final RosterSolveSettings solveSettings = RosterSolveSettings.defaults();
    final QueueRosterSolve queueSolve = new QueueRosterSolve(
            solveRuns, solveQueue, (roster, run, found) -> {}, check, Runnable::run, solveSettings);
    final StartRosterSolve startSolve =
            new StartRosterSolve(rosters, gate, check, solveRuns, queueSolve, solveSettings, clock);
    final RosterRequestWindow window =
            new RosterRequestWindow(rosters, gate, teams, check, requests, requestEvents, queueSolve, clock);
    final SubmitRosterRequest submit = new SubmitRosterRequest(rosters, teams, requests, clock);
    final ViewRosterRequests requestStatus = new ViewRosterRequests(rosters, gate, requests, clock);
    final AskRosterMember ask =
            new AskRosterMember(rosters, gate, teams, asks, requests, requestEvents, queueSolve, clock);
    final UpdateRoster update = new UpdateRoster(rosters, gate, userId -> 500, requestEvents, clock);
    final DeleteRoster delete = new DeleteRoster(rosters, gate, calendar, staleSwaps, clock);
    final EditRosterMembers members =
            new EditRosterMembers(rosters, gate, templates, limits, calendar, events, staleSwaps, clock);
    final ConvertRosterGuest convert =
            new ConvertRosterGuest(rosters, gate, templates, check, solveRuns, calendar, events, clock);

    final StartRosterEditing startEditing = new StartRosterEditing(rosters, gate, check, clock);
    final ListRosterTemplates listTemplates = new ListRosterTemplates(templates, teams);
    final SaveRosterTemplate saveTemplate = new SaveRosterTemplate(templates, teams, clock);
    /** 공휴일 — 시험이 넣는다. */
    final Set<LocalDate> holidays = new HashSet<>();

    final InMemoryConversationDrafts drafts = new InMemoryConversationDrafts(clock);
    final RosterSessions sessions = new RosterSessions(drafts, Duration.ofHours(24));
    final RosterSessionDesk sessionDesk;

    final InMemoryPendingActionStore store = new InMemoryPendingActionStore();
    final InMemoryAutomationSettings settings = new InMemoryAutomationSettings();
    final InMemoryConversationRefs refs = new InMemoryConversationRefs();
    final UUID conversation = UUID.randomUUID();
    final RosterDesk desk;
    final PendingActions actions;
    final ToolGate toolGate;
    final ProposeRosterRequestTool requestTool;
    /** 관문에 든 도구 — 맡기기 시험이 같은 도구에 맡기기 도구를 더한다. */
    final List<AgentTool> tools;

    final Roster published;
    final Roster requesting;

    RosterAgentWorld() {
        List.of("민지", "서연", "도윤", "준호", "유나", "소라", "하은", "민수", "지수")
                .forEach(name -> names.put(people.get(names.size()), name));
        names.put(owner, "모임장");
        Set<UUID> everyone = new HashSet<>(people);
        everyone.add(owner);
        teams.team(teamId, owner, everyone);
        PendingActions[] holder = new PendingActions[1];
        desk = new RosterDesk(
                userId -> List.of(new RosterDesk.TeamLabel(teamId, "카페팀")),
                cards,
                rosters,
                teams,
                ids -> {
                    Map<UUID, String> found = new LinkedHashMap<>();
                    ids.forEach(id -> found.put(id, names.get(id)));
                    return found;
                },
                blocks,
                userId -> SEOUL,
                () -> holder[0],
                json,
                clock);
        AutoApply autoApply = new AutoApply(new GetAutomationSettings(
                InMemoryUsers.with(people.stream()
                        .map(id -> new User(id, Nickname.of(names.get(id)), SEOUL))
                        .toArray(User[]::new)),
                settings));
        tools = new ArrayList<>(List.of(
                new ListRostersTool(desk),
                new ListMyShiftsTool(desk, viewPublished, clock),
                new GetRosterDayTool(desk, viewPublished),
                new GetRosterStatusTool(desk, viewRosters, check, requestStatus, viewSwaps, viewPublished, ask),
                new ListRosterCandidatesTool(desk, check),
                new GetRosterRequestsTool(desk, requestStatus, submit),
                new ListMyRosterSwapsTool(desk, viewSwaps, ask),
                new ListRosterSwapApprovalsTool(desk, viewSwaps),
                new ListSwapCandidatesTool(desk, viewPublished, requestSwap)));
        sessionDesk = new RosterSessionDesk(
                desk,
                sessions,
                teams,
                listTemplates,
                rosters,
                (from, to) -> holidays.stream()
                        .filter(day -> !day.isBefore(from) && !day.isAfter(to))
                        .collect(java.util.stream.Collectors.toSet()),
                limits);
        tools.add(new RosterSessionStartTool(sessionDesk));
        tools.add(new RosterSessionSetTool(sessionDesk));
        tools.add(new RosterSessionBackTool(sessionDesk));
        List<ActionHandler> handlers = new ArrayList<>(List.of(
                requestTool = new ProposeRosterRequestTool(desk, submit, autoApply),
                new ProposeRosterCellsTool(desk, viewRosters, viewPublished, editCells, check),
                new ProposeRosterActionTool(
                        desk, requestStatus, window, startSolve, check, publish, delete, viewPublished, clock),
                new ProposeRosterDeadlineTool(desk, requestStatus, update, clock),
                new ProposeRosterAskTool(desk, viewRosters, check, ask),
                new ProposeRosterGuestTool(desk, viewRosters, members, limits),
                new ProposeRosterGuestConversionTool(desk, viewRosters, convert),
                new ProposeRosterSwapDecisionTool(desk, viewSwaps, answerSwap),
                new ProposeRosterSwapTool(desk, viewPublished, requestSwap),
                new ProposeRosterSwapAnswerTool(desk, viewSwaps, answerSwap),
                new ProposeRosterAskAnswerTool(desk, ask, clock),
                new ProposeRosterOwnerAlertTool(desk, viewPublished, requestSwap, viewSwaps, answerSwap),
                new RosterRuleConfirmTool(sessionDesk, saveTemplate),
                new RosterConfirmTool(sessionDesk, create, check, window, startEditing, Supplier::get)));
        handlers.stream().map(AgentTool.class::cast).forEach(tools::add);
        handlers.add(new RosterDesk.ChoiceCards());
        handlers.add(new GetRosterStatusTool.OverviewCards());
        handlers.addAll(RosterSessionCards.all());
        actions = new PendingActions(
                store, handlers, clock, Duration.ofHours(24), new LastingActionFailures(), Duration.ofDays(7));
        holder[0] = actions;
        tools.add(new DismissCardTool(null, null, () -> actions));
        toolGate = new ToolGate(
                tools,
                refs,
                AssistantVisibility.of(null, null, null, store, null, null, null, null, rosters, teams, viewSwaps),
                call -> {},
                json);
        published = publishedRoster();
        requesting = requestingRoster();
    }

    // ---- 부르기 ----

    /** 그 사람의 대화에서 도구 하나를 부른다. */
    ToolResult call(UUID userId, String said, String tool, String arguments) {
        try {
            return toolGate.call(
                    AssistantAgents.ROSTER,
                    contextOf(userId, said),
                    new ToolCall("c1", tool, json.readTree(arguments)));
        } catch (IOException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    /** 한 턴 — 같은 턴에서 여러 도구를 부를 때(오염 표시가 이어진다). */
    ToolContext turn(UUID userId, String said) {
        return contextOf(userId, said);
    }

    /** 그 턴에서 도구 하나를 부른다. */
    ToolResult call(ToolContext turn, String tool, String arguments) {
        try {
            return toolGate.call(AssistantAgents.ROSTER, turn, new ToolCall("c1", tool, json.readTree(arguments)));
        } catch (IOException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    /** 도구 결과의 글(알림 칸 + {@code items}). */
    JsonNode json(ToolResult result) {
        try {
            return json.readTree(result.content());
        } catch (IOException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    private final Map<UUID, UUID> lastRequest = new HashMap<>();

    private ToolContext contextOf(UUID userId, String said) {
        UUID requestId = UUID.randomUUID();
        lastRequest.put(userId, requestId);
        return ToolContext.root(AgentPrincipal.of(userId, AgentChannel.APP), conversation, "roster")
                .forTurn(said, Optional.of("text"), Optional.of(requestId));
    }

    /** 그 사람의 마지막 부르기가 남긴 카드들. */
    List<PendingAction> cards(UUID userId) {
        return store.ofRequests(userId, List.of(lastRequest.get(userId)));
    }

    PendingAction card(UUID userId) {
        List<PendingAction> found = cards(userId);
        if (found.size() != 1) {
            throw new AssertionError("expected one card but got " + found.size());
        }
        return found.getFirst();
    }

    JsonNode shown(PendingAction card) {
        return card.payload().path("shown");
    }

    PendingAction confirm(UUID userId, PendingAction card, String input) {
        try {
            return actions.confirm(userId, card.id(), json.readTree(input));
        } catch (IOException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    /** 도구가 내준 참조(r1·w1)를 그 대화에 미리 등록한다. */
    String ref(UUID userId, EntityKind kind, UUID id) {
        return refs.register(conversation, userId, kind, id);
    }

    void automatic(UUID userId) {
        settings.save(new AutomationSettings(userId, AutomationMode.AUTOMATIC, Map.of(), 0.85));
    }

    void block(UUID a, UUID b) {
        blocked.computeIfAbsent(a, any -> new HashSet<>()).add(b);
        blocked.computeIfAbsent(b, any -> new HashSet<>()).add(a);
    }

    // ---- 근무표 ----

    private RosterTemplate cafeRules;

    /** 근무 규칙 "카페 기본" — 두 근무표가 같은 것을 쓴다. */
    RosterTemplate template() {
        if (cafeRules != null) {
            return cafeRules;
        }
        RuleBook rules = RuleBook.of(
                List.of(new Position(BARISTA, "바리스타", "바"), new Position(CASHIER, "캐셔", "캐")),
                List.of(
                        ShiftType.of(OPEN, "오픈", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, null, "blue"),
                        ShiftType.of(CLOSE, "마감", "E", LocalTime.of(15, 0), LocalTime.of(23, 0), 60, null, "orange")),
                List.of(new Demand(OPEN, BARISTA, 0, 0), new Demand(CLOSE, BARISTA, 0, 0)),
                HolidayMode.WEEKEND,
                List.of(
                        new Condition(ConditionType.MIN_REST_HOURS, 11, true),
                        new Condition(ConditionType.ONE_SHIFT_PER_DAY, null, true)),
                List.of());
        cafeRules = RosterTemplate.create(teamId, owner, "카페 기본", rules, NOW);
        templates.insert(cafeRules);
        return cafeRules;
    }

    /** 이 근무표에서 그 회원의 근무 멤버 번호 — 칸·신청은 근무 멤버 번호로 든다(새로 넣은 멤버는 회원 번호와 다르다). */
    UUID member(UUID rosterId, UUID userId) {
        return rosters.snapshot(rosterId)
                .flatMap(snapshot -> snapshot.memberOf(userId))
                .map(com.jaeychoi.omnime.domain.roster.RosterMember::memberId)
                .orElseThrow(() -> new IllegalStateException("not a member of roster " + rosterId + ": " + userId));
    }

    /** 이 칸·신청(근무 멤버 번호)이 그 회원의 것인가. */
    boolean isAccount(UUID memberId, UUID userId) {
        return rosters.accountOfMember(memberId).map(userId::equals).orElse(false);
    }

    private List<MemberInput> members() {
        return List.of(
                new MemberInput(minji, List.of(BARISTA), null),
                new MemberInput(seoyeon, List.of(BARISTA), null),
                new MemberInput(doyun, List.of(BARISTA), null),
                new MemberInput(junho, List.of(BARISTA), null),
                new MemberInput(yuna, List.of(CASHIER), null),
                new MemberInput(sora, List.of(BARISTA), null),
                new MemberInput(haeun, List.of(BARISTA), null),
                new MemberInput(minsu, List.of(BARISTA), null),
                new MemberInput(owner, List.of(BARISTA), null));
    }

    private Roster publishedRoster() {
        Roster created = create.create(
                owner,
                teamId,
                new NewRoster(
                        "12월 앞 근무표",
                        DEC_1,
                        DEC_1.plusDays(13),
                        RosterMode.DIRECT,
                        template().id(),
                        null,
                        members(),
                        List.of()));
        rosters.locked(created.id(), locked -> {
            locked.updateStatus(RosterStatus.EDITING, NOW);
            return true;
        });
        assign.replaceDays(
                owner,
                created.id(),
                List.of(
                        paint(minji, DEC_1.plusDays(11), OPEN),
                        paint(seoyeon, DEC_1.plusDays(11), CLOSE),
                        paint(doyun, DEC_1.plusDays(10), CLOSE),
                        paint(haeun, DEC_1.plusDays(8), OPEN)));
        requests.replace(
                created.id(),
                new MemberRequest(
                        member(created.id(), sora),
                        List.of(new RequestDay(DEC_1.plusDays(11), RequestKind.UNAVAILABLE, null)),
                        null,
                        null,
                        NOW),
                NOW);
        publish.publish(
                owner,
                created.id(),
                "Asia/Seoul",
                check.warnings(owner, created.id()).openWarnings());
        announced.clear();
        return rosters.find(created.id()).orElseThrow();
    }

    private Roster requestingRoster() {
        Roster created = create.create(
                owner,
                teamId,
                new NewRoster(
                        "12월 뒤 근무표",
                        DEC_1.plusDays(14),
                        DEC_1.plusDays(27),
                        RosterMode.REQUESTS,
                        template().id(),
                        Instant.parse("2026-12-01T00:00:00Z"),
                        members(),
                        List.of(),
                        null,
                        null,
                        null,
                        "Asia/Seoul"));
        window.open(owner, created.id());
        return rosters.find(created.id()).orElseThrow();
    }

    static DayChange paint(UUID userId, LocalDate date, String shiftId) {
        return new DayChange(userId, date, List.of(new DayChange.ShiftChoice(shiftId, BARISTA, false)));
    }
}
