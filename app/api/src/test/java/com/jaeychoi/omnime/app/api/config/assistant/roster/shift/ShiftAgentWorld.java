package com.jaeychoi.omnime.app.api.config.assistant.roster.shift;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.URI;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantVisibility;
import com.jaeychoi.omnime.app.api.config.assistant.AutoApply;
import com.jaeychoi.omnime.app.api.config.assistant.LastingActionFailures;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.InMemoryPendingActionStore;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.shift.CategoryShiftType;
import com.jaeychoi.omnime.domain.category.shift.InMemoryCategoryShiftTypes;
import com.jaeychoi.omnime.domain.category.shift.ListCategoryShiftTypes;
import com.jaeychoi.omnime.domain.category.shift.ReplaceCategoryShiftTypes;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.ScheduledShift;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.overtime.InMemoryShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.overtime.RecordShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.shift.CreateShiftSchedules;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategory;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDay;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDayKey;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDays;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftScheduleBatch;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeRef;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.SaveNewSchedules;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InMemoryAutomationSettings;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 근무 에이전트의 개인 근무·연장 도구가 도는 세계 — 앱과 같은 유스케이스(근무 넣기·근무 시간대 저장·연장 남기기·일정 지우기)를 메모리 저장소로
 * 조립한다. 근무 종류 ‘근무’(D·E·N)와 ‘편의점’(오픈), 모임 ‘카페팀’의 근무 하나를 둔다. 시간대는 서울이다.
 */
final class ShiftAgentWorld {
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 2026-11-03(화) 17:15 서울. */
    static final Instant NOW = Instant.parse("2026-11-03T08:15:00Z");

    /** 바꿀 수 있는 시계. */
    static final class MovableClock extends Clock {
        private Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        void set(Instant at) {
            now = at;
        }

