package com.jaeychoi.omnime.domain.team.schedule;

import java.util.Optional;

/**
 * 모임 한 줄에 싣는 일정 쪽 요약 — 내 캘린더의 다음 일정과 내가 관리하는 일정에 기다리는 참여 신청 수. 읽을 때 센다.
 *
 * @param next 내 캘린더(내가 만들었거나 멤버인 일정)에서 이 모임의 다음 일정. 내다보는 기간(92일) 안에 없으면 비어 있다
 * @param pendingApplications 내가 관리하는 이 모임 일정에 기다리는 참여 신청 수
 */
public record TeamScheduleGlance(Optional<NextTeamSchedule> next, int pendingApplications) {

    private static final TeamScheduleGlance NONE = new TeamScheduleGlance(Optional.empty(), 0);

    /** 다음 일정도 기다리는 신청도 없다. */
    public static TeamScheduleGlance none() {
        return NONE;
    }
}
