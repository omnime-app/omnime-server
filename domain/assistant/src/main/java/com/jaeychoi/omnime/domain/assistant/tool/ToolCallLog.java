package com.jaeychoi.omnime.domain.assistant.tool;

import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;

/**
 * 도구 호출마다 한 줄. 거절이 갑자기 늘면 누가 지시를 심었다는 신호다.
 *
 * @param dropped 도구가 돌려줬지만 이 사람이 볼 수 없어 관문이 뺀 수. 0이 아니면 도구 쪽 잘못이다
 */
public interface ToolCallLog {
    void record(Entry entry);

    record Entry(
            AgentPrincipal principal,
            String agentKey,
            String toolName,
            ToolCallOutcome outcome,
            int returned,
            int dropped) {}

    ToolCallLog NONE = entry -> {};
}
