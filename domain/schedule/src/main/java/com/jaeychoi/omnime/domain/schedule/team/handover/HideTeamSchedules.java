package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 모임이 완전히 지워질 때의 모임 일정(설계 6절). 삭제 대기·운영자 숨김 동안에는 일정을 고치지 않는다 — 모임 상태로 모두의 캘린더·목록·상세에서
 * 빠지고, 되살리거나 숨김을 풀면 그대로 다시 보인다(재설계 PR-D, 전에는 일정마다 숨긴 때를 찍었다). 완전 삭제는 행을 지우지 않고 지움 표시로
 * 남긴다 — 다시 보이거나 되살아나는 길은 없다(분석용). 모임을 잠근 트랜잭션 안에서 부른다.
 */
@RequiredArgsConstructor
public class HideTeamSchedules {

    private final TeamScheduleRecords records;

    /** @return 새로 지움 표시한 일정 수 */
    public int purge(UUID teamId) {
        return records.deleteTeam(teamId);
    }
}
