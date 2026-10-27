package com.jaeychoi.omnime.domain.assistant;

import java.util.Objects;
import java.util.Set;

/**
 * 에이전트 하나 — 어느 지시문으로, 어떤 도구만 쓰고, 어디서 멈추는가.
 *
 * <p>반복과 관문은 일정을 모른다. 무엇을 다루는 에이전트인지는 지시문과 도구 묶음이 전부 정한다. 일정 밖의 일을
 * 맡기려면 도구와 이 정의를 더하면 되고, 반복은 그대로다.
 *
 * @param toolNames 이 에이전트가 부를 수 있는 도구. 여기 없는 도구는 모델이 이름을 대도 실행하지 않는다
 * @param answersInWords 말로 답하는가. 메신저처럼 사람이 없는 길은 끈다 — 모델이 글을 내도 버린다
 */
public record AgentDefinition(
        String key, String promptKey, Set<String> toolNames, AgentLimits limits, boolean answersInWords) {
    public AgentDefinition {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(promptKey, "promptKey");
        Objects.requireNonNull(limits, "limits");
        toolNames = Set.copyOf(toolNames);
    }

    public boolean allows(String toolName) {
        return toolNames.contains(toolName);
    }
}
