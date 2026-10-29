package com.jaeychoi.omnime.domain.roster.check;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/** 배정 한 칸과 그 근무 시간대 — 실제로 언제 시작해 언제 끝나는지. */
record WorkedShift(RosterAssignment cell, ShiftType shift) {

    LocalDate date() {
        return cell.date();
    }

    LocalDateTime start() {
        return shift.startOn(cell.date());
    }

    LocalDateTime end() {
        return shift.endOn(cell.date());
    }

    boolean night() {
        return shift.night();
    }

    /** "데이" — 정오 전에 시작하는 야간 아닌 근무. 야간 → 휴무 → 데이 금지가 이것을 본다. */
    boolean day() {
        return !shift.night() && shift.start().getHour() < 12;
    }
}
