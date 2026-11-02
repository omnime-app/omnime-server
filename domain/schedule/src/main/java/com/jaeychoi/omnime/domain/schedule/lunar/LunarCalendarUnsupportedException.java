package com.jaeychoi.omnime.domain.schedule.lunar;

import com.jaeychoi.omnime.support.common.DomainException;

/** 지원하지 않는 음력 달력이다. 지금은 한국 음력({@code KOREAN})만 받는다. */
public class LunarCalendarUnsupportedException extends DomainException {

    public LunarCalendarUnsupportedException(String name) {
        super("Unsupported lunar calendar: " + name);
    }
}
