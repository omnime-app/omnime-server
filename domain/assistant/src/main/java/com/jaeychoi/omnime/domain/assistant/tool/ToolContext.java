package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;

/**
 * 도구 호출 하나가 누구의 어느 대화에서 왔나. 서버가 만든다 — 모델 입력에서 오지 않는다.
 *
 * @param depth 맡기기의 깊이. 안내 에이전트가 0, 그가 맡긴 전문 에이전트가 1
 * @param turnText 이번 턴에 사람이 한 말. 제안의 원문으로 남는다(맡긴 에이전트가 받은 일 글이 아니라)
 * @param source 들어온 출처 값(공유하기·음성·메신저 제공자). 자동화 설정이 출처 단위라 제안이 쓴다
 * @param trail 이 실행이 만든 것
 * @param requestId 이 턴을 낳은 요청(작업) — 진행 알림이 앱의 어느 말풍선 것인지 가리킨다. 시험에는 없다
 */
public record ToolContext(
        AgentPrincipal principal,
        UUID conversationId,
        String agentKey,
        int depth,
        String turnText,
        Optional<String> source,
        RunTrail trail,
        Optional<UUID> requestId) {
    public ToolContext {
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(conversationId, "conversationId");
        Objects.requireNonNull(agentKey, "agentKey");
        turnText = turnText == null ? "" : turnText;
        source = source == null ? Optional.empty() : source;
        trail = trail == null ? new RunTrail() : trail;
        requestId = requestId == null ? Optional.empty() : requestId;
    }

    public static ToolContext root(AgentPrincipal principal, UUID conversationId, String agentKey) {
        return new ToolContext(
                principal, conversationId, agentKey, 0, "", Optional.empty(), new RunTrail(), Optional.empty());
    }

    public ToolContext forTurn(String turnText, Optional<String> source, Optional<UUID> requestId) {
        return new ToolContext(principal, conversationId, agentKey, depth, turnText, source, trail, requestId);
    }

    public ToolContext delegatedTo(String agentKey) {
        return new ToolContext(principal, conversationId, agentKey, depth + 1, turnText, source, trail, requestId);
    }
}
