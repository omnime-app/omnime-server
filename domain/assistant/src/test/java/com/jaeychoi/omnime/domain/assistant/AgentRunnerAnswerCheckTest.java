package com.jaeychoi.omnime.domain.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/** 끝 답이 실제로 만든 것과 어긋나면 한 번만 다시 묻고, 어긋난 답과 고칠 말은 대화에 남기지 않는다. */
class AgentRunnerAnswerCheckTest {
    private final NotesWorld world = new NotesWorld();
    private final AgentDefinition agent = NotesWorld.agent("list_notes", "propose_note");
    private final AnswerCheck claimsWithoutMaking = (answer, made) ->
            answer.contains("제안했") && made.isEmpty() ? Optional.of("no card was made") : Optional.empty();

    private AgentRunner runner(AgentModel model) {
        return new AgentRunner(model, world.gate(), (key, context) -> "", AgentProgress.NONE, claimsWithoutMaking);
    }

    @Test
    void aClaimWithNothingMadeIsAskedAgainOnceAndOnlyTheFixedAnswerIsKept() {
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.answer("필라테스를 제안했어요."))
                .then(AgentModelReply.answer("몇 시인지 알려 주세요."));

        AgentOutcome outcome = runner(model).run(agent, world.contextOf(world.alice), List.of(), "필라테스 넣어 줘");

        assertThat(outcome.answer()).contains("몇 시인지 알려 주세요.");
        assertThat(model.requests()).hasSize(2);
        assertThat(model.requests().get(1).messages())
                .extracting(AgentMessage::text)
                .containsExactly("필라테스 넣어 줘", "필라테스를 제안했어요.", "no card was made");
        assertThat(outcome.added()).extracting(AgentMessage::text).containsExactly("필라테스 넣어 줘", "몇 시인지 알려 주세요.");
    }

    @Test
    void itAsksAgainOnlyOnce() {
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.answer("제안했어요."))
                .then(AgentModelReply.answer("또 제안했어요."));

        AgentOutcome outcome = runner(model).run(agent, world.contextOf(world.alice), List.of(), "넣어 줘");

        assertThat(model.requests()).hasSize(2);
        assertThat(outcome.answer()).contains("또 제안했어요.");
    }

    @Test
    void anAnswerThatFitsIsSentAsItIs() {
        ScriptedAgentModel model = new ScriptedAgentModel().then(AgentModelReply.answer("메모가 두 개 있어요."));

        AgentOutcome outcome = runner(model).run(agent, world.contextOf(world.alice), List.of(), "메모 몇 개야?");

        assertThat(model.requests()).hasSize(1);
        assertThat(outcome.answer()).contains("메모가 두 개 있어요.");
    }
}
