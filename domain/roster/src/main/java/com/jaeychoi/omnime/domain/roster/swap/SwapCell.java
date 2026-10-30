package com.jaeychoi.omnime.domain.roster.swap;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;

/**
 * 근무 바꾸기에 걸린 칸 하나 — 바꾸기 전 값(roster_swap_cells). 수락·승인·반영 때 게시된 칸이 이것과 다르면 요청은 STALE로 닫힌다.
 *
 * @param side 요청한 사람의 칸(FROM) / 맞교환 상대의 칸(TO)
 * @param positionId 포지션 없는 근무 규칙이면 비어 있다
 */
public record SwapCell(Side side, UUID userId, LocalDate date, String shiftId, String positionId) {

    public enum Side {
        /** 요청한 사람이 내놓는 칸. */
        FROM,
        /** 맞교환 상대가 내놓는 칸 — 맞교환에만 있다. */
        TO
    }

    public static SwapCell of(Side side, RosterAssignment cell) {
        return new SwapCell(side, cell.userId(), cell.date(), cell.shiftId(), cell.positionId());
    }

    public CellKey key() {
        return new CellKey(userId, date, shiftId);
    }

    /** 게시된 칸 그대로인가 — 사람·날·근무·포지션이 같다. */
    public boolean matches(RosterAssignment cell) {
        return key().equals(cell.key()) && java.util.Objects.equals(positionId, cell.positionId());
    }
}
