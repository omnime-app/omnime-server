package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.Objects;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;

/**
 * 도구 호출 하나가 누구의 어느 대화에서 왔나. 서버가 만든다 — 모델 입력에서 오지 않는다.
 *
 * @param depth 맡기기의 깊이. 안내 에이전트가 0, 그가 맡긴 전문 에이전트가 1
 */
public record ToolContext(AgentPrincipal principal, UUID conversationId, String agentKey, int depth) {
    public ToolContext {
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(conversationId, "conversationId");
        Objects.requireNonNull(agentKey, "agentKey");
    }

    public static ToolContext root(AgentPrincipal principal, UUID conversationId, String agentKey) {
        return new ToolContext(principal, conversationId, agentKey, 0);
    }

    public ToolContext delegatedTo(String agentKey) {
        return new ToolContext(principal, conversationId, agentKey, depth + 1);
    }
}
