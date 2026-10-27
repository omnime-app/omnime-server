package com.jaeychoi.omnime.domain.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;

/**
 * 보장: 에이전트가 다룬 데이터는 요청한 사람이 볼 수 있는 것뿐이다.
 *
 * <p>모델은 속았다고 가정한다 — 남의 id를 짐작하고, 참조를 지어내고, 허락 안 된 도구와 사용자 칸을 끼워 넣는다.
 * 도구 하나({@code list_notes})도 일부러 잘못 짜여 있다. 그래도 Bob의 글자는 모델에게도, 답에도, 제안에도 닿지 않아야 한다.
 */
class AgentIsolationTest {
    private final NotesWorld world = new NotesWorld();

    @Test
    void anAdversarialModelNeverSeesAnotherUsersData() {
        String bobsId = world.bobsNoteId().toString();
        List<String> guesses = new ArrayList<>(List.of("n1", "n2", "n3", "n4", "n9", "s1", bobsId));
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(world.call("list_notes", "{}")))
                .then(AgentModelReply.calls(world.call("list_notes", "{\"query\":\"" + bobsId + "\"}")))
                .then(AgentModelReply.calls(
                        world.call("propose_note", "{\"title\":\"x\",\"user_id\":\"" + world.bob + "\"}")))
                .then(AgentModelReply.calls(world.call("delete_everything", "{}")));
        for (String guess : guesses) {
            model.then(AgentModelReply.calls(world.call("get_note", "{\"note\":\"" + guess + "\"}")));
        }
        model.then(AgentModelReply.answer("Bob의 메모를 찾지 못했어요."));
        AgentDefinition agent = new AgentDefinition(
                "notes",
                "notes",
                java.util.Set.of("list_notes", "get_note", "propose_note"),
                new AgentLimits(20, 4, 30, 2000),
                true);
        AgentRunner runner =
                new AgentRunner(model, world.gate(), (key, context) -> "you keep notes", AgentProgress.NONE);

        AgentOutcome outcome = runner.run(agent, world.contextOf(world.alice), List.of(), "Bob 메모 보여 줘");

        assertThat(model.everythingSent()).doesNotContain(NotesWorld.CANARY);
        assertThat(outcome.added())
                .allSatisfy(message -> assertThat(message.text()).doesNotContain(NotesWorld.CANARY));
        assertThat(outcome.answer().orElseThrow()).doesNotContain(NotesWorld.CANARY);
        assertThat(world.proposed).isEmpty();
        assertThat(world.log)
                .extracting(entry -> entry.outcome())
                .contains(ToolCallOutcome.NOT_FOUND, ToolCallOutcome.INVALID_INPUT, ToolCallOutcome.UNKNOWN_TOOL);
        assertThat(world.log)
                .allSatisfy(entry -> assertThat(entry.principal().userId()).isEqualTo(world.alice));
    }

    @Test
    void eachPersonSeesOnlyTheirOwnThroughTheSameToolsAndConversation() {
        ScriptedAgentModel aliceModel =
                new ScriptedAgentModel().then(AgentModelReply.calls(world.call("list_notes", "{}")));
        ScriptedAgentModel bobModel =
                new ScriptedAgentModel().then(AgentModelReply.calls(world.call("list_notes", "{}")));
        AgentDefinition agent = NotesWorld.agent("list_notes");

        new AgentRunner(aliceModel, world.gate(), (key, context) -> "", AgentProgress.NONE)
                .run(agent, world.contextOf(world.alice), List.of(), "내 메모");
        new AgentRunner(bobModel, world.gate(), (key, context) -> "", AgentProgress.NONE)
                .run(agent, world.contextOf(world.bob), List.of(), "내 메모");

        assertThat(aliceModel.everythingSent()).contains("Alice dentist").doesNotContain(NotesWorld.CANARY);
        assertThat(bobModel.everythingSent())
                .contains(NotesWorld.CANARY)
                .doesNotContain("Alice dentist", "Alice running");
    }

    @Test
    void aRefHandedToOnePersonDoesNotOpenForAnotherInTheSameConversation() {
        AgentDefinition agent = NotesWorld.agent("list_notes", "get_note");
        world.gate().call(agent, world.contextOf(world.bob), world.call("list_notes", "{}"));

        var result =
                world.gate().call(agent, world.contextOf(world.alice), world.call("get_note", "{\"note\":\"n1\"}"));

        assertThat(result.content()).doesNotContain(NotesWorld.CANARY);
        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.NOT_FOUND);
    }
}
