package com.jaeychoi.omnime.domain.roster;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 근무 일정 하나가 가리키는 근무 — 어느 근무표(이름)의 누구의 어느 날 어느 근무 시간대·포지션인가.
 *
 * @param rosterTitle 근무표 이름(풀어 둔 글)
 * @param position 포지션 없는 근무 규칙이면 비어 있다
 * @param memberId 그 근무를 하는 사람(칸의 주인)의 근무 멤버 번호
 * @param userId 그 사람의 회원 번호 — 일정의 주인
 * @param date 근무 날
 */
public record ScheduledShift(
        UUID scheduleId,
        UUID rosterId,
        UUID teamId,
        String rosterTitle,
        ShiftType shift,
        Position position,
        UUID memberId,
        UUID userId,
        LocalDate date) {

    /** 게시된 칸의 열쇠 — 그 칸에 걸린 근무 바꾸기를 찾는다. */
    public CellKey cell() {
        return new CellKey(memberId, date, shift.id());
    }
}
