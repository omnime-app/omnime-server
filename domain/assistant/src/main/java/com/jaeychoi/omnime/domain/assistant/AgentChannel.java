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
    EXTERNAL_MCP,
    /**
     * 문의·신고 분류. 사람이 보고 있지 않고, 앱의 Omni와 다른 관문·다른 도구 묶음으로만 돈다 — 사용자의 일정·메모·모임을 보는 도구가
     * 아예 없다.
     */
    SUPPORT;

    /**
     * 앞 턴을 이어 가는 길인가. 앱의 대화만 그렇다 — 분석은 일정 하나마다, 메신저는 묶음 하나마다 따로다. 이어 가면 다른 일정·다른 방의
     * 내용이 다음 실행에 다시 실려 비용만 늘고 대상이 섞인다.
     */
    public boolean continuesConversation() {
        return this == APP;
    }
}
