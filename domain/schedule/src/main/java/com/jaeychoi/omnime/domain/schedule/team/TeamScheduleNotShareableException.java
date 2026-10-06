package com.jaeychoi.omnime.domain.schedule.team;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 모임 일정은 공유하지 않는다(409) — 사람은 모임의 요청·신청으로 들어온다. 링크를 만들거나 공유를 멈추면(함께하는 사람을 모두 빼면)
 * 모임의 참여자가 사라진다.
 */
public class TeamScheduleNotShareableException extends DomainException {

    public TeamScheduleNotShareableException(UUID scheduleId) {
        super("schedule " + scheduleId + " is a team schedule and cannot be shared");
    }
}
