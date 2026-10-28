package com.jaeychoi.omnime.domain.assistant;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;

/**
 * 대화의 한 줄. 모델에게 보내는 것이자 대화 기억에 남는 것이다.
 *
 * <p>모델은 기억이 없어서, 실행기는 부를 때마다 이 줄들을 통째로 다시 보낸다.
 */
public record AgentMessage(Role role, String text, List<ToolCall> toolCalls, Optional<String> toolCallId) {
    public enum Role {
        USER,
        ASSISTANT,
        TOOL
    }

    public AgentMessage {
        Objects.requireNonNull(role, "role");
        text = text == null ? "" : text;
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        toolCallId = toolCallId == null ? Optional.empty() : toolCallId;
    }

    public static AgentMessage user(String text) {
        return new AgentMessage(Role.USER, text, List.of(), Optional.empty());
    }

    public static AgentMessage assistant(String text, List<ToolCall> toolCalls) {
        return new AgentMessage(Role.ASSISTANT, text, toolCalls, Optional.empty());
    }

    public static AgentMessage toolResult(String toolCallId, String content) {
        return new AgentMessage(Role.TOOL, content, List.of(), Optional.of(toolCallId));
    }
}