        void seoul(String local) {
            now = java.time.LocalDateTime.parse(local).atZone(SEOUL).toInstant();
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
    final UUID me = UUID.randomUUID();
    final UUID other = UUID.randomUUID();
    final UUID teamId = UUID.randomUUID();
    final UUID rosterId = UUID.randomUUID();
    final UUID conversation = UUID.randomUUID();

    final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    final InMemoryScheduleCategoryRepository categoryRepository = new InMemoryScheduleCategoryRepository();
    final InMemoryCategoryShiftTypes categoryShiftTypes = new InMemoryCategoryShiftTypes();
    final InMemoryShiftOvertimes overtimes = new InMemoryShiftOvertimes(schedules);
    final InMemoryPendingActionStore store = new InMemoryPendingActionStore();
    final InMemoryAutomationSettings settings = new InMemoryAutomationSettings();
    final InMemoryConversationRefs refs = new InMemoryConversationRefs();
    final Map<UUID, ScheduledShift> teamShifts = new HashMap<>();

    final ScheduleCategory work;
    final ScheduleCategory store24;
    final ShiftTypes shiftTypes;
    final CreateShiftSchedules createShifts;
    final RecordShiftOvertime recordOvertime;
    final PendingActions actions;
    final ToolGate toolGate;
    final ShiftDesk desk;
    int batchLimit = 62;

    ShiftAgentWorld() {
        this(62);
    }

    ShiftAgentWorld(int limit) {
        batchLimit = limit;
        work = categoryRepository.save(ScheduleCategory.createUserCategory(me, "근무", "#2563EB", CategoryType.SHIFT, 5));
        store24 = categoryRepository.save(
                ScheduleCategory.createUserCategory(other, "편의점", "#16A34A", CategoryType.SHIFT, 6));
        categoryShiftTypes.replace(
                work.id(),
                List.of(
                        type("데이", "D", "07:00", "15:00", 60),
                        type("이브닝", "E", "14:00", "22:00", 30),
                        type("나이트", "N", "23:00", "07:00", 60)));
        shiftTypes = new ShiftTypes() {
            @Override
            public Set<UUID> shiftCategoryIds(UUID userId) {
                return categoryRepository.findAllByUserId(userId).stream()
                        .filter(category -> category.type() == CategoryType.SHIFT)
                        .map(ScheduleCategory::id)
                        .collect(Collectors.toSet());
            }

            @Override
            public Optional<ShiftCategory> shiftCategory(UUID userId, UUID categoryId) {
                return categoryRepository
                        .findByIdAndUserId(categoryId, userId)
                        .filter(category -> category.type() == CategoryType.SHIFT)
                        .map(category -> new ShiftCategory(
                                category.id(),
                                category.name(),
                                categoryShiftTypes.findByCategoryId(category.id()).stream()
                                        .map(type -> new ShiftTypeRef(
                                                type.id(),
                                                type.name(),
                                                type.code(),
                                                type.start(),
                                                type.end(),
                                                type.breakMinutes(),
                                                type.color()))
                                        .toList()));
            }
        };
        ShiftDays shiftDays = (typeIds, from, to) -> schedules.saved().stream()
                .filter(schedule -> schedules.findById(schedule.id()).isPresent())
                .map(Schedule::personalShift)
                .filter(shift -> shift != null && typeIds.contains(shift.typeId()))
                .filter(shift -> !shift.date().isBefore(from) && !shift.date().isAfter(to))
                .map(shift -> new ShiftDayKey(shift.typeId(), shift.date()))
                .collect(Collectors.toSet());
        createShifts = new CreateShiftSchedules(
                (userId, categoryId) -> {
                    if (categoryRepository.findByIdAndUserId(categoryId, userId).isEmpty()) {
                        throw new com.jaeychoi.omnime.domain.category.CategoryNotFoundException(categoryId);
                    }
                },
                shiftTypes,
                shiftDays,
                new SaveNewSchedules(schedules, RecordScheduleEdit.none()),
                new ShiftBatchLimit(limit));
        recordOvertime = new RecordShiftOvertime(schedules, overtimes, clock);
        Rosters rosters = (Rosters) Proxy.newProxyInstance(
                Rosters.class.getClassLoader(), new Class<?>[] {Rosters.class}, (proxy, method, args) -> {
                    if (method.getName().equals("shiftsOfSchedules")) {
                        Map<UUID, ScheduledShift> found = new HashMap<>();
                        for (Object id : (Collection<?>) args[0]) {
                            Optional.ofNullable(teamShifts.get((UUID) id))
                                    .ifPresent(shift -> found.put((UUID) id, shift));
                        }
                        return found;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        PendingActions[] holder = new PendingActions[1];
        RosterDesk rosterDesk = new RosterDesk(
                userId -> me.equals(userId) ? List.of(new RosterDesk.TeamLabel(teamId, "카페팀")) : List.of(),
                null,
                rosters,
                null,
                null,
                null,
                userId -> SEOUL,
                () -> holder[0],
                json,
                clock);
        desk = new ShiftDesk(shiftTypes, schedules, rosters, rosterDesk);
        AutoApply autoApply = new AutoApply(new GetAutomationSettings(
                InMemoryUsers.with(new User(me, Nickname.of("나"), SEOUL), new User(other, Nickname.of("남"), SEOUL)),
                settings));
        List<ActionHandler> handlers = new ArrayList<>(List.of(
                new ProposeShiftsTool(
                        desk,
                        shiftDays,
                        createShifts,
                        new DeleteSchedule(schedules),
                        new ShiftBatchLimit(limit),
                        autoApply),
                new ProposeShiftTypesTool(
                        desk,
                        new ListCategoryShiftTypes(categoryRepository, categoryShiftTypes),
                        new ReplaceCategoryShiftTypes(categoryRepository, categoryShiftTypes)),
                new ProposeShiftOvertimeTool(desk, recordOvertime, overtimes, autoApply, clock)));
        List<AgentTool> tools =
                new ArrayList<>(List.of(new ListShiftTypesTool(desk), new GetShiftTotalsTool(desk, overtimes, clock)));
        handlers.stream().map(AgentTool.class::cast).forEach(tools::add);
        handlers.add(new RosterDesk.ChoiceCards());
        actions = new PendingActions(
                store, handlers, clock, Duration.ofHours(24), new LastingActionFailures(), Duration.ofDays(7));
        holder[0] = actions;
        toolGate = new ToolGate(
                tools,
                refs,
                AssistantVisibility.of(
                        null, null, null, store, null, null, null, null, rosters, null, null, shiftTypes),
                call -> {},
                json);
    }

    private static CategoryShiftType type(String name, String code, String start, String end, int breakMinutes) {
        return CategoryShiftType.of(
                null, name, code, LocalTime.parse(start), LocalTime.parse(end), breakMinutes, null, null);
    }

    // ---- 근무 ----

    UUID typeId(String code) {
        return categoryShiftTypes.findByCategoryId(work.id()).stream()
                .filter(type -> type.code().equals(code))
                .findFirst()
                .orElseThrow()
                .id();
    }

    /** 내 근무 하나를 앱의 근무 넣기로 넣는다. */
    Schedule shift(String date, String code) {
        return createShifts
                .create(
                        me,
                        new ShiftScheduleBatch(
                                work.id(),
                                SEOUL.getId(),
                                null,
                                null,
                                null,
                                List.of(),
                                List.of(new ShiftDay(LocalDate.parse(date), typeId(code), null, null))))
                .created()
                .getFirst();
    }

    /** 모임 ‘카페팀’ 근무표가 나에게 배정한 근무 — 그 멤버의 일정이다. 근무 규칙의 휴게는 30분. */
    Schedule teamShift(UUID owner, String date, String start, String end) {
        LocalDate day = LocalDate.parse(date);
        ShiftType open = ShiftType.of("open", "오픈", "O", LocalTime.parse(start), LocalTime.parse(end), 30, null, null);
        Schedule schedule = schedules.save(Schedule.create(
                        owner,
                        new NewSchedule(
                                "카페팀 · 오픈",
                                null,
                                open.startOn(day).atZone(SEOUL).toOffsetDateTime(),
                                open.endOn(day).atZone(SEOUL).toOffsetDateTime(),
                                false,
                                SEOUL.getId(),
                                null,
                                null,
                                null,
                                List.of(),
                                ScheduleRecurrence.NONE,
                                null,
                                ExternalCalendarLink.none(),
                                List.of()))
                .asShiftOf(rosterId));
        teamShifts.put(
                schedule.id(),
                new ScheduledShift(schedule.id(), rosterId, teamId, "11월 근무표", open, null, owner, owner, day));
        return schedule;
    }

    // ---- 부르기 ----

    ToolResult call(String said, String tool, String arguments) {
        return call(contextOf(said, List.of()), tool, arguments);
    }

    ToolResult callWithPhoto(String said, String tool, String arguments) {
        return call(contextOf(said, List.of(URI.create("https://example.invalid/photo.jpg"))), tool, arguments);
    }

    private ToolResult call(ToolContext context, String tool, String arguments) {
        try {
            return toolGate.call(AssistantAgents.ROSTER, context, new ToolCall("c1", tool, json.readTree(arguments)));
        } catch (IOException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    JsonNode json(ToolResult result) {
        try {
            return json.readTree(result.content());
        } catch (IOException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    private UUID lastRequest;

    /** 요청 id는 서버가 받은 때로 만든다(UUIDv7) — 연장 도구가 "말한 때"로 읽는다. */
    private ToolContext contextOf(String said, List<URI> images) {
        lastRequest = UuidV7.generate(clock.instant());
        ToolContext context = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), conversation, "roster")
                .forTurn(said, Optional.of("text"), Optional.of(lastRequest));
        return images.isEmpty() ? context : context.withImages(images);
    }

    List<PendingAction> cards() {
        return store.ofRequests(me, List.of(lastRequest));
    }

    PendingAction card() {
        List<PendingAction> found = cards();
        if (found.size() != 1) {
            throw new AssertionError("expected one card but got " + found.size());
        }
        return found.getFirst();
    }

    JsonNode shown(PendingAction card) {
        return card.payload().path("shown");
    }

    PendingAction confirm(PendingAction card, String input) {
        try {
            return actions.confirm(me, card.id(), json.readTree(input));
        } catch (IOException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    String ref(com.jaeychoi.omnime.domain.assistant.ref.EntityKind kind, UUID id) {
        return refs.register(conversation, me, kind, id);
    }

    void automatic() {
        settings.save(new AutomationSettings(me, AutomationMode.AUTOMATIC, Map.of(), 0.85));
    }

    /** 살아 있는 내 근무. */
    List<Schedule> myShifts() {
        return schedules.saved().stream()
                .map(Schedule::id)
                .distinct()
                .map(schedules::findById)
                .flatMap(Optional::stream)
                .filter(schedule -> schedule.userId().equals(me))
                .filter(schedule -> schedule.personalShift() != null)
                .toList();
    }
}
