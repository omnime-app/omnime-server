package com.jaeychoi.omnime.domain.roster;

import java.time.LocalTime;
import java.util.List;

import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 시험의 근무 규칙 본보기 — 화면 기획의 "카페 기본"과 같은 모양. 포지션 바리스타(B)·캐셔(C), 근무 시간대 D 오픈 07~15 · E 마감
 * 15~23 · N 나이트 22~07. 필요 인원은 D·E에 바리스타 1·캐셔 1(주말 2·1), 나이트는 바리스타 1.
 */
public final class RosterFixtures {

    public static final String BARISTA = "barista";
    public static final String CASHIER = "cashier";
    public static final String OPEN = "open";
    public static final String CLOSE = "close";
    public static final String NIGHT = "night";

    private RosterFixtures() {}

    public static List<Position> positions() {
        return List.of(new Position(BARISTA, "바리스타", "바"), new Position(CASHIER, "캐셔", "캐"));
    }

    public static List<ShiftType> shifts() {
        return List.of(
                ShiftType.of(OPEN, "오픈", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, null, "blue"),
                ShiftType.of(CLOSE, "마감", "E", LocalTime.of(15, 0), LocalTime.of(23, 0), 60, null, "orange"),
                ShiftType.of(NIGHT, "나이트", "N", LocalTime.of(22, 0), LocalTime.of(7, 0), 60, null, "purple"));
    }

    public static List<Demand> demand() {
        return List.of(
                new Demand(OPEN, BARISTA, 1, 2),
                new Demand(OPEN, CASHIER, 1, 1),
                new Demand(CLOSE, BARISTA, 1, 2),
                new Demand(CLOSE, CASHIER, 1, 1),
                new Demand(NIGHT, BARISTA, 1, 1));
    }

    /** 기본 조건(모두 켬)으로 된 카페 근무 규칙. */
    public static RuleBook cafe() {
        return RuleBook.of(positions(), shifts(), demand(), HolidayMode.WEEKEND, null, List.of());
    }

    /** 조건과 짝만 바꾼 카페 근무 규칙. */
    public static RuleBook cafe(List<Condition> conditions, List<Pair> pairs) {
        return RuleBook.of(positions(), shifts(), demand(), HolidayMode.WEEKEND, conditions, pairs);
    }

    public static RuleBook cafe(HolidayMode holidayMode) {
        return RuleBook.of(positions(), shifts(), demand(), holidayMode, null, List.of());
    }
}
