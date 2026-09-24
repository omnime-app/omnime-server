package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 종일 일정에 분 단위 이동("30분 뒤로")을 얹으려 했다. 종일 일정에는 옮길 시각이 없다.
 *
 * <p>해석이 대상을 정했을 때는 미리 그 칸을 빼지만, 사용자가 나중에 종일 일정을 골라 수락하면 여기서 걸린다. 대상이
 * 여럿이면 그 대상만 건너뛰고, 전부 걸리면 제안은 대기로 돌아간다({@code ALL_DAY_TIME_SHIFT}).
 */
public class AllDayTimeShiftException extends DomainException {

    public AllDayTimeShiftException(UUID scheduleId) {
        super("Schedule " + scheduleId + " is all-day and has no time to shift by minutes");
    }
}
