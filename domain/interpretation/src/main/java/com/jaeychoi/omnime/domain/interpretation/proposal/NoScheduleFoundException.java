package com.jaeychoi.omnime.domain.interpretation.proposal;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 입력에서 일정이라 할 만한 것을 찾지 못한 경우다. 제목이나 시작 시각이 없으면 일정이 아니므로 제안으로
 * 남기지 않는다 — 없는 제목을 지어내거나 시작 시각을 현재로 채우면 사용자가 확인할 수 없는 사실을
 * 만들어내는 것이다.
 */
public class NoScheduleFoundException extends DomainException {

    /**
     * 왜 빈손이었는지. 사용자에게 무엇을 고쳐 말하라고 안내할 근거이므로 예외에 실어 올린다 — 잡을
     * 끝맺는 자리에서 다시 알아낼 방법이 없다.
     */
    private final transient InterpretationFailureReason reason;

    public NoScheduleFoundException(InterpretationFailureReason reason) {
        super("The input does not describe a schedule (" + reason + ")");
        this.reason = reason;
    }

    public InterpretationFailureReason reason() {
        return reason;
    }
}
