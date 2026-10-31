package com.jaeychoi.omnime.domain.assistant;

import java.time.Duration;

/**
 * 에이전트 한 번이 넘지 못하는 선.
 *
 * <p>요청 하나의 최악 비용은 이 네 값으로 정해진다 — 모델 호출은 {@code maxSteps}번에 상한에 닿았을 때 말로만 답하는 한 번을
 * 더한 것을, 모델에게 돌려주는 도구 결과는 한 번에 {@code toolResultChars}자를 넘지 않는다.
 *
 * @param maxSteps 도구를 부를 수 있는 모델 부르기 횟수. 닿으면 도구 없이 말로 답하는 부르기가 한 번 더 붙는다
 * @param maxToolCallsPerStep 모델 답 한 번에서 실행하는 도구 호출 수. 넘는 호출은 버린다
 * @param maxToolCalls 실행 전체의 도구 호출 수. 닿으면 더 실행하지 않고 말로 답하는 부르기 한 번으로 끝난다
 * @param toolResultChars 도구 결과 하나를 모델에게 돌려줄 때의 글자 수. 넘는 항목은 잘라 내고 잘렸다고 알린다
 * @param maxDuration 실행 전체의 시간. 넘으면 다음 모델 부르기 전에 멈춘다 — 작업 처리기는 실행이 일정 시간
 *     ({@code worker.running-timeout}) 넘게 "진행 중"이면 죽은 것으로 보고 다시 돌린다. 그보다 짧아야 같은 요청이 두 번 돌지 않는다
 */
public record AgentLimits(
        int maxSteps, int maxToolCallsPerStep, int maxToolCalls, int toolResultChars, Duration maxDuration) {
    /**
     * 시간 상한의 기본값. 멈추는 것은 다음 모델 부르기 앞이라 마지막 부르기가 주 모델 읽기 제한(40초)과 보조(20초)만큼 더 걸릴 수
     * 있다 — 50 + 40 + 20 + 연결 10이 작업 처리기의 진행 중 제한(120초) 안에 든다. 셋 중 하나를 바꾸면 나머지도 같이 본다.
     */
    public static final Duration DEFAULT_DURATION = Duration.ofSeconds(50);

    public AgentLimits {
        if (maxSteps < 1 || maxToolCallsPerStep < 1 || maxToolCalls < 1 || toolResultChars < 64) {
            throw new IllegalArgumentException("agent limits must be positive");
        }
        maxDuration = maxDuration == null ? DEFAULT_DURATION : maxDuration;
    }

    public AgentLimits(int maxSteps, int maxToolCallsPerStep, int maxToolCalls, int toolResultChars) {
        this(maxSteps, maxToolCallsPerStep, maxToolCalls, toolResultChars, DEFAULT_DURATION);
    }
}
