package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 관문을 지난 입력. 칸 모양은 이미 맞고, 참조 칸은 이 사람이 볼 수 있는 id로 풀려 있다.
 *
 * <p>도구는 원래 글자 대신 {@link #ref(String)}로 id를 받는다. 참조가 아닌 칸에서 id를 꺼낼 길은 없다.
 */
public final class ToolInput {
    private final ObjectNode arguments;
    private final Map<String, UUID> refs;
    private final Map<String, List<ToolItem>> items;
    private final int proposalsLeft;

    ToolInput(ObjectNode arguments, Map<String, UUID> refs) {
        this(arguments, refs, Map.of(), 0);
    }

    ToolInput(ObjectNode arguments, Map<String, UUID> refs, Map<String, List<ToolItem>> items, int proposalsLeft) {
        this.arguments = arguments;
        this.refs = Map.copyOf(refs);
        this.items = Map.copyOf(items);
        this.proposalsLeft = proposalsLeft;
    }

    /**
     * 항목 목록 칸({@link ToolParam#objects})의 항목들, 보낸 차례대로. 어긋난 항목도 까닭과 함께 들어 있다 — 도구가 그 항목만 빼고 까닭을 결과에
     * 담는다. 칸이 없으면 비어 있다.
     */
    public List<ToolItem> items(String name) {
        return items.getOrDefault(name, List.of());
    }

    /**
     * 제안·카드를 만드는 도구({@link AgentTool#proposes})가 이 호출에서 더 만들 수 있는 수 — 한 응답의 상한에서 이 응답(맡긴 에이전트까지)이 이미
     * 만든 수를 뺀 것이다. 관문이 센다. 여럿을 한 번에 만드는 도구만 읽는다(하나짜리는 관문이 부르기 전에 막는다).
     */
    public int proposalsLeft() {
        return proposalsLeft;
    }

    public Optional<String> text(String name) {
        JsonNode node = arguments.get(name);
        return node == null || node.isNull() ? Optional.empty() : Optional.of(node.asText());
    }

    public String requireText(String name) {
        return text(name).orElseThrow(() -> new IllegalStateException("missing validated param: " + name));
    }

    public Optional<Long> integer(String name) {
        JsonNode node = arguments.get(name);
        return node == null || node.isNull() ? Optional.empty() : Optional.of(node.asLong());
    }

    public Optional<Boolean> bool(String name) {
        JsonNode node = arguments.get(name);
        return node == null || node.isNull() ? Optional.empty() : Optional.of(node.asBoolean());
    }

    public List<String> texts(String name) {
        JsonNode node = arguments.get(name);
        List<String> values = new ArrayList<>();
        if (node != null && node.isArray()) {
            node.forEach(item -> values.add(item.asText()));
        }
        return List.copyOf(values);
    }

    /** 빠져도 되는 참조 칸({@link ToolParam#optionalRef}). 없으면 비어 있다. */
    public Optional<UUID> optionalRef(String name) {
        return Optional.ofNullable(refs.get(name));
    }

    public UUID ref(String name) {
        UUID id = refs.get(name);
        if (id == null) {
            throw new IllegalStateException("not a resolved ref param: " + name);
        }
        return id;
    }
}
