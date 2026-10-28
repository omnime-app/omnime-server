package com.jaeychoi.omnime.domain.assistant.tool;

/** 도구 호출 하나가 어떻게 끝났나. 기록에는 그대로, 모델에게는 {@link #modelError()}로 간다. */
public enum ToolCallOutcome {
    OK(""),
    /** 그런 도구가 없다. */
    UNKNOWN_TOOL("UNKNOWN_TOOL"),
    /** 도구는 있지만 이 에이전트에게 허락되지 않았다. 모델에게는 없는 도구와 같게 보인다. */
    NOT_ALLOWED("UNKNOWN_TOOL"),
    INVALID_INPUT("INVALID_INPUT"),
    /** 없거나, 볼 수 없거나, 이 대화의 참조가 아니다. 셋을 가르지 않는다 — 있는지 떠보지 못하게. */
    NOT_FOUND("NOT_FOUND");

    private final String modelError;

    ToolCallOutcome(String modelError) {
        this.modelError = modelError;
    }

    public String modelError() {
        return modelError;
    }
}
