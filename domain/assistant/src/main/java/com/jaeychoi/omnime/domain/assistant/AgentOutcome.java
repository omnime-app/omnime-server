package com.jaeychoi.omnime.domain.assistant;

import java.util.List;
import java.util.Optional;

/**
 * 실행 한 번의 끝.
 *
 * @param answer 사람에게 보일 답 글. 말로 답하지 않는 에이전트이거나 상한에서 멈췄으면 비어 있다
 * @param added 이번 실행이 대화에 더한 줄들(사용자 말부터). 대화 기억에 그대로 남긴다
 */
public record AgentOutcome(Optional<String> answer, List<AgentMessage> added, Ending ending, int toolCalls) {
    public enum Ending {
        /** 모델이 도구 부탁 없이 답했다. */
        ANSWERED,
        /** 모델 부르기 횟수 상한에서 멈췄다. */
        STEP_LIMIT,
        /** 도구 호출 수 상한에서 멈췄다. */
        TOOL_LIMIT,
        /** 시간 상한에서 멈췄다. */
        TIME_LIMIT
    }

    public AgentOutcome {
        answer = answer == null ? Optional.empty() : answer;
        added = List.copyOf(added);
    }
}
