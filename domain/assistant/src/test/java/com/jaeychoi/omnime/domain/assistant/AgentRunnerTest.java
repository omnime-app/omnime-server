package com.jaeychoi.omnime.domain.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;

class AgentRunnerTest {
    private final NotesWorld world = new NotesWorld();
    private final List<String> progress = new ArrayList<>();
    private final AgentDefinition agent = NotesWorld.agent("list_notes", "get_note", "propose_note");

    private AgentRunner runner(AgentModel model) {
        return new AgentRunner(
                model, world.gate(), (key, context) -> "you keep notes", (context, label) -> progress.add(label));
    }

    @Test
    void looksThingsUpThenActsThenAnswers() {
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(world.call("list_notes", "{}")))
                .then(request -> AgentModelReply.calls(
                        world.call("get_note", "{\"note\":\"" + world.firstRefIn(request) + "\"}")))
                .then(AgentModelReply.calls(world.call("propose_note", "{\"title\":\"Alice running again\"}")))
                .then(AgentModelReply.answer("메모를 하나 제안했어요."));

        AgentOutcome outcome = runner(model).run(agent, world.contextOf(world.alice), List.of(), "러닝 메모 또 남겨 줘");

        assertThat(outcome.ending()).isEqualTo(AgentOutcome.Ending.ANSWERED);
        assertThat(outcome.answer()).contains("메모를 하나 제안했어요.");
        assertThat(outcome.toolCalls()).isEqualTo(3);
        assertThat(world.proposed).singleElement().satisfies(note -> assertThat(note.owner())
                .isEqualTo(world.alice));
        assertThat(progress).containsExactly("메모 보는 중", "메모 여는 중", "제안 만드는 중");
    }

    @Test
    void sendsTheWholeConversationEachTimeBecauseTheModelRemembersNothing() {
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(world.call("list_notes", "{}")))
                .then(AgentModelReply.answer("두 개 있어요."));

        runner(model).run(agent, world.contextOf(world.alice), List.of(AgentMessage.user("앞의 말")), "메모 몇 개야?");

        assertThat(model.requests()).hasSize(2);
        assertThat(model.requests().get(1).messages())
                .extracting(AgentMessage::role)
                .containsExactly(
                        AgentMessage.Role.USER,
                        AgentMessage.Role.USER,
                        AgentMessage.Role.ASSISTANT,
                        AgentMessage.Role.TOOL);
    }

    @Test
    void stopsAtTheStepLimit() {
        ScriptedAgentModel model = new ScriptedAgentModel();
        for (int i = 0; i < 10; i++) {
            model.then(AgentModelReply.calls(world.call("list_notes", "{}")));
        }
        AgentDefinition tight =
                new AgentDefinition("notes", "notes", Set.of("list_notes"), new AgentLimits(3, 4, 50, 2000), true);

        AgentOutcome outcome = runner(model).run(tight, world.contextOf(world.alice), List.of(), "계속 찾아 줘");

        assertThat(outcome.ending()).isEqualTo(AgentOutcome.Ending.STEP_LIMIT);
        assertThat(model.requests()).hasSize(3);
        assertThat(outcome.answer()).isEmpty();
    }

    @Test
    void stopsAtTheToolCallLimitAndDropsCallsBeyondThePerStepCap() {
        ToolCall[] many = new ToolCall[5];
        for (int i = 0; i < many.length; i++) {
            many[i] = world.call("list_notes", "{}");
        }
        ScriptedAgentModel model =
                new ScriptedAgentModel().then(AgentModelReply.calls(many)).then(AgentModelReply.calls(many));
        AgentDefinition tight =
                new AgentDefinition("notes", "notes", Set.of("list_notes"), new AgentLimits(6, 2, 3, 2000), true);

        AgentOutcome outcome = runner(model).run(tight, world.contextOf(world.alice), List.of(), "찾아 줘");

        assertThat(outcome.ending()).isEqualTo(AgentOutcome.Ending.TOOL_LIMIT);
        assertThat(outcome.toolCalls()).isEqualTo(3);
        assertThat(world.log).hasSize(3);
    }

    @Test
    void stopsBeforeTheNextModelCallOnceTimeIsUp() {
        java.util.concurrent.atomic.AtomicReference<java.time.Instant> now =
                new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.parse("2026-10-27T03:00:00Z"));
        java.time.Clock clock = new java.time.Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return java.time.ZoneOffset.UTC;
            }

            @Override
            public java.time.Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public java.time.Instant instant() {
                return now.get();
            }
        };
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(request -> {
                    now.set(now.get().plusSeconds(40));
                    return AgentModelReply.calls(world.call("list_notes", "{}"));
                })
                .then(AgentModelReply.answer("늦은 답"));
        AgentRunner slow = new AgentRunner(model, world.gate(), (key, context) -> "", AgentProgress.NONE, clock);

        AgentOutcome outcome = slow.run(agent, world.contextOf(world.alice), List.of(), "찾아 줘");

        assertThat(outcome.ending()).isEqualTo(AgentOutcome.Ending.TIME_LIMIT);
        assertThat(model.requests()).hasSize(1);
    }

    @Test
    void anAgentThatDoesNotAnswerInWordsKeepsNoAnswer() {
        ScriptedAgentModel model = new ScriptedAgentModel().then(AgentModelReply.answer("이 방 사람들 일정은 이래요…"));
        AgentDefinition messenger = new AgentDefinition(
                "messenger", "messenger", Set.of("list_notes"), new AgentLimits(4, 4, 6, 2000), false);

        AgentOutcome outcome = runner(model).run(messenger, world.contextOf(world.alice), List.of(), "방 묶음");

        assertThat(outcome.ending()).isEqualTo(AgentOutcome.Ending.ANSWERED);
        assertThat(outcome.answer()).isEmpty();
    }

    @Test
    void showsTheModelOnlyTheToolsItsAgentWasGiven() {
        ScriptedAgentModel model = new ScriptedAgentModel().then(AgentModelReply.answer("네"));

        runner(model).run(NotesWorld.agent("list_notes"), world.contextOf(world.alice), List.of(), "안녕");

        assertThat(model.requests().get(0).tools())
                .extracting(spec -> spec.name())
                .containsExactly("list_notes");
    }
}
