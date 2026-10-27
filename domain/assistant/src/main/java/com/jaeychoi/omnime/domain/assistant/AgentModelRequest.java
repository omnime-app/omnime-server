package com.jaeychoi.omnime.domain.assistant;

import java.net.URI;
import java.util.List;
import java.util.Objects;

import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

/**
 * 모델 한 번 부르기.
 *
 * <p>{@code principal}과 {@code agentKey}는 모델에게 가지 않는다 — 어댑터가 사용량 장부와 모델 고르기에만 쓴다.
 *
 * @param images 이번 턴의 사진. 어댑터가 <b>마지막 사람 말</b>(이번 턴의 말)에 붙인다 — 앞 턴의 사진은 다시 보내지 않는다
 */
public record AgentModelRequest(
        String agentKey,
        String systemPrompt,
        List<AgentMessage> messages,
        List<ToolSpec> tools,
        AgentPrincipal principal,
        List<URI> images) {
    public AgentModelRequest {
        Objects.requireNonNull(agentKey, "agentKey");
        Objects.requireNonNull(systemPrompt, "systemPrompt");
        Objects.requireNonNull(principal, "principal");
        messages = List.copyOf(messages);
        tools = List.copyOf(tools);
        images = images == null ? List.of() : List.copyOf(images);
    }

    public AgentModelRequest(
            String agentKey,
            String systemPrompt,
            List<AgentMessage> messages,
            List<ToolSpec> tools,
            AgentPrincipal principal) {
        this(agentKey, systemPrompt, messages, tools, principal, List.of());
    }
}
