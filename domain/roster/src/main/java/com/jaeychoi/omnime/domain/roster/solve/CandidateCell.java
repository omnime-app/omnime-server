package com.jaeychoi.omnime.domain.roster.solve;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;

/** 대안의 칸 하나 — 누가 그날 그 근무를 그 포지션으로. 고르면 배정 한 칸이 된다. */
public record CandidateCell(UUID memberId, LocalDate date, String shiftId, String positionId) {

    public static final Comparator<CandidateCell> ORDER = Comparator.comparing(CandidateCell::date)
            .thenComparing(CandidateCell::memberId)
            .thenComparing(CandidateCell::shiftId)
            .thenComparing(cell -> cell.positionId() == null ? "" : cell.positionId());

    public static CandidateCell of(RosterAssignment cell) {
        return new CandidateCell(cell.memberId(), cell.date(), cell.shiftId(), cell.positionId());
    }

    public CellKey key() {
        return new CellKey(memberId, date, shiftId);
    }

    public RosterAssignment toAssignment(AssignmentOrigin origin) {
        return new RosterAssignment(memberId, date, shiftId, positionId, origin, false, false);
    }
}
