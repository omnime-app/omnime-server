package com.jaeychoi.omnime.domain.assistant.tool;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentUsage;

/**
 * 턴 하나가 쓴 것을 센다 — 모델 부르기 수·비용, 도구 호출과 그 결과. 맡긴 에이전트도 같은 계량기를 쓴다({@link ToolContext}가
 * 함께 넘긴다). 턴이 끝나면 운영 기록(agent_turns) 한 줄이 된다.
 *
 * <p>대화 글·도구 입력·도구 결과는 담지 않는다 — 도구 이름과 결과 종류, 걸린 시간뿐이다.
 */
public final class TurnMeter {
    private final UUID turnId;
    private int modelCalls;
    private BigDecimal cost = BigDecimal.ZERO;
    private boolean costUnknown;
    private final List<ToolCallMark> toolCalls = new ArrayList<>();

    /**
     * @param agentKey 도구를 부른 에이전트(맡긴 에이전트면 그 에이전트)
     */
    public record ToolCallMark(String agentKey, String tool, ToolCallOutcome outcome, long latencyMs) {
        public ToolCallMark {
            Objects.requireNonNull(agentKey, "agentKey");
            Objects.requireNonNull(tool, "tool");
            Objects.requireNonNull(outcome, "outcome");
        }

        /** 관문이 거절했다 — 없는 도구·허락 안 된 도구·잘못된 입력·볼 수 없는 것. */
        public boolean refused() {
            return outcome != ToolCallOutcome.OK;
        }
    }

    /**
     * @param cost 모델 부르기 비용의 합(달러). 제공자가 한 번이라도 비용을 알려 주지 않았으면 {@code costKnown}이 거짓이다 — 아는 것만 더한
     *     값이라 실제보다 작다
     */
    public record Reading(int modelCalls, BigDecimal cost, boolean costKnown, List<ToolCallMark> toolCalls) {
        public Reading {
            toolCalls = List.copyOf(toolCalls);
        }

        public long refusals() {
            return toolCalls.stream().filter(ToolCallMark::refused).count();
        }
    }

    public TurnMeter(UUID turnId) {
        this.turnId = Objects.requireNonNull(turnId, "turnId");
    }

    public UUID turnId() {
        return turnId;
    }

    public synchronized void modelCalled(AgentUsage usage) {
        modelCalls++;
        if (usage.costKnown()) {
            cost = cost.add(usage.cost());
        } else {
            costUnknown = true;
        }
    }

    public synchronized void toolCalled(String agentKey, String tool, ToolCallOutcome outcome, long latencyMs) {
        toolCalls.add(new ToolCallMark(agentKey, tool, outcome, Math.max(0, latencyMs)));
    }

    public synchronized Reading read() {
        return new Reading(modelCalls, cost, !costUnknown, toolCalls);
    }
}
