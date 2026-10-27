package com.jaeychoi.omnime.domain.assistant;

import java.util.List;

import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;

/** 모델의 답 한 번. 도구 호출 부탁이 있으면 실행기는 그것을 처리하고 다시 묻고, 없으면 끝난다. */
public record AgentModelReply(String text, List<ToolCall> toolCalls) {
    public AgentModelReply {
        text = text == null ? "" : text;
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public static AgentModelReply answer(String text) {
        return new AgentModelReply(text, List.of());
    }

    public static AgentModelReply calls(ToolCall... calls) {
        return new AgentModelReply("", List.of(calls));
    }

    public boolean hasToolCalls() {
        return !toolCalls.isEmpty();
    }
}
