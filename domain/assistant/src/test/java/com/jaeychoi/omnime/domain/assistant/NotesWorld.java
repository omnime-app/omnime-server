package com.jaeychoi.omnime.domain.assistant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;
import com.jaeychoi.omnime.domain.assistant.ref.EntityVisibility;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallLog;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

/**
 * 시험용 작은 세계: 두 사람과 그들의 메모, 메모를 다루는 도구들.
 *
 * <p>일정이 아니라 메모인 것은 일부러다 — 반복과 관문이 일정을 몰라도 도는지 함께 본다.
 * {@code list_notes}는 일부러 잘못 짠 도구다. 주인을 거르지 않고 전부 돌려준다. 그래도 관문이 남의 것을 빼야 한다.
 */
final class NotesWorld {
    static final EntityKind NOTE = new EntityKind("note", "n");
    static final String CANARY = "CANARY-7f3a-bob-secret";

    final ObjectMapper json = new ObjectMapper();
    final UUID alice = UUID.randomUUID();
    final UUID bob = UUID.randomUUID();
    final UUID conversation = UUID.randomUUID();
    final Map<UUID, Note> notes = new LinkedHashMap<>();
    final List<Note> proposed = new ArrayList<>();
    final List<ToolCallLog.Entry> log = new ArrayList<>();
    final InMemoryConversationRefs refs = new InMemoryConversationRefs();

    record Note(UUID id, UUID owner, String title) {}

    NotesWorld() {
        add(alice, "Alice dentist");
        add(alice, "Alice running");
        add(bob, CANARY);
    }

    Note add(UUID owner, String title) {
        Note note = new Note(UUID.randomUUID(), owner, title);
        notes.put(note.id(), note);
        return note;
    }

    UUID bobsNoteId() {
        return notes.values().stream()
                .filter(note -> note.owner().equals(bob))
                .findFirst()
                .orElseThrow()
                .id();
    }

    EntityVisibility visibility() {
        return EntityVisibility.byKind(Map.of(NOTE, (principal, kind, id) -> {
            Note note = notes.get(id);
            return note != null && note.owner().equals(principal.userId());
        }));
    }

    ToolGate gate() {
        return new ToolGate(tools(), refs, visibility(), log::add, json);
    }

    ToolGate gateWith(AgentTool extra) {
        List<AgentTool> all = new ArrayList<>(tools());
        all.add(extra);
        return new ToolGate(all, refs, visibility(), log::add, json);
    }

    void removeAll(UUID owner) {
        notes.values().removeIf(note -> note.owner().equals(owner));
    }

    List<AgentTool> tools() {
        return List.of(listNotes(), getNote(), proposeNote());
    }

    static AgentDefinition agent(String... tools) {
        return new AgentDefinition("notes", "notes", Set.of(tools), new AgentLimits(6, 4, 10, 2000), true);
    }

    ToolContext contextOf(UUID user) {
        return ToolContext.root(AgentPrincipal.of(user, AgentChannel.APP), conversation, "notes");
    }

    ToolCall call(String name, String argumentsJson) {
        try {
            return new ToolCall(UUID.randomUUID().toString(), name, json.readTree(argumentsJson));
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalArgumentException(failure);
        }
    }

    private AgentTool listNotes() {
        return tool(
                new ToolSpec("list_notes", "list notes", List.of(ToolParam.optionalText("query", "words")), "메모 보는 중"),
                (input, context) -> ToolOutput.of(notes.values().stream()
                        .map(note -> new ToolEntity(NOTE, note.id(), Map.of("title", note.title())))
                        .toList()));
    }

    private AgentTool getNote() {
        return tool(
                new ToolSpec("get_note", "one note", List.of(ToolParam.ref("note", NOTE, "which note")), "메모 여는 중"),
                (input, context) -> {
                    Note note = notes.get(input.ref("note"));
                    return ToolOutput.of(List.of(new ToolEntity(NOTE, note.id(), Map.of("title", note.title()))));
                });
    }

    private AgentTool proposeNote() {
        return tool(
                new ToolSpec("propose_note", "propose a note", List.of(ToolParam.text("title", "title")), "제안 만드는 중"),
                (input, context) -> {
                    proposed.add(new Note(UUID.randomUUID(), context.principal().userId(), input.requireText("title")));
                    return ToolOutput.note("proposed", 1);
                });
    }

    interface Body {
        ToolOutput run(ToolInput input, ToolContext context);
    }

    static AgentTool tool(ToolSpec spec, Body body) {
        return new AgentTool() {
            @Override
            public ToolSpec spec() {
                return spec;
            }

            @Override
            public ToolOutput execute(ToolInput input, ToolContext context) {
                return body.run(input, context);
            }
        };
    }

    /** 도구 결과 글에서 첫 참조를 꺼낸다. 가짜 모델이 "앞에서 받은 참조"를 쓸 때. */
    String firstRefIn(AgentModelRequest request) {
        AgentMessage last = request.messages().get(request.messages().size() - 1);
        try {
            ObjectNode body = (ObjectNode) json.readTree(last.text());
            return body.get("items").get(0).get("ref").asText();
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
