package com.jaeychoi.omnime.domain.roster.view;

import java.time.LocalDate;
import java.util.List;

import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 오늘 근무 — 근무 시간대마다 그날 근무하는 사람. "오늘"은 근무표의 시간대로 센 날이다(근무하는 곳의 날). 근무가 없는 근무 시간대는 빠진다.
 */
public record TodayShifts(LocalDate date, List<Shift> shifts, MemberAccounts accounts) {

    public TodayShifts {
        shifts = List.copyOf(shifts);
    }

    /** @param people 그 근무의 칸, 포지션 차례 */
    public record Shift(ShiftType shift, List<RosterAssignment> people) {

        public Shift {
            people = List.copyOf(people);
        }

        public int headcount() {
            return people.size();
        }
    }
}
