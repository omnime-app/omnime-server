package com.jaeychoi.omnime.domain.schedule.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * id가 없거나, 있지만 다른 사용자 소유인 경우다. 둘을 구분해서 노출하지 않는다.
 *
 * <p>다른 사용자의 일정에 접근했다는 사실을 403으로 알려주면 그 id가 존재한다는 정보를 노출하게 된다.
 * 소유하지 않은 일정도 존재하지 않는 일정과 똑같이 404로 다룬다.
 */
public class ScheduleNotFoundException extends DomainException {

    public ScheduleNotFoundException(UUID scheduleId) {
        super("Schedule not found: " + scheduleId);
    }
}
