package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.support.common.DomainException;

/** 지금 자리에서는 그 답을 할 수 없다(409) — 참여 요청을 받지 않았거나, 이미 참여 중인데 못 간다고 했다(그것은 나가기다). */
public class TeamScheduleAnswerNotAllowedException extends DomainException {

    public TeamScheduleAnswerNotAllowedException(UUID scheduleId, MyPlace place, TeamScheduleAnswer answer) {
        super("cannot answer " + answer + " to schedule " + scheduleId + " from " + place);
    }
}
