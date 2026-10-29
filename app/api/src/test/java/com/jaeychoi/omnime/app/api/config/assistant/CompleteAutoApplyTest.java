package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentLimits;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.InMemoryPendingActionStore;
import com.jaeychoi.omnime.domain.assistant.action.ActionFailures;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.together.CheckOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InMemoryAutomationSettings;

/**
 * 완료 체크의 바로 하기 — 나 혼자 쓰는 할 일만이다. 함께하는 사람이 있는 할 일은 한 사람의 체크가 모두의 완료라 확신이 높아도 카드다. 사람마다
 * 체크하는 함께하는 챌린지는 나에게만 닿는다.
 */
class CompleteAutoApplyTest {
    private static final AgentDefinition SCHEDULE = new AgentDefinition(
            "schedule", "agent-schedule", Set.of("propose_complete"), new AgentLimits(5, 4, 8, 4000), true);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-11-02T09:00:00+09:00");

    private final ObjectMapper json = new ObjectMapper();
    private final InMemoryConversationRefs refs = new InMemoryConversationRefs();
    private final InMemoryPendingActionStore store = new InMemoryPendingActionStore();
    private final InMemoryAutomationSettings settings = new InMemoryAutomationSettings();
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final UUID me = UUID.randomUUID();
    private final UUID conversation = UUID.randomUUID();
    private final UUID todoCategory = UUID.randomUUID();
    private final Schedule report = schedules.save(Schedule.create(me, todo("보고서")));
    private final List<LocalDate> checked = new ArrayList<>();

    /** 함께하는 사람 수(조회 결과). */
    private int memberCount;
    /** 사람마다 체크하는 함께하는 챌린지인가. */
    private boolean perPerson;

    private final PendingActions actions;
    private final ProposeCompleteTool tool;

    CompleteAutoApplyTest() {
        members.categoryTypes.put(todoCategory, "TODO");
        ViewSchedule view = new ViewSchedule(null, null, null, null, null) {
            @Override
            public ViewedSchedule view(UUID userId, UUID scheduleId) {
                return new ViewedSchedule(
                        report,
                        new ScheduleAccess(scheduleId, me, ScheduleRole.OWNER),
                        memberCount,
                        null,
                        null,
                        null,
                        null,
                        null);
            }
        };
        EditSharedSchedule edit = new EditSharedSchedule(null, null, null) {
            @Override
            public void check(UUID userId, UUID scheduleId, Consumer<UUID> action) {
                action.accept(me);
            }
        };
        CheckOccurrence occurrences = new CheckOccurrence(null, null, null, null, null) {
            @Override
            public Optional<Boolean> doneOn(UUID ownerId, UUID scheduleId, LocalDate date, ZoneId zone) {
                return Optional.of(false);
            }

            @Override
            public boolean perPerson(UUID ownerId, UUID scheduleId) {
                return perPerson;
            }

            @Override
            public void check(UUID ownerId, UUID scheduleId, LocalDate date, ZoneId zone, UUID actor) {
                checked.add(date);
            }
        };
        AutoApply autoApply = new AutoApply(
                new GetAutomationSettings(InMemoryUsers.with(new User(me, Nickname.of("재영"), SEOUL)), settings));
        PendingActions[] holder = new PendingActions[1];
        tool = new ProposeCompleteTool(
                () -> holder[0], view, members, edit, occurrences, userId -> SEOUL, json, autoApply);
        actions = new PendingActions(
                store, List.of(tool), Clock.systemUTC(), Duration.ofHours(24), ActionFailures.NONE, Duration.ofDays(7));
        holder[0] = actions;
        settings.save(new AutomationSettings(me, AutomationMode.AUTOMATIC, Map.of(), 0.85));
    }

    @Test
    void checksMyOwnTodoRightAway() throws Exception {
        PendingAction action = completed();

        assertThat(action.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(checked).containsExactly(LocalDate.of(2026, 11, 2));
    }

    /** 공유 할 일은 한 사람이 체크하면 모두 완료다 — 다른 사람에게 닿으니 카드로 묻는다. */
    @Test
    void asksForATodoSharedWithOthers() throws Exception {
        memberCount = 1;

        PendingAction action = completed();

        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(checked).isEmpty();
    }

    /** 함께하는 챌린지는 사람마다 체크한다 — 내 체크만 바뀌니 바로 한다. */
    @Test
    void checksATogetherChallengeRightAway() throws Exception {
        memberCount = 2;
        perPerson = true;

        assertThat(completed().status()).isEqualTo(PendingAction.Status.DONE);
    }

    private PendingAction completed() throws Exception {
        String ref = refs.register(conversation, me, AssistantKinds.SCHEDULE, report.id());
        ToolContext context = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), conversation, "schedule")
                .forTurn("보고서 다 했어", Optional.of("text"), Optional.of(UUID.randomUUID()));
        String arguments = "{\"schedule\":\"%s\",\"date\":\"2026-11-02\",\"confidence\":97}".formatted(ref);
        ToolResult result = new ToolGate(List.of(tool), refs, (principal, kind, id) -> true, call -> {}, json)
                .call(SCHEDULE, context, new ToolCall("c1", "propose_complete", json.readTree(arguments)));
        assertThat(result.content()).as(result.content()).doesNotContain("not_proposed");
        return store.ofRequests(me, List.of(context.requestId().orElseThrow())).getFirst();
    }

    private NewSchedule todo(String title) {
        return new NewSchedule(
                title,
                null,
                START,
                START.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                todoCategory,
                List.of(),
                ScheduleRecurrence.NONE,
                null,
                null,
                List.of(),
                null,
                List.of());
    }
}
