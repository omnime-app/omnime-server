package com.jaeychoi.omnime.domain.schedule.lunar;

import java.time.LocalDate;

import com.jaeychoi.omnime.support.common.DomainException;

/** 시작 날(일정 시간대)이 받은 음력 날이 아니다 — 앱이 셈한 양력 날을 서버가 자료로 다시 셈해 맞지 않았다. */
public class LunarDateMismatchException extends DomainException {

    public LunarDateMismatchException(LocalDate solar, ScheduleLunar lunar, LunarDate actual) {
        super("Start date " + solar + " is lunar " + describe(actual) + ", not " + lunar.describe());
    }

    private static String describe(LunarDate date) {
        return date.year() + "-" + (date.leap() ? "leap " : "") + date.month() + "-" + date.day();
    }
}
