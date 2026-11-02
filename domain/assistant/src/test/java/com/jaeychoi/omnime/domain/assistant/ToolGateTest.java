package com.jaeychoi.omnime.domain.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;
import com.jaeychoi.omnime.domain.assistant.ref.EntityVisibility;
import com.jaeychoi.omnime.domain.assistant.ref.RefAlias;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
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

    /**
     * 사람은 카드와 일정을 가르지 않는다 — 넣은 카드(x1)를 일정 칸에 대면 그 카드가 만든 것으로 읽는다. 이 대화에 내준 참조이고 둘 다 보일
     * 때만이다(2026-10-28 실기기: 넣은 카드를 두고 "지워줘").
     */
    @Test
    void aRefOfAnotherKindIsReadThroughARegisteredAliasOnlyWhenBothAreVisible() {
        EntityKind draft = new EntityKind("draft", "x");
        UUID mine = world.add(world.alice, "Alice dentist").id();
        UUID aliceDraft = UUID.randomUUID();
        UUID pointsAtBob = UUID.randomUUID();
        UUID hiddenDraft = UUID.randomUUID();
        Map<UUID, UUID> madeBy = Map.of(aliceDraft, mine, pointsAtBob, world.bobsNoteId(), hiddenDraft, mine);
        EntityVisibility visibility = EntityVisibility.byKind(
                Map.of(NotesWorld.NOTE, world.visibility(), draft, (principal, kind, id) -> !id.equals(hiddenDraft)));
        ToolGate gate = new ToolGate(
                world.tools(),
                world.refs,
                visibility,
                world.log::add,
                world.json,
                5,
                List.of(new RefAlias(draft, NotesWorld.NOTE, (principal, id) -> Optional.ofNullable(madeBy.get(id)))));
        String own = world.refs.register(world.conversation, world.alice, draft, aliceDraft);
        String bobs = world.refs.register(world.conversation, world.alice, draft, pointsAtBob);
        String hidden = world.refs.register(world.conversation, world.alice, draft, hiddenDraft);

        ToolResult read =
                gate.call(agent, world.contextOf(world.alice), world.call("get_note", "{\"note\":\"" + own + "\"}"));
        ToolResult bobsNote =
                gate.call(agent, world.contextOf(world.alice), world.call("get_note", "{\"note\":\"" + bobs + "\"}"));
        ToolResult unseen =
                gate.call(agent, world.contextOf(world.alice), world.call("get_note", "{\"note\":\"" + hidden + "\"}"));

        assertThat(read.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(read.content()).contains("Alice dentist");
        assertThat(bobsNote.content()).isEqualTo("{\"error\":\"NOT_FOUND\"}");
        assertThat(unseen.content()).isEqualTo("{\"error\":\"NOT_FOUND\"}");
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

    /**
     * 카드 도구는 칸에 없어도 확신을 받고 버린다 — 지시문이 확신을 내라고 해서 모델이 어느 카드 도구에나 붙여 보낸다(2026-10-29 교차 검증).
     * 카드가 아닌 도구에는 여전히 모르는 칸이다.
     */
    @Test
    void aCardToolTakesAndDropsAConfidenceItDoesNotList() {
        List<ToolInput> seen = new ArrayList<>();
        ToolSpec spec = new ToolSpec("propose_leave", "leave", List.of(ToolParam.text("title", "title")), "준비 중");
        AgentTool card = new AgentTool() {
            @Override
            public ToolSpec spec() {
                return spec;
            }

            @Override
            public boolean proposes() {
                return true;
            }

            @Override
            public ToolOutput execute(ToolInput input, ToolContext context) {
                seen.add(input);
                return ToolOutput.note("proposed", 1);
            }
        };
        AgentTool reader = NotesWorld.tool(
                new ToolSpec("read_leave", "read", List.of(ToolParam.text("title", "title")), "읽는 중"),
                (input, context) -> ToolOutput.note("read", 1));
        ToolGate gate = new ToolGate(
                List.of(card, reader), world.refs, (principal, kind, id) -> true, world.log::add, world.json);
        AgentDefinition both = NotesWorld.agent("propose_leave", "read_leave");

        ToolResult proposed = gate.call(
                both, world.contextOf(world.alice), world.call("propose_leave", "{\"title\":\"x\",\"confidence\":90}"));
        ToolResult read = gate.call(
                both, world.contextOf(world.alice), world.call("read_leave", "{\"title\":\"x\",\"confidence\":90}"));

        assertThat(proposed.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(seen).singleElement().satisfies(input -> assertThat(input.integer("confidence"))
                .as("버린다 — 바로 할 수 없는 도구가 읽을 값이 아니다")
                .isEmpty());
        assertThat(read.outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
    }

    /**
     * 좁히기만 하는 참조(근무 도구의 모임 칸)는 풀리지 않으면 빼고 부른다 — 다른 칸이 함께 왔든 아니든(실측 10-31: 근무표 칸 없이 지어낸 {@code team:"t1"}로
     * {@code list_my_shifts}가 NOT_FOUND). 풀리는 참조는 그대로 받고, 대상을 가리키는 여느 참조는 여전히 막는다.
     */
    @Test
    void aNarrowingRefThatDoesNotResolveIsDroppedButATargetRefStillFails() {
        EntityKind group = new EntityKind("group", "g");
        List<ToolInput> seen = new ArrayList<>();
        ToolSpec spec = new ToolSpec(
                "read_in_group",
                "read",
                List.of(
                        ToolParam.optionalRef("note", NotesWorld.NOTE, "the note"),
                        ToolParam.optionalRef("group", group, "the group").narrowing()),
                "읽는 중");
        AgentTool reader = NotesWorld.tool(spec, (input, context) -> {
            seen.add(input);
            return ToolOutput.note("read", 1);
        });
        ToolGate gate =
                new ToolGate(List.of(reader), world.refs, (principal, kind, id) -> true, world.log::add, world.json);
        AgentDefinition agentWithReader = NotesWorld.agent("read_in_group");
        UUID note = world.add(world.alice, "Alice dentist").id();
        UUID realGroup = UUID.randomUUID();
        String n1 = world.refs.register(world.conversation, world.alice, NotesWorld.NOTE, note);
        String g1 = world.refs.register(world.conversation, world.alice, group, realGroup);

        ToolResult withNote = gate.call(
                agentWithReader,
                world.contextOf(world.alice),
                world.call("read_in_group", "{\"note\":\"" + n1 + "\",\"group\":\"g9\"}"));
        ToolResult alone = gate.call(
                agentWithReader, world.contextOf(world.alice), world.call("read_in_group", "{\"group\":\"g9\"}"));
        ToolResult real = gate.call(
                agentWithReader,
                world.contextOf(world.alice),
                world.call("read_in_group", "{\"group\":\"" + g1 + "\"}"));
        ToolResult inventedTarget = gate.call(
                agentWithReader,
                world.contextOf(world.alice),
                world.call("read_in_group", "{\"note\":\"n9\",\"group\":\"" + g1 + "\"}"));

        assertThat(withNote.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(alone.outcome()).as("다른 칸이 없어도 뺀다 — 볼 수 있는 것 전부에서 찾는다").isEqualTo(ToolCallOutcome.OK);
        assertThat(real.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(inventedTarget.outcome()).as("대상 칸은 여느 참조처럼 막는다").isEqualTo(ToolCallOutcome.NOT_FOUND);
        assertThat(seen).hasSize(3);
        assertThat(seen.get(0).optionalRef("group")).as("지어낸 참조는 뺀다").isEmpty();
        assertThat(seen.get(0).text("group")).isEmpty();
        assertThat(seen.get(0).optionalRef("note")).contains(note);
        assertThat(seen.get(1).optionalRef("group")).isEmpty();
        assertThat(seen.get(2).optionalRef("group")).contains(realGroup);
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
    void masksARawIdInAResultInsteadOfSendingIt() {
        AgentTool leaky = NotesWorld.tool(
                new ToolSpec("leaky", "leaks", List.of(), "…"),
                (input, context) -> ToolOutput.note("owner", "회의 " + world.bob + " 메모"));
        ToolGate gate = world.gateWith(leaky);

        ToolResult result =
                gate.call(NotesWorld.agent("leaky"), world.contextOf(world.alice), world.call("leaky", "{}"));

        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(result.content()).doesNotContain(world.bob.toString()).contains("회의 (id) 메모");
    }

    @Test
    void aTitleThatLooksLikeAnIdDoesNotStopTheTurn() {
        world.add(world.alice, "회의 123e4567-e89b-12d3-a456-426614174000");

        ToolResult result = world.gate().call(agent, world.contextOf(world.alice), world.call("list_notes", "{}"));

        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(result.content()).contains("회의 (id)").doesNotContain("123e4567");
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

    @Test
    void stopsMakingCardsOnceOneAnswerHasMadeTheLimitButKeepsReading() {
        AgentTool proposing = new AgentTool() {
            @Override
            public ToolSpec spec() {
                return new ToolSpec("propose_card", "make a card", List.of(), "카드 만드는 중");
            }

            @Override
            public ToolOutput execute(
                    com.jaeychoi.omnime.domain.assistant.tool.ToolInput input,
                    com.jaeychoi.omnime.domain.assistant.tool.ToolContext context) {
                context.trail().produced(NotesWorld.NOTE, java.util.UUID.randomUUID());
                return ToolOutput.note("proposed", 1);
            }

            @Override
            public boolean proposes() {
                return true;
            }
        };
        java.util.List<AgentTool> tools = new java.util.ArrayList<>(world.tools());
        tools.add(proposing);
        ToolGate gate = new ToolGate(tools, world.refs, (principal, kind, id) -> true, entry -> {}, world.json, 2);
        AgentDefinition carding = NotesWorld.agent("list_notes", "propose_card");
        var context = world.contextOf(world.alice);

        gate.call(carding, context, world.call("propose_card", "{}"));
        gate.call(carding, context, world.call("propose_card", "{}"));
        ToolResult third = gate.call(carding, context, world.call("propose_card", "{}"));
        ToolResult reading = gate.call(carding, context, world.call("list_notes", "{}"));

        assertThat(third.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(third.content()).contains(ToolGate.PROPOSAL_LIMIT_REACHED);
        assertThat(context.trail().all()).hasSize(2);
        assertThat(reading.content()).contains("Alice dentist");
    }

    /**
     * 이어 찾을 수 있는 도구(묶음 제안)가 상한에 막히면 이번 턴에 "더 있음"을 단다 — 사진 이어 찾기의 기준이 된다. 하나씩 만드는 도구가 막힌 것은
     * 어디까지 만들었는지 말할 수 없어 달지 않는다.
     */
    @Test
    void aContinuableToolBlockedAtTheLimitMarksThatMoreWasLeft() {
        AgentTool batch = cardTool("propose_batch", true);
        AgentTool single = cardTool("propose_card", false);
        java.util.List<AgentTool> tools = new java.util.ArrayList<>(world.tools());
        tools.add(batch);
        tools.add(single);
        ToolGate gate = new ToolGate(tools, world.refs, (principal, kind, id) -> true, entry -> {}, world.json, 1);
        AgentDefinition carding = NotesWorld.agent("propose_batch", "propose_card");
        var singles = world.contextOf(world.alice);
        var batches = world.contextOf(world.alice);

        gate.call(carding, singles, world.call("propose_card", "{}"));
        gate.call(carding, singles, world.call("propose_card", "{}"));
        gate.call(carding, batches, world.call("propose_batch", "{}"));
        ToolResult blocked = gate.call(carding, batches, world.call("propose_batch", "{}"));

        assertThat(blocked.content()).contains(ToolGate.PROPOSAL_LIMIT_REACHED);
        assertThat(singles.continuation().cursor()).isEmpty();
        assertThat(batches.continuation().cursor()).contains(java.time.Instant.parse("2026-11-18T05:00:00Z"));
    }

    private static AgentTool cardTool(String name, boolean continuable) {
        return new AgentTool() {
            @Override
            public ToolSpec spec() {
                return new ToolSpec(name, "make cards", List.of(), "카드 만드는 중");
            }

            @Override
            public ToolOutput execute(
                    com.jaeychoi.omnime.domain.assistant.tool.ToolInput input,
                    com.jaeychoi.omnime.domain.assistant.tool.ToolContext context) {
                context.trail().produced(NotesWorld.NOTE, java.util.UUID.randomUUID());
                context.continuation().made(java.time.Instant.parse("2026-11-18T05:00:00Z"));
                return ToolOutput.note("proposed", 1);
            }

            @Override
            public boolean proposes() {
                return true;
            }

            @Override
            public boolean continuable() {
                return continuable;
            }
        };
    }

    /**
     * 항목 목록 칸은 항목마다 따로 본다 — 모르는 칸·빠진 칸·모양이 다른 값·id 모양 글자는 그 항목만 까닭과 함께 빠지고 나머지는 도구에 간다.
     * 호출 전체를 막지 않는다(2026-10-31 여러 일정 한 번에).
     */
    @Test
    void checksEachItemOfAnObjectListOnItsOwn() {
        List<String> seen = new ArrayList<>();
        AgentTool batch = NotesWorld.tool(
                new ToolSpec(
                        "propose_notes",
                        "notes",
                        List.of(ToolParam.objects(
                                "items",
                                "notes",
                                List.of(ToolParam.text("title", "title"), ToolParam.optionalInteger("rank", "rank")))),
                        "…"),
                (input, context) -> {
                    input.items("items")
                            .forEach(item -> seen.add(item.position() + ":"
                                    + item.input()
                                            .map(fields -> fields.requireText("title"))
                                            .orElse("x " + item.problem())));
                    return ToolOutput.note("seen", seen.size());
                });

        ToolResult result = world.gateWith(batch)
                .call(
                        NotesWorld.agent("propose_notes"),
                        world.contextOf(world.alice),
                        world.call(
                                "propose_notes",
                                "{\"items\":[{\"title\":\"a\"},{\"rank\":1},{\"title\":\"b\",\"color\":\"red\"},"
                                        + "{\"title\":\"c\",\"rank\":\"high\"},{\"title\":\""
                                        + UUID.randomUUID() + "\"},{\"title\":\"d\",\"rank\":2}]}"));

        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(seen)
                .containsExactly(
                        "1:a",
                        "2:x missing field: title",
                        "3:x unknown field: color",
                        "4:x wrong type: rank",
                        "5:x ids are not accepted, use a ref: title",
                        "6:d");
    }

    @Test
    void anObjectListThatIsNotAListOfObjectsIsRejectedAsAWhole() {
        AgentTool batch = NotesWorld.tool(
                new ToolSpec(
                        "propose_notes",
                        "notes",
                        List.of(ToolParam.objects("items", "notes", List.of(ToolParam.text("title", "title")))),
                        "…"),
                (input, context) -> ToolOutput.note("ok", true));

        ToolResult result = world.gateWith(batch)
                .call(
                        NotesWorld.agent("propose_notes"),
                        world.contextOf(world.alice),
                        world.call("propose_notes", "{\"items\":[\"a\"]}"));

        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
    }

    @Test
    void describesTheItemsOfAnObjectListAsClosedObjects() {
        ToolSpec spec = new ToolSpec(
                "propose_notes",
                "notes",
                List.of(ToolParam.objects("items", "notes", List.of(ToolParam.text("title", "title")))),
                "…");

        assertThat(spec.inputSchema(world.json).toString())
                .isEqualTo("{\"type\":\"object\",\"properties\":{\"items\":{\"type\":\"array\",\"items\":"
                        + "{\"type\":\"object\",\"properties\":{\"title\":{\"type\":\"string\",\"description\":\"title\"}},"
                        + "\"required\":[\"title\"],\"additionalProperties\":false},\"description\":\"notes\"}},"
                        + "\"required\":[\"items\"],\"additionalProperties\":false}");
    }

    @Test
    void anItemHoldsNoRefAndNoNestedList() {
        assertThatThrownBy(() -> ToolParam.objects("items", "x", List.of(ToolParam.ref("note", NotesWorld.NOTE, "n"))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ToolParam.objects("items", "x", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** 여럿을 한 번에 만드는 도구는 이 응답에 남은 카드 수를 받는다 — 상한에서 이 응답(맡긴 에이전트까지)이 이미 만든 수를 뺀 것이다. */
    @Test
    void aProposingToolIsToldHowManyCardsThisAnswerHasLeft() {
        List<Integer> told = new ArrayList<>();
        AgentTool proposing = new AgentTool() {
            @Override
            public ToolSpec spec() {
                return new ToolSpec("propose_card", "make a card", List.of(), "카드 만드는 중");
            }

            @Override
            public ToolOutput execute(ToolInput input, ToolContext context) {
                told.add(input.proposalsLeft());
                context.trail().produced(NotesWorld.NOTE, UUID.randomUUID());
                context.trail().produced(NotesWorld.NOTE, UUID.randomUUID());
                return ToolOutput.note("proposed", 2);
            }

            @Override
            public boolean proposes() {
                return true;
            }
        };
        List<AgentTool> tools = new ArrayList<>(world.tools());
        tools.add(proposing);
        ToolGate gate = new ToolGate(tools, world.refs, (principal, kind, id) -> true, entry -> {}, world.json, 5);
        AgentDefinition carding = NotesWorld.agent("propose_card");
        ToolContext context = world.contextOf(world.alice);

        gate.call(carding, context, world.call("propose_card", "{}"));
        gate.call(carding, context.delegatedTo("schedule"), world.call("propose_card", "{}"));
        gate.call(carding, context, world.call("propose_card", "{}"));

        assertThat(told).containsExactly(5, 3, 1);
    }
}
