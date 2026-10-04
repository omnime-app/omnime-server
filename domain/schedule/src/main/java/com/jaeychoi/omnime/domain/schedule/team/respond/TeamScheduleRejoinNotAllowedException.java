package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.support.common.DomainException;

/** 내 캘린더에 다시 넣을 수 없다(409) — 팀원 모두의 일정(기념일)이 아니거나, 스스로 뺀 자리가 아니다. */
public class TeamScheduleRejoinNotAllowedException extends DomainException {

    public TeamScheduleRejoinNotAllowedException(UUID scheduleId, MyPlace place) {
        super("cannot rejoin schedule " + scheduleId + " from " + place);
    }
}
