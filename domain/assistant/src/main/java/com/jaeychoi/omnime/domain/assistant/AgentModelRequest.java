package com.jaeychoi.omnime.domain.assistant;

import java.util.List;
import java.util.Objects;

import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

/**
 * 모델 한 번 부르기.
 *
 * <p>{@code principal}과 {@code agentKey}는 모델에게 가지 않는다 — 어댑터가 사용량 장부와 모델 고르기에만 쓴다.
 */
public record AgentModelRequest(
        String agentKey,
        String systemPrompt,
        List<AgentMessage> messages,
        List<ToolSpec> tools,
        AgentPrincipal principal) {
    public AgentModelRequest {
        Objects.requireNonNull(agentKey, "agentKey");
        Objects.requireNonNull(systemPrompt, "systemPrompt");
        Objects.requireNonNull(principal, "principal");
        messages = List.copyOf(messages);
        tools = List.copyOf(tools);
    }
}
