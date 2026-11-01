package com.jaeychoi.omnime.domain.assistant.conversation;

/**
 * 턴마다 운영 기록 한 줄({@link AgentTurnRecord}). 관리 콘솔의 에이전트 화면이 읽는다.
 *
 * <p>기록은 턴의 일이 아니다 — 남기지 못해도 턴은 그대로 끝나야 한다. 채우는 쪽이 실패를 삼킨다.
 */
public interface AgentTurnLog {
    void record(AgentTurnRecord turn);

    AgentTurnLog NONE = turn -> {};
}
