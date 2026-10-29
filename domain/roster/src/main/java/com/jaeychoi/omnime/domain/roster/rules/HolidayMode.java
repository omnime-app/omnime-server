package com.jaeychoi.omnime.domain.roster.rules;

/** 공휴일에 필요 인원 표의 어느 숫자를 쓸지. 기본은 주말과 같게(Q2-1). */
public enum HolidayMode {
    /** 평일 공휴일도 주말 숫자로 짠다. */
    WEEKEND,
    /** 공휴일을 평일로 본다. 주말 공휴일은 주말 숫자 그대로다. */
    WEEKDAY,
    /** 공휴일에는 근무가 없다(필요 인원 0). */
    NONE
}
