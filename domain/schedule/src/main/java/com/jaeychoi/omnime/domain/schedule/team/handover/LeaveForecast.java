package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.util.List;

/**
 * 이 사람이 모임을 나가면 일정에 생기는 일 — 나가기 전 화면이 보여 준다. {@link DetachFromTeamSchedules}가 실제로 할 일과 같은 규칙으로
 * 센다.
 *
 * @param leavingCalendar 캘린더에서 사라지는 이 모임 일정 수(만든 것·함께하는 것, 지난 것 포함, 숨긴 것 제외)
 * @param needsManager 만든 앞으로 일정 중 관리자를 골라야 하는 것
 * @param deletedOnLeave 만든 앞으로 일정 중 참여자가 없어 지워지는 것
 * @param autoHandedOver 만든 지난 일정 중 가장 먼저 참여한 사람에게 넘어가는 수
 */
public record LeaveForecast(
        int leavingCalendar,
        List<HandoverCandidates> needsManager,
        List<UpcomingSchedule> deletedOnLeave,
        int autoHandedOver) {

    public LeaveForecast {
        needsManager = List.copyOf(needsManager);
        deletedOnLeave = List.copyOf(deletedOnLeave);
    }
}
