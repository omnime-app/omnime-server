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

    ToolInput(ObjectNode arguments, Map<String, UUID> refs) {
        this.arguments = arguments;
        this.refs = Map.copyOf(refs);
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
