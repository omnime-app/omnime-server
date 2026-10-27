package com.jaeychoi.omnime.domain.assistant;

/** 에이전트 실행이 들어온 길. 길마다 쓸 수 있는 에이전트와 도구가 다르다. */
public enum AgentChannel {
    /** 앱의 AI 대화. 사람이 보고 있다. */
    APP,
    /** 일정 상세의 AI 분석. */
    ANALYSIS,
    /** 메신저 묶음. 사람이 없다 — 말 답도, 남에게 알림 가는 도구도 없다. */
    MESSENGER,
    /** 바깥 AI 앱이 MCP로 부른 것. */
    EXTERNAL_MCP
}
