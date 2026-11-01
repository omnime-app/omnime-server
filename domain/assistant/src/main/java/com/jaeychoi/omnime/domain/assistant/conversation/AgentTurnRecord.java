package com.jaeychoi.omnime.domain.assistant.conversation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.tool.TurnMeter;

/**
 * 턴 하나의 운영 기록 — 누가 맡았고, 얼마나 걸렸고, 무엇을 얼마나 불렀고, 어떻게 끝났나. 대화 글은 담지 않는다.
 *
 * @param requestId 이 턴을 낳은 요청(해석 작업). 시험처럼 요청 없이 돈 턴은 비어 있다
 * @param agentKey 턴을 맡은 에이전트(앞문이 고른 것). 정해 둔 한 줄로 끝났으면 부른 쪽이 정한 에이전트다
 * @param routeReason 앞문이 그 길을 고른 까닭 — 정해 둔 낱말만(사용자 글이 아니다)
 * @param cost 모델 부르기 비용의 합(달러). {@code costKnown}이 거짓이면 아는 것만 더한 값이다
 */
public record AgentTurnRecord(
        UUID turnId,
        Optional<UUID> requestId,
        UUID userId,
        AgentChannel channel,
        String agentKey,
        String routeReason,
        Instant startedAt,
        long latencyMs,
        int modelCalls,
        BigDecimal cost,
        boolean costKnown,
        Outcome outcome,
        List<TurnMeter.ToolCallMark> toolCalls) {

    public enum Outcome {
        /** 말로 답했다(정해 둔 한 줄 포함). */
        ANSWERED,
        /** 제안·카드를 하나 이상 만들었다. */
        CARD,
        /** 부르기·도구 호출 상한에서 멈췄다. */
        LIMITED,
        /** 시간 상한에서 멈췄다. */
        TIMED_OUT,
        /** 예외로 끝났다. */
        FAILED
    }

    public AgentTurnRecord {
        Objects.requireNonNull(turnId, "turnId");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(agentKey, "agentKey");
        Objects.requireNonNull(startedAt, "startedAt");
        Objects.requireNonNull(outcome, "outcome");
        requestId = requestId == null ? Optional.empty() : requestId;
        routeReason = routeReason == null ? "" : routeReason;
        cost = cost == null ? BigDecimal.ZERO : cost;
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public int toolCallCount() {
        return toolCalls.size();
    }

    public int toolRefusals() {
        return (int) toolCalls.stream().filter(TurnMeter.ToolCallMark::refused).count();
    }
}
