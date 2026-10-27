package com.jaeychoi.omnime.domain.assistant.tool;

import com.jaeychoi.omnime.support.common.DomainException;

/** 도구 호출을 받아 주지 않는다. 실행이 멈추지 않고, 모델에게 짧은 오류로 돌아간다. */
public final class ToolRejectedException extends DomainException {
    private final ToolCallOutcome outcome;
    private final String detail;

    private ToolRejectedException(ToolCallOutcome outcome, String detail) {
        super("tool call rejected: " + outcome);
        this.outcome = outcome;
        this.detail = detail;
    }

    public static ToolRejectedException notFound() {
        return new ToolRejectedException(ToolCallOutcome.NOT_FOUND, "");
    }

    /** {@code detail}은 모델에게 간다. 모델이 낸 입력에 관한 말만 쓴다 — 서버 안쪽 사정을 담지 않는다. */
    public static ToolRejectedException invalidInput(String detail) {
        return new ToolRejectedException(ToolCallOutcome.INVALID_INPUT, detail);
    }

    public ToolCallOutcome outcome() {
        return outcome;
    }

    public String detail() {
        return detail;
    }
}
