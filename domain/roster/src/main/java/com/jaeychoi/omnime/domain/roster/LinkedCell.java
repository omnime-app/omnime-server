package com.jaeychoi.omnime.domain.roster;

import java.util.UUID;

/**
 * 게시된 칸 하나와 그 칸이 만든 근무 일정.
 *
 * @param scheduleId 이어진 모임 일정. 만들지 못했으면(그 멤버가 모임을 떠났다) 비어 있다
 * @param swapId 근무 바꾸기로 바뀐 칸이면 그 요청 — 게시된 표가 "바뀐 칸"을 그린다. 아니면 비어 있다
 */
public record LinkedCell(RosterAssignment cell, UUID scheduleId, UUID swapId) {

    /** 근무 바꾸기로 바뀌지 않은 칸. */
    public LinkedCell(RosterAssignment cell, UUID scheduleId) {
        this(cell, scheduleId, null);
    }
}
