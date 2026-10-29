package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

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
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedule;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedules;
import com.jaeychoi.omnime.domain.schedule.deletion.RestoreOutcome;
import com.jaeychoi.omnime.domain.schedule.deletion.RestoreSchedule;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InMemoryAutomationSettings;

/**
 * 지운 일정 되살리기의 바로 하기 — 나 혼자 쓰던 일정만이다. 모임 일정이나 함께하던 사람이 있는 일정은 되살리면 그 사람들의 달력에도 다시
 * 나타나고, 그 되돌리기는 모두에게 "삭제됐어요"를 보내니 확신이 높아도 카드다.
 */
class RestoreAutoApplyTest {
    private static final AgentDefinition SCHEDULE = new AgentDefinition(
            "schedule", "agent-schedule", Set.of("propose_restore"), new AgentLimits(5, 4, 8, 4000), true);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final ObjectMapper json = new ObjectMapper();
    private final InMemoryConversationRefs refs = new InMemoryConversationRefs();
    private final InMemoryPendingActionStore store = new InMemoryPendingActionStore();
    private final InMemoryAutomationSettings settings = new InMemoryAutomationSettings();
    private final UUID me = UUID.randomUUID();
    private final UUID conversation = UUID.randomUUID();
    private final UUID schedule = UUID.randomUUID();
    private final List<UUID> restored = new ArrayList<>();

    /** 지운 일정이 다른 사람에게도 닿는가. */
    private boolean reachesOthers;

    private final PendingActions actions;
    private final ProposeRestoreTool tool;

    RestoreAutoApplyTest() {
        DeletedSchedules deleted = new DeletedSchedules() {
            @Override
            public List<DeletedSchedule> recentOf(UUID ownerId, Instant since, int limit) {
                return List.of();
            }

            @Override
            public Optional<DeletedSchedule> find(UUID ownerId, UUID scheduleId) {
                OffsetDateTime at = OffsetDateTime.parse("2026-11-02T09:00:00+09:00");
                return Optional.of(new DeletedSchedule(
                        scheduleId,
                        ownerId,
                        "모임 회의",
                        at,
                        at.plusHours(1),
                        false,
                        null,
                        false,
                        Instant.now(),
                        ScheduleDeletedVia.APP,
                        false,
                        reachesOthers));
            }

            @Override
            public RestoreOutcome restore(UUID ownerId, UUID scheduleId) {
                restored.add(scheduleId);
                return RestoreOutcome.RESTORED;
            }
        };
        AutoApply autoApply = new AutoApply(
                new GetAutomationSettings(InMemoryUsers.with(new User(me, Nickname.of("재영"), SEOUL)), settings));
        PendingActions[] holder = new PendingActions[1];
        tool = new ProposeRestoreTool(
                () -> holder[0],
                new InMemoryScheduleProposals(),
                null,
                deleted,
                new RestoreSchedule(deleted),
                null,
                json,
                autoApply);
        actions = new PendingActions(
                store, List.of(tool), Clock.systemUTC(), Duration.ofHours(24), ActionFailures.NONE, Duration.ofDays(7));
        holder[0] = actions;
        settings.save(new AutomationSettings(me, AutomationMode.AUTOMATIC, Map.of(), 0.85));
    }

    @Test
    void bringsBackMyOwnScheduleRightAway() throws Exception {
        PendingAction action = restoring();

        assertThat(action.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(restored).containsExactly(schedule);
    }

    @Test
    void asksForAScheduleThatReachesOthers() throws Exception {
        reachesOthers = true;

        PendingAction action = restoring();

        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(restored).isEmpty();
    }

    private PendingAction restoring() throws Exception {
        String ref = refs.register(conversation, me, AssistantKinds.DELETED_SCHEDULE, schedule);
        ToolContext context = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), conversation, "schedule")
                .forTurn("어제 지운 회의 다시 살려 줘", Optional.of("text"), Optional.of(UUID.randomUUID()));
        String arguments = "{\"schedule\":\"%s\",\"confidence\":97}".formatted(ref);
        ToolResult result = new ToolGate(List.of(tool), refs, (principal, kind, id) -> true, call -> {}, json)
                .call(SCHEDULE, context, new ToolCall("c1", "propose_restore", json.readTree(arguments)));
        assertThat(result.content()).as(result.content()).doesNotContain("not_proposed");
        return store.ofRequests(me, List.of(context.requestId().orElseThrow())).getFirst();
    }
}
