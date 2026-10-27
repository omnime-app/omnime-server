package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.Objects;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;

/** 모델의 부탁 하나: "도구 {@code name}을 {@code arguments}로 불러 달라". {@code id}는 결과를 짝지을 때 쓴다. */
public record ToolCall(String id, String name, JsonNode arguments) {
    public ToolCall {
        Objects.requireNonNull(id, "id");
        name = name == null ? "" : name;
        arguments = arguments == null ? NullNode.getInstance() : arguments;
    }
}
