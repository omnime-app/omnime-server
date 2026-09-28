package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 고치려던 코스의 곳이 반영하는 순간의 코스에 하나도 없고, 더할 곳도 없다. 제안이 기다리는 동안 사용자가 그 곳을 지웠거나, 고른
 * 여정의 코스에 말한 곳이 없다.
 */
public class CourseEditsNothingToApplyException extends DomainException {

    public CourseEditsNothingToApplyException(UUID scheduleId) {
        super("None of the course edits match schedule " + scheduleId + " any more");
    }
}
