package com.jaeychoi.omnime.domain.assistant.conversation;

import java.time.Instant;

/** 에이전트 턴 기록(agent_turns·agent_tool_calls)을 쓰고 보관 기간이 지난 것을 지운다. */
public interface AgentTurnStore {

    /**
     * @param promptVersion 턴을 맡은 에이전트의 지시문 판
     */
    void save(AgentTurnRecord turn, String promptVersion);

    /** 시작이 {@code turnsBefore}보다 이른 턴(과 그 도구 호출), 부른 때가 {@code toolCallsBefore}보다 이른 도구 호출을 지운다. */
    Pruned prune(Instant turnsBefore, Instant toolCallsBefore);

    record Pruned(int turns, int toolCalls) {}
}
