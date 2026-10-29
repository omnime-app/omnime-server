package com.jaeychoi.omnime.domain.roster.publish;

import java.time.LocalDate;
import java.util.List;

/**
 * 한 사람의 하루 근무가 게시 사이에 어떻게 바뀌었나 — 알림의 "12월 12일(토) 오픈 → 마감". 그날의 근무 이름을 앞뒤로 든다(비면 쉬는 날).
 * 근무는 같은데 포지션만 바뀌었으면 이름에 포지션을 붙인다("오픈 · 바리스타 → 오픈 · 캐셔").
 */
public record ShiftDayChange(LocalDate date, List<String> before, List<String> after) {

    public ShiftDayChange {
        before = List.copyOf(before);
        after = List.copyOf(after);
    }
}
