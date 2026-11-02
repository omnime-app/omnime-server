package com.jaeychoi.omnime.domain.schedule.lunar;

import java.util.Arrays;
import java.util.Optional;

/**
 * 어느 나라 음력인가. 나라마다 1일이 정해지는 시각(한국 시각·베이징 시각…)이 달라 같은 날도 하루씩 어긋날 수 있어 달력마다 자료 파일을
 * 따로 둔다({@code lunar/<이름>.json}). 지금은 한국 음력 하나다 — 다른 나라를 더할 때 값과 파일만 더한다(설계 9절).
 */
public enum LunarCalendarKind {
    KOREAN("lunar/korean.json");

    private final String resource;

    LunarCalendarKind(String resource) {
        this.resource = resource;
    }

    /** 이 달력의 자료 파일(클래스패스). */
    public String resource() {
        return resource;
    }

    /** 이 달력의 음력 달 자료. 처음 부를 때 한 번 읽는다. */
    public LunarCalendar table() {
        return LunarCalendar.of(this);
    }

    /**
     * 이름으로 찾는다. 모르는 이름·빈 이름은 받지 않는다.
     *
     * @throws LunarCalendarUnsupportedException 지원하지 않는 달력이다
     */
    public static LunarCalendarKind require(String name) {
        return named(name).orElseThrow(() -> new LunarCalendarUnsupportedException(name));
    }

    public static Optional<LunarCalendarKind> named(String name) {
        return Arrays.stream(values()).filter(kind -> kind.name().equals(name)).findFirst();
    }
}
