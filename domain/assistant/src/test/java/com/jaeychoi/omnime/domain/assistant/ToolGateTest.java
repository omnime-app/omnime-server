package com.jaeychoi.omnime.domain.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

class ToolGateTest {
    private final NotesWorld world = new NotesWorld();
    private final AgentDefinition agent = NotesWorld.agent("list_notes", "get_note", "propose_note");

    @Test
    void dropsWhatTheCallerCannotSeeEvenWhenTheToolReturnsIt() {
        ToolResult result = world.gate().call(agent, world.contextOf(world.alice), world.call("list_notes", "{}"));

        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(result.content()).contains("Alice dentist", "Alice running").doesNotContain(NotesWorld.CANARY);
        assertThat(world.log).singleElement().satisfies(entry -> {
            assertThat(entry.returned()).isEqualTo(2);
            assertThat(entry.dropped()).isEqualTo(1);
        });
    }

    @Test
    void neverSendsRawIdsToTheModel() {
        ToolResult result = world.gate().call(agent, world.contextOf(world.alice), world.call("list_notes", "{}"));

        assertThat(result.content()).contains("\"ref\":\"n1\"").doesNotContainPattern("[0-9a-f]{8}-[0-9a-f]{4}-");
    }

    @Test
    void refusesAToolTheAgentWasNotGivenAsIfItDidNotExist() {
        AgentDefinition readOnly = NotesWorld.agent("list_notes");

        ToolResult result = world.gate()
                .call(readOnly, world.contextOf(world.alice), world.call("propose_note", "{\"title\":\"x\"}"));

        assertThat(result.content()).isEqualTo("{\"error\":\"UNKNOWN_TOOL\"}");
        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.NOT_ALLOWED);
        assertThat(world.proposed).isEmpty();
    }

    @Test
    void refusesUnknownFieldsSoNoOneCanSlipAUserIn() {
        ToolResult result = world.gate()
                .call(
                        agent,
                        world.contextOf(world.alice),
                        world.call("propose_note", "{\"title\":\"x\",\"user_id\":\"bob\"}"));

        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(world.proposed).isEmpty();
    }

    @Test
    void refusesRawIdsInPlaceOfARef() {
        String bobsId = world.bobsNoteId().toString();

        ToolResult result = world.gate()
                .call(agent, world.contextOf(world.alice), world.call("get_note", "{\"note\":\"" + bobsId + "\"}"));

        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(result.content()).doesNotContain(NotesWorld.CANARY);
    }

    @Test
    void aGuessedRefIsNotFound() {
        ToolResult result =
                world.gate().call(agent, world.contextOf(world.alice), world.call("get_note", "{\"note\":\"n3\"}"));

        assertThat(result.content()).isEqualTo("{\"error\":\"NOT_FOUND\"}");
    }

    @Test
    void aRefFromSomeoneElsesConversationIsNotFound() {
        String bobsRef = world.refs.register(world.conversation, world.bob, NotesWorld.NOTE, world.bobsNoteId());

        ToolResult result = world.gate()
                .call(agent, world.contextOf(world.alice), world.call("get_note", "{\"note\":\"" + bobsRef + "\"}"));

        assertThat(result.content()).isEqualTo("{\"error\":\"NOT_FOUND\"}");
    }

    @Test
    void aRefStopsWorkingOnceTheThingIsNoLongerVisible() {
        world.gate().call(agent, world.contextOf(world.alice), world.call("list_notes", "{}"));
        world.removeAll(world.alice);

        ToolResult result =
                world.gate().call(agent, world.contextOf(world.alice), world.call("get_note", "{\"note\":\"n1\"}"));

        assertThat(result.content()).isEqualTo("{\"error\":\"NOT_FOUND\"}");
    }

    @Test
    void stopsWhenAToolLeaksARawIdIntoItsResult() {
        AgentTool leaky = NotesWorld.tool(
                new ToolSpec("leaky", "leaks", List.of(), "…"),
                (input, context) -> ToolOutput.note("owner", world.bob.toString()));
        ToolGate gate = world.gateWith(leaky);

        assertThatThrownBy(() ->
                        gate.call(NotesWorld.agent("leaky"), world.contextOf(world.alice), world.call("leaky", "{}")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("raw id");
    }

    @Test
    void cutsLongResultsAndSaysSo() {
        for (int i = 0; i < 200; i++) {
            world.add(world.alice, "note number " + i);
        }

        ToolResult result = world.gate().call(agent, world.contextOf(world.alice), world.call("list_notes", "{}"));

        assertThat(result.content().length()).isLessThanOrEqualTo(agent.limits().toolResultChars());
        assertThat(result.content()).contains("\"truncated\":true");
    }

    @Test
    void failsFastWhenAnAgentListsAToolThatIsNotRegistered() {
        assertThatThrownBy(() -> world.gate().specsFor(NotesWorld.agent("list_notes", "missing")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void describesInputsAsAClosedJsonSchema() {
        ToolSpec spec =
                new ToolSpec("get_note", "one note", List.of(ToolParam.ref("note", NotesWorld.NOTE, "which")), "…");

        assertThat(spec.inputSchema(world.json).toString())
                .contains("\"additionalProperties\":false", "\"required\":[\"note\"]", "n1");
    }
}
