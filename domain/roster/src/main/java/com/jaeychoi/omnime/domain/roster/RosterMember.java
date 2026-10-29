package com.jaeychoi.omnime.domain.roster;

import java.util.List;
import java.util.UUID;

/**
 * 근무할 멤버 한 사람. "누가 무엇을 할 수 있다"는 근무 규칙이 아니라 여기 있다 — 멤버는 근무표마다 다를 수 있다.
 *
 * @param positionIds 할 수 있는 포지션. 포지션 없는 근무 규칙이면 비어 있다
 * @param weeklyMaxDays 이 사람만의 한 주 최대 근무 일수. 비면 근무 조건 그대로
 */
public record RosterMember(UUID userId, List<String> positionIds, Integer weeklyMaxDays, MemberJoin joined) {

    public static final int MAX_WEEKLY_DAYS = 7;

    public RosterMember {
        positionIds = List.copyOf(positionIds == null ? List.of() : positionIds);
    }

    /** 이 포지션을 할 수 있나. 포지션 없는 근무 규칙의 칸({@code null})은 누구나 할 수 있다. */
    public boolean canDo(String positionId) {
        return positionId == null || positionIds.contains(positionId);
    }
}
