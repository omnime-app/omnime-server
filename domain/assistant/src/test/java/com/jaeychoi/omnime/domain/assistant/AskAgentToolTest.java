package com.jaeychoi.omnime.domain.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.AskAgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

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

    /**
     * 맡은 에이전트는 같은 대화의 참조 표를 쓴다 — 안내가 목록 도구로 받은 참조는 맡은 쪽에서도 풀린다. 아무 도구도 내주지 않은 참조는 맡긴 글에
     * 적혀 있어도 풀리지 않는다(2026-10-29 실측: 안내가 모임 목록을 보지 않고 "러닝크루[t1]"을 지어 맡겨 조율 목록이 NOT_FOUND였다).
     */
    @Test
    void aSpecialistResolvesRefsTheGuideWasGivenButNotOnesItMadeUp() {
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(world.call("list_notes", "{}")))
                .then(AgentModelReply.calls(world.call("ask_note_keeper", "{\"task\":\"n1 메모 열어 줘\"}")))
                .then(AgentModelReply.calls(world.call("get_note", "{\"note\":\"n1\"}")))
                .then(AgentModelReply.calls(world.call("get_note", "{\"note\":\"n7\"}")))
                .then(AgentModelReply.answer("열었어요"))
                .then(AgentModelReply.answer("메모를 열었어요."));
        AgentDefinition reader = new AgentDefinition(
                "note_keeper", "note_keeper", Set.of("get_note"), new AgentLimits(4, 4, 6, 2000), true);
        AgentRunner runner = runnerWith(model, reader);

        runner.run(guide, world.contextOf(world.alice), List.of(), "치과 메모 열어 줘");

        assertThat(model.requests().get(3).messages().getLast().text()).contains("Alice dentist");
        assertThat(model.requests().get(4).messages().getLast().text()).isEqualTo("{\"error\":\"NOT_FOUND\"}");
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

    /**
     * 맡은 쪽이 만든 카드는 돌아온 결과에 참조와 칸 그대로 실린다 — 맡은 쪽의 도구 결과는 대화에 남지 않으니, 다음 턴이 앞 카드(p1·a1)를 가리킬 수
     * 있게(실측 10-31: "아까 미용실 5시로 해줘"가 기다리는 카드를 몰라 하나 더 만들었다).
     */
    @Test
    void whatTheSpecialistMadeComesBackAsRefs() {
        NotesWorld.Note made = world.add(world.alice, "card");
        AgentTool card =
                NotesWorld.tool(new ToolSpec("make_card", "make a card", List.of(), "카드 만드는 중"), (input, context) -> {
                    context.trail().produced(NotesWorld.NOTE, made.id());
                    return ToolOutput.of(List.of(new ToolEntity(
                            NotesWorld.NOTE,
                            made.id(),
                            Map.of("kind", "edit_team", "waiting_for", "the user to confirm on the card"))));
                });
        AgentDefinition maker = new AgentDefinition(
                "note_keeper", "note_keeper", Set.of("make_card"), new AgentLimits(4, 4, 6, 2000), true);
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(world.call("ask_note_keeper", "{\"task\":\"카드\"}")))
                .then(AgentModelReply.calls(world.call("make_card", "{}")))
                .then(AgentModelReply.answer("카드를 만들었어요"))
                .then(AgentModelReply.answer("카드를 만들었어요."));
        AtomicReference<AgentRunner> runner = new AtomicReference<>();
        List<AgentTool> tools = new ArrayList<>(world.tools());
        tools.add(card);
        tools.add(new AskAgentTool(maker, "makes cards", "맡기는 중", runner::get, world.refs));
        runner.set(new AgentRunner(
                model,
                new ToolGate(tools, world.refs, world.visibility(), world.log::add, world.json),
                (key, context) -> "",
                AgentProgress.NONE));

        AgentOutcome outcome = runner.get().run(guide, world.contextOf(world.alice), List.of(), "카드");

        String handedBack = outcome.added().stream()
                .filter(message -> message.role() == AgentMessage.Role.TOOL)
                .map(AgentMessage::text)
                .findFirst()
                .orElseThrow();
        String ref = world.refs.register(world.conversation, world.alice, NotesWorld.NOTE, made.id());
        assertThat(handedBack)
                .contains("\"ref\":\"" + ref + "\"")
                .contains("\"kind\":\"edit_team\"")
                .contains("waiting_for")
                .contains("카드를 만들었어요");
    }

    private AgentRunner runnerWith(ScriptedAgentModel model, AgentDefinition delegate) {
        AtomicReference<AgentRunner> runner = new AtomicReference<>();
        List<AgentTool> tools = new ArrayList<>(world.tools());
        tools.add(new AskAgentTool(delegate, "keeps notes", "메모 맡기는 중", runner::get, world.refs));
        ToolGate gate = new ToolGate(tools, world.refs, world.visibility(), world.log::add, world.json);
        runner.set(new AgentRunner(model, gate, (key, context) -> "prompt " + key, AgentProgress.NONE));
        return runner.get();
    }
}
