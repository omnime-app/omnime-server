package com.jaeychoi.omnime.domain.roster;

import java.util.UUID;

/**
 * 게시된 칸 하나와 그 칸이 만든 근무 일정.
 *
 * @param scheduleId 이어진 모임 일정. 만들지 못했으면(그 멤버가 모임을 떠났다) 비어 있다
 */
public record LinkedCell(RosterAssignment cell, UUID scheduleId) {}
