package com.jaeychoi.omnime.app.api.config.assistant.roster;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantVisibility;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentOutcome;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.AgentProgress;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.ScriptedAgentModel;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.AskAgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;

/**
 * 안내가 근무 일을 근무 에이전트에게 맡긴다({@code ask_roster}) — 맡은 쪽은 같은 사람·같은 관문으로 돌고 카드와 한 줄 요약만 돌려준다. 맡은 쪽은 다시
 * 맡기지 못하고(별 모양, 한 겹), 근무 도구는 근무 에이전트에만 있다. 모델은 고정 응답이다.
 */
class RosterDelegationTest {

    private final RosterAgentWorld world = new RosterAgentWorld();

    @Test
    void theGuideHandsRosterWorkToTheRosterAgentWhichMakesTheCardForTheSamePerson() {
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(call("ask_roster", "{\"task\":\"민지랑 서연 12일 근무 바꿔 줘\"}")))
                .then(AgentModelReply.calls(call(
                        "propose_roster_cells",
                        "{\"edit\":\"SWAP\",\"name\":\"민지\",\"other\":\"서연\",\"date\":\"2026-12-12\"}")))
                .then(AgentModelReply.answer("칸 바꾸기 카드를 만들었어요."))
                .then(AgentModelReply.answer("아래 카드에서 확인해 주세요."));
        AgentRunner runner = runnerWith(model);
        AgentDefinition guide =
                new AgentDefinition("guide", "agent-guide", Set.of("ask_roster"), AssistantAgents.GUIDE.limits(), true);

        AgentOutcome outcome = runner.run(guide, contextOf(world.owner), List.of(), "민지랑 서연 12일 근무 바꿔 줘");

        assertThat(outcome.answer()).contains("아래 카드에서 확인해 주세요.");
        assertThat(model.requests().get(1).agentKey()).isEqualTo("roster");
        assertThat(world.actions.pending(world.owner)).singleElement().satisfies(card -> assertThat(card.kind())
                .isEqualTo(ProposeRosterCellsTool.KIND));
        assertThat(model.requests().get(3).messages().getLast().text()).contains("칸 바꾸기 카드를 만들었어요.");
    }

    @Test
    void rosterToolsLiveOnlyInTheRosterAgentAndItCannotDelegate() {
        assertThat(AssistantAgents.GUIDE.allows("ask_roster")).isTrue();
        assertThat(AssistantAgents.GUIDE_READ_ONLY.allows("ask_roster")).isFalse();
        assertThat(AssistantAgents.ROSTER.toolNames()).noneMatch(name -> name.startsWith("ask_"));
        for (AgentDefinition other : List.of(
                AssistantAgents.GUIDE,
                AssistantAgents.GUIDE_READ_ONLY,
                AssistantAgents.SCHEDULE,
                AssistantAgents.TEAM,
                AssistantAgents.ANALYZE,
                AssistantAgents.MESSENGER)) {
            assertThat(other.toolNames())
                    .as(other.key())
                    .noneMatch(name -> name.contains("roster") && !name.equals("ask_roster"));
        }
        assertThat(AssistantAgents.ROSTER.toolNames())
                .contains("list_schedules", "list_team_members")
                .doesNotContain("propose_create", "propose_team_event", "propose_settings");
    }

    private AgentRunner runnerWith(ScriptedAgentModel model) {
        AtomicReference<AgentRunner> runner = new AtomicReference<>();
        List<AgentTool> tools = new ArrayList<>(world.tools);
        AgentDefinition roster = new AgentDefinition(
                AssistantAgents.ROSTER.key(),
                AssistantAgents.ROSTER.promptKey(),
                world.tools.stream().map(tool -> tool.spec().name()).collect(Collectors.toSet()),
                AssistantAgents.ROSTER.limits(),
                true);
        tools.add(new AskAgentTool(roster, "roster work", "근무 일 맡기는 중", runner::get));
        ToolGate gate = new ToolGate(
                tools,
                world.refs,
                AssistantVisibility.of(
                        null,
                        null,
                        null,
                        world.store,
                        null,
                        null,
                        null,
                        null,
                        world.rosters,
                        world.teams,
                        world.viewSwaps),
                entry -> {},
                world.json);
        runner.set(new AgentRunner(model, gate, (key, context) -> "prompt " + key, AgentProgress.NONE));
        return runner.get();
    }

    private ToolContext contextOf(UUID userId) {
        return ToolContext.root(AgentPrincipal.of(userId, AgentChannel.APP), world.conversation, "guide")
                .forTurn("민지랑 서연 12일 근무 바꿔 줘", Optional.of("text"), Optional.of(UUID.randomUUID()));
    }

    private static ToolCall call(String name, String arguments) {
        try {
            return new ToolCall(UUID.randomUUID().toString(), name, new ObjectMapper().readTree(arguments));
        } catch (IOException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }
}
