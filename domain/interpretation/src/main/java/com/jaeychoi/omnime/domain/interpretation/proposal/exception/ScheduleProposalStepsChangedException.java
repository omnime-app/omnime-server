package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 제안으로 고친 하위 작업을 되돌리려는데, 그 뒤에 누군가 그 일정의 하위 작업을 또 고쳤다(줄·순서·체크, 반복 일정이면 어느 회차의 체크든).
 * 되돌리면 그 수정이 사라지므로 되돌리지 않는다(2026-10-29 결정). 앱은 되돌리기 줄을 거둔다.
 */
public class ScheduleProposalStepsChangedException extends DomainException {

    public ScheduleProposalStepsChangedException(UUID scheduleId) {
        super("Steps of schedule " + scheduleId + " changed after the proposal was applied");
    }
}
