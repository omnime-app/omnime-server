package com.jaeychoi.omnime.domain.schedule.team;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 모임 일정의 성격을 그렇게 바꿀 수 없다(409). 기념일과 다른 성격 사이는 오가지 못한다 — 기념일은 팀원 모두가 참여자이고 요청·신청이
 * 없어, 바꾸면 누가 참여자인지가 통째로 달라진다(2026-10-04 결정).
 */
public class TeamScheduleTypeChangeNotAllowedException extends DomainException {

    public TeamScheduleTypeChangeNotAllowedException(UUID scheduleId, TeamCategoryType from, TeamCategoryType to) {
        super("schedule " + scheduleId + " cannot change from " + from + " to " + to);
    }
}
