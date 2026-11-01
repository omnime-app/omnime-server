package com.jaeychoi.omnime.app.api.config.assistant;

import com.jaeychoi.omnime.domain.assistant.AgentCatalog;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentTurnLog;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentTurnRecord;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentTurnStore;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 턴마다 턴 기록(agent_turns)에 한 줄 — 맡은 에이전트의 지시문 판과 함께(사용량 장부와 같은 방식으로 찾는다). 남기지 못해도 턴은 그대로
 * 끝난다 — 실패는 경고 한 줄로 삼킨다(사용자 id·글은 싣지 않는다).
 */
@Slf4j
@RequiredArgsConstructor
public final class RecordingAgentTurns implements AgentTurnLog {
    private final AgentTurnStore store;
    private final RegistryAgentPrompts prompts;
    private final AgentCatalog agents;

    @Override
    public void record(AgentTurnRecord turn) {
        try {
            store.save(turn, prompts.versionOf(agents.require(turn.agentKey()).promptKey()));
        } catch (RuntimeException failure) {
            log.warn("could not record agent turn {} ({}): {}", turn.turnId(), turn.agentKey(), failure.toString());
        }
    }
}
