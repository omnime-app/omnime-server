package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 고치려던 하위 작업이 반영하는 순간의 목록에 하나도 없다. 제안이 기다리는 동안 사용자가 그 줄을 지웠거나
 * 이름을 바꿨다.
 */
public class StepEditsNothingToApplyException extends DomainException {

    public StepEditsNothingToApplyException(UUID scheduleId) {
        super("None of the step edits match schedule " + scheduleId + " any more");
    }
}
