package com.jaeychoi.omnime.domain.interpretation.job;

/**
 * 해석 파이프라인이 밖으로 알리는 사건. 값은 그대로 SSE 이벤트 이름이 되므로 클라이언트 계약이다 —
 * 이름을 바꾸면 앱이 받지 못한다.
 */
public enum InterpretationEventType {
    /** 잡 하나가 끝났다. 결과가 제안인지 "일정 없음"인지는 잡을 조회해서 안다. */
    INTERPRETATION_COMPLETED("interpretation.completed"),
    /** 확인이 필요한 제안이 AI Inbox에 쌓였다. */
    PROPOSAL_CREATED("proposal.created"),
    /** 자동 확정이 허용되어 일정이 바로 만들어졌다. */
    SCHEDULE_CONFIRMED("schedule.confirmed"),
    /** 에이전트가 도구를 쓰기 시작했다. 앱이 "○○ 보는 중"을 그린다. */
    AGENT_PROGRESS("agent.progress");

    private final String wireName;

    InterpretationEventType(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    public static InterpretationEventType ofWireName(String wireName) {
        for (InterpretationEventType type : values()) {
            if (type.wireName.equals(wireName)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown interpretation event type: " + wireName);
    }
}
