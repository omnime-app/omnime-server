package com.jaeychoi.omnime.domain.assistant;

/**
 * 에이전트 한 번이 넘지 못하는 선.
 *
 * <p>요청 하나의 최악 비용은 이 네 값으로 정해진다 — 모델 호출은 {@code maxSteps}번을, 모델에게 돌려주는 도구 결과는
 * 한 번에 {@code toolResultChars}자를 넘지 않는다.
 *
 * @param maxSteps 모델을 부르는 횟수
 * @param maxToolCallsPerStep 모델 답 한 번에서 실행하는 도구 호출 수. 넘는 호출은 버린다
 * @param maxToolCalls 실행 전체의 도구 호출 수. 닿으면 그 자리에서 멈춘다
 * @param toolResultChars 도구 결과 하나를 모델에게 돌려줄 때의 글자 수. 넘는 항목은 잘라 내고 잘렸다고 알린다
 */
public record AgentLimits(int maxSteps, int maxToolCallsPerStep, int maxToolCalls, int toolResultChars) {
    public AgentLimits {
        if (maxSteps < 1 || maxToolCallsPerStep < 1 || maxToolCalls < 1 || toolResultChars < 64) {
            throw new IllegalArgumentException("agent limits must be positive");
        }
    }
}
