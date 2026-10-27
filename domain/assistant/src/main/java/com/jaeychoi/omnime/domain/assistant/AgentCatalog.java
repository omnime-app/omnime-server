package com.jaeychoi.omnime.domain.assistant;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 운영에 있는 에이전트들. 조립할 때 한 번 만든다. */
public record AgentCatalog(Map<String, AgentDefinition> definitions) {
    public AgentCatalog {
        definitions = Map.copyOf(definitions);
    }

    public static AgentCatalog of(AgentDefinition... definitions) {
        return new AgentCatalog(
                Arrays.stream(definitions).collect(Collectors.toMap(AgentDefinition::key, Function.identity())));
    }

    public Optional<AgentDefinition> find(String key) {
        return Optional.ofNullable(definitions.get(key));
    }

    public AgentDefinition require(String key) {
        return find(key).orElseThrow(() -> new IllegalArgumentException("unknown agent: " + key));
    }
}
