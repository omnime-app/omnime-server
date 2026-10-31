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

        assertThat(outcome.ending()).as("도구를 끄라고 해도 부르면 실행하지 않고 멈춘다").isEqualTo(AgentOutcome.Ending.STEP_LIMIT);
        assertThat(model.requests()).as("도구를 부를 수 있는 세 번 + 말로만 한 번").hasSize(4);
        assertThat(model.requests().get(2).answerOnly())
                .as("상한 안의 부르기는 모두 도구를 쓸 수 있다")
                .isFalse();
        assertThat(model.requests().get(3).answerOnly()).as("상한 뒤 한 번은 말로만").isTrue();
        assertThat(world.log).hasSize(3);
        assertThat(outcome.answer()).isEmpty();
    }

    /**
     * 상한 뒤 한 번 더 부를 때 모델이 말로 답하면 그 답으로 끝난다 — 카드를 만들고도 말 없이 끝나지 않게(실측 10-31). 그 한 번은 상한 밖이라
     * 상한 안의 마지막 부르기에서도 도구를 쓸 수 있다 — 거절된 부르기를 고쳐 다시 부를 틈(실측 10-31 세 번째).
     */
    @Test
    void theLastStepAnswersInWordsInsteadOfStoppingSilently() {
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(world.call("list_notes", "{}")))
                .then(AgentModelReply.calls(world.call("list_notes", "{}")))
                .then(AgentModelReply.calls(world.call("list_notes", "{}")))
                .then(AgentModelReply.answer("세 번 찾았는데 더는 못 찾았어요."));
        AgentDefinition tight =
                new AgentDefinition("notes", "notes", Set.of("list_notes"), new AgentLimits(3, 4, 50, 2000), true);

        AgentOutcome outcome = runner(model).run(tight, world.contextOf(world.alice), List.of(), "계속 찾아 줘");

        assertThat(outcome.ending()).isEqualTo(AgentOutcome.Ending.ANSWERED);
        assertThat(outcome.answer()).contains("세 번 찾았는데 더는 못 찾았어요.");
        assertThat(world.log).hasSize(3);
        assertThat(model.requests().get(2).messages().getLast().text())
                .as("상한 안에서는 덧말이 없다")
                .isNotEqualTo(AgentRunner.WRAP_UP);
        assertThat(model.requests().get(3).messages().getLast().text()).isEqualTo(AgentRunner.WRAP_UP);
        assertThat(outcome.added())
                .as("덧말은 대화에 남지 않는다")
                .noneMatch(message -> AgentRunner.WRAP_UP.equals(message.text()));
    }

    @Test
    void stopsAtTheToolCallLimitAndDropsCallsBeyondThePerStepCap() {
        ToolCall[] many = new ToolCall[5];
        for (int i = 0; i < many.length; i++) {
            many[i] = world.call("list_notes", "{}");
        }
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(many))
                .then(AgentModelReply.calls(many))
                .then(AgentModelReply.calls(many));
        AgentDefinition tight =
                new AgentDefinition("notes", "notes", Set.of("list_notes"), new AgentLimits(6, 2, 3, 2000), true);

        AgentOutcome outcome = runner(model).run(tight, world.contextOf(world.alice), List.of(), "찾아 줘");

        assertThat(outcome.ending()).isEqualTo(AgentOutcome.Ending.TOOL_LIMIT);
        assertThat(outcome.toolCalls()).isEqualTo(3);
        assertThat(world.log).hasSize(3);
        assertThat(model.requests()).hasSize(3);
        assertThat(model.requests().get(2).answerOnly())
                .as("호출 상한에 닿으면 다음 부르기는 말로만")
                .isTrue();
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
                    // 기본 상한(AgentLimits.DEFAULT_DURATION, 50초)을 넘긴다.
                    now.set(now.get().plus(AgentLimits.DEFAULT_DURATION).plusSeconds(5));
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
