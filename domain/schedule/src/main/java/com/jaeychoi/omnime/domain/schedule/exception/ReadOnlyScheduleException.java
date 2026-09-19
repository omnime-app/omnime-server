package com.jaeychoi.omnime.domain.schedule.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 외부 캘린더가 원본을 가진 일정을 사용자 경로로 고치거나 지우려 했다. 원본에서 바꾸면 다음 동기화가
 * 따라온다. 요청이 잘못된 것이 아니라 일정의 상태와 맞지 않으므로 409다.
 */
public class ReadOnlyScheduleException extends DomainException {

    public ReadOnlyScheduleException(UUID scheduleId) {
        super("Schedule is read-only because an external calendar owns it: " + scheduleId);
    }
}
