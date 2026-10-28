package com.jaeychoi.omnime.app.api.config.assistant;

import com.jaeychoi.omnime.domain.assistant.tool.ToolCallLog;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;

import lombok.extern.slf4j.Slf4j;

/**
 * 도구 호출마다 한 줄 — 누가·어느 에이전트·어떤 도구·몇 건·결과. 입력과 결과의 글은 남기지 않는다(사용자 데이터).
 *
 * <p>관문이 남의 것을 빼야 했으면({@code dropped}) 도구 쪽 잘못이라 경고로 남긴다. 거절(NOT_FOUND·UNKNOWN_TOOL·INVALID_INPUT)이
 * 갑자기 늘면 누가 지시를 심었다는 신호다 — 경고 수로 알림을 건다.
 */
@Slf4j
public final class LoggedToolCalls implements ToolCallLog {

    @Override
    public void record(Entry entry) {
        if (entry.dropped() > 0) {
            log.warn(
                    "agent tool {} returned {} item(s) the user cannot see; dropped by the gate (user {}, agent {})",
                    entry.toolName(),
                    entry.dropped(),
                    entry.principal().userId(),
                    entry.agentKey());
        }
        if (entry.outcome() == ToolCallOutcome.OK) {
            log.info("agent tool {} ok: {} item(s) (agent {})", entry.toolName(), entry.returned(), entry.agentKey());
            return;
        }
        log.warn(
                "agent tool call rejected: {} {} (user {}, agent {}, channel {})",
                entry.toolName(),
                entry.outcome(),
                entry.principal().userId(),
                entry.agentKey(),
                entry.principal().channel());
    }
}
