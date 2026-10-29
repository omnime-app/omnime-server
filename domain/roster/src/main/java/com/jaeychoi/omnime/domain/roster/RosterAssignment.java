package com.jaeychoi.omnime.domain.roster;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 배정 한 칸 — 그 사람이 그날 그 근무를 그 포지션으로 한다. 한 근무 = 한 포지션(Q3).
 *
 * @param positionId 포지션 없는 근무 규칙이면 비어 있다
 * @param waived 이번만 허용·조건 무시하고 추가 — 이 칸이 든 조건 어김은 "허용됨"으로 보인다
 */
public record RosterAssignment(
        UUID userId, LocalDate date, String shiftId, String positionId, AssignmentOrigin origin, boolean waived) {

    public static RosterAssignment manual(UUID userId, LocalDate date, String shiftId, String positionId) {
        return new RosterAssignment(userId, date, shiftId, positionId, AssignmentOrigin.MANUAL, false);
    }

    public CellKey key() {
        return new CellKey(userId, date, shiftId);
    }

    public RosterAssignment withWaived(boolean value) {
        return new RosterAssignment(userId, date, shiftId, positionId, origin, value);
    }
}
