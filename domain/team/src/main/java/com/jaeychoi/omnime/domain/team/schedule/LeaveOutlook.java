package com.jaeychoi.omnime.domain.team.schedule;

import java.util.List;

/**
 * 모임을 나가면 일정에 생기는 일(나가기 전 화면 D7·D7c).
 *
 * @param schedulesLeavingCalendar 내 캘린더에서 사라지는 이 모임 일정 수 — 내가 만든 것과 함께하는 것, 지난 것까지(숨긴 것 제외)
 * @param needsManager 내가 만든 앞으로 일정 중 관리자를 골라야 하는 것과 후보
 * @param deletedOnLeave 내가 만든 앞으로 일정 중 함께하는 사람이 없어 나가면 지워지는 것
 * @param autoHandedOver 내가 만든 지난 일정 중 가장 먼저 참여한 사람에게 저절로 넘어가는 수
 */
public record LeaveOutlook(
        int schedulesLeavingCalendar,
        List<ScheduleHandover> needsManager,
        List<UpcomingTeamSchedule> deletedOnLeave,
        int autoHandedOver) {

    public LeaveOutlook {
        needsManager = List.copyOf(needsManager);
        deletedOnLeave = List.copyOf(deletedOnLeave);
    }

    /** 일정이 하나도 걸리지 않았다. */
    public static LeaveOutlook none() {
        return new LeaveOutlook(0, List.of(), List.of(), 0);
    }
}
