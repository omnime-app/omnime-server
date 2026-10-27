package com.jaeychoi.omnime.domain.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.AskAgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;

class AskAgentToolTest {
    private final NotesWorld world = new NotesWorld();
    private final AgentDefinition specialist = new AgentDefinition(
            "note_keeper", "note_keeper", Set.of("list_notes", "propose_note"), new AgentLimits(4, 4, 6, 2000), true);
    private final AgentDefinition guide = new AgentDefinition(
            "guide", "guide", Set.of("ask_note_keeper", "list_notes"), new AgentLimits(4, 4, 6, 2000), true);

    @Test
    void aSpecialistWorksForTheSamePersonAndHandsBackASummary() {
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(world.call("ask_note_keeper", "{\"task\":\"러닝 메모 남겨 줘\"}")))
                .then(AgentModelReply.calls(world.call("propose_note", "{\"title\":\"running\"}")))
                .then(AgentModelReply.answer("메모 하나 제안함"))
                .then(AgentModelReply.answer("러닝 메모를 제안했어요."));
        AgentRunner runner = runnerWith(model, specialist);

        AgentOutcome outcome = runner.run(guide, world.contextOf(world.alice), List.of(), "러닝 메모 남겨 줘");

        assertThat(outcome.answer()).contains("러닝 메모를 제안했어요.");
        assertThat(world.proposed).singleElement().satisfies(note -> assertThat(note.owner())
                .isEqualTo(world.alice));
        assertThat(model.requests().get(1).agentKey()).isEqualTo("note_keeper");
        assertThat(model.requests().get(3).messages().get(2).text()).contains("메모 하나 제안함");
    }

    @Test
    void aSpecialistCannotDelegateAgain() {
        AgentDefinition loopy = new AgentDefinition(
                "note_keeper", "note_keeper", Set.of("ask_note_keeper"), new AgentLimits(4, 4, 6, 2000), true);
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(world.call("ask_note_keeper", "{\"task\":\"a\"}")))
                .then(AgentModelReply.calls(world.call("ask_note_keeper", "{\"task\":\"b\"}")))
                .then(AgentModelReply.answer("못 했어요"))
                .then(AgentModelReply.answer("끝"));
        AgentRunner runner = runnerWith(model, loopy);

        runner.run(guide, world.contextOf(world.alice), List.of(), "시작");

        assertThat(world.log).extracting(entry -> entry.outcome()).contains(ToolCallOutcome.INVALID_INPUT);
        assertThat(model.requests()).hasSize(4);
    }

    private AgentRunner runnerWith(ScriptedAgentModel model, AgentDefinition delegate) {
        AtomicReference<AgentRunner> runner = new AtomicReference<>();
        List<AgentTool> tools = new ArrayList<>(world.tools());
        tools.add(new AskAgentTool(delegate, "keeps notes", "메모 맡기는 중", runner::get));
        ToolGate gate = new ToolGate(tools, world.refs, world.visibility(), world.log::add, world.json);
        runner.set(new AgentRunner(model, gate, (key, context) -> "prompt " + key, AgentProgress.NONE));
        return runner.get();
    }
}
