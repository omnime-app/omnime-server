package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 반영하려는 대상 일정이 더 이상 없다. 사용자가 인박스를 열어 둔 사이에 그 일정을 지웠으면 난다.
 *
 * <p>{@link ConfirmedScheduleMutator}가 지키는 실패 계약이다. 확정 일정은 {@code domain:schedule}의
 * 것이고 이 모듈은 그 모듈을 알지 못하므로, 저쪽의 "없다"를 이쪽이 아는 말로 바꾸는 일은 두 도메인을
 * 함께 보는 {@code app:api}가 한다.
 *
 * <p><b>없는 일정과 남의 일정을 가르지 않는다.</b> 확정 일정 조회가 둘을 같은 결과로 다루기 때문이다 —
 * 존재 여부를 감추려고 일부러 그렇게 돼 있고, 여기서 갈라 보여 주면 그 감춤이 풀린다.
 */
public class ScheduleTargetGoneException extends DomainException {

    public ScheduleTargetGoneException(UUID scheduleId, Throwable cause) {
        super("Schedule " + scheduleId + " is no longer available to change", cause);
    }
}
