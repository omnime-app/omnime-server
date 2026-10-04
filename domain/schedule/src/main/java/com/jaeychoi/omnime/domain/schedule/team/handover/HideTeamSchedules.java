package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 모임이 삭제 대기에 들어가고 되살아나고 완전히 지워질 때의 모임 일정(설계 6절). 숨기면 모두의 캘린더·목록·상세에서 빠지지만 행은
 * 남아 되살릴 수 있다. 완전 삭제는 행을 지운다 — 멤버·응답·빠짐·외부 캘린더 연결은 딸려 지워진다. 모임을 잠근 트랜잭션 안에서 부른다.
 */
@RequiredArgsConstructor
public class HideTeamSchedules {

    private final TeamScheduleRecords records;
    private final Clock clock;

    public void hide(UUID teamId) {
        records.hideTeam(teamId, clock.instant());
    }

    public void unhide(UUID teamId) {
        records.unhideTeam(teamId);
    }

    /** @return 지운 일정 수 */
    public int purge(UUID teamId) {
        return records.deleteTeam(teamId);
    }
}
