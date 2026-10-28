package com.jaeychoi.omnime.domain.assistant;

import java.math.BigDecimal;

/**
 * 모델 한 번 부르기에 든 토큰과 비용. 사용량 장부에 반복마다 한 줄씩 적는다. 제공자가 비용을 싣지 않으면 {@code costKnown}이
 * 거짓이다.
 */
public record AgentUsage(int promptTokens, int completionTokens, int cachedTokens, boolean costKnown, BigDecimal cost) {
    public AgentUsage {
        cost = cost == null ? BigDecimal.ZERO : cost;
    }

    public static AgentUsage unreported() {
        return new AgentUsage(0, 0, 0, false, BigDecimal.ZERO);
    }
}
