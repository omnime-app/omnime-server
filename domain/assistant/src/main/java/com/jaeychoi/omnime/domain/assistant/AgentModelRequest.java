package com.jaeychoi.omnime.domain.assistant;

import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

/**
 * 모델 한 번 부르기.
 *
 * <p>{@code principal}과 {@code agentKey}는 모델에게 가지 않는다 — 어댑터가 사용량 장부와 모델 고르기에만 쓴다.
 *
 * @param images 이번 턴의 사진. 어댑터가 <b>마지막 사람 말</b>(이번 턴의 말)에 붙인다 — 앞 턴의 사진은 다시 보내지 않는다
 * @param answerOnly 이번에는 도구를 부르지 말고 말로 답하라 — 상한에 닿기 전 마지막 부르기다({@link AgentRunner}). 도구 정의는 그대로 보낸다(앞
 *     줄의 도구 호출을 읽고 접두어 캐시도 맞게). 어댑터가 도구 고르기를 끈다
 * @param turnId 이 부르기가 든 턴 — 모델에게 가지 않는다. 사용량 장부가 턴별로 비용을 묶는 열쇠다. 턴 밖의 부르기(시험)는 비어 있다
 */
public record AgentModelRequest(
        String agentKey,
        String systemPrompt,
        List<AgentMessage> messages,
        List<ToolSpec> tools,
        AgentPrincipal principal,
        List<URI> images,
        boolean answerOnly,
        UUID turnId) {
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
            AgentPrincipal principal,
            List<URI> images,
            boolean answerOnly) {
        this(agentKey, systemPrompt, messages, tools, principal, images, answerOnly, null);
    }

    public AgentModelRequest(
            String agentKey,
            String systemPrompt,
            List<AgentMessage> messages,
            List<ToolSpec> tools,
            AgentPrincipal principal) {
        this(agentKey, systemPrompt, messages, tools, principal, List.of(), false);
    }

    public AgentModelRequest(
            String agentKey,
            String systemPrompt,
            List<AgentMessage> messages,
            List<ToolSpec> tools,
            AgentPrincipal principal,
            List<URI> images) {
        this(agentKey, systemPrompt, messages, tools, principal, images, false);
    }
}
