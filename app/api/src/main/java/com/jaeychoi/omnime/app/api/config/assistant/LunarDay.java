package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarKind;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;

/**
 * 사람이 말한 음력 날("음력 9월 20일", "음력 윤6월 20일", "음력 9.20", 달 없이 "음력 1일"). 모델은 음력을 셈하지 않고 말한 그대로 도구의 날 칸에
 * 적고({@code shared/schedule-kinds.txt}), 양력 날은 서버가 음력 달 자료로 찾는다 — 한국 음력은 한국 시각 기준이라 모델이 아는 중국 농력과 날이
 * 어긋난다. "음 9.20"처럼 "음력"을 줄인 꼴은 받지 않는다("음…"은 말버릇과 겹친다).
 *
 * <p>지금은 한국 음력 하나다(사람마다 음력을 고르게 되면 그 사람의 달력을 쓴다, 설계 9절).
 *
 * @param month 음력 달(1~12). 달 없이 말했으면({@code "매달 음력 1일"}) 비어 있다
 * @param day 음력 일(1~30)
 * @param leap 윤달이라고 말했는가
 */
record LunarDay(Integer month, int day, boolean leap) {
    static final LunarCalendarKind CALENDAR = LunarCalendarKind.KOREAN;

    /** "음력 [윤]M월 D일", "음력 [윤]M.D"·"M/D", "음력 D일". */
    private static final String DAY = "음력\\s*(윤\\s*)?(?:([0-9]{1,2})\\s*월\\s*([0-9]{1,2})\\s*일"
            + "|([0-9]{1,2})\\s*[./]\\s*([0-9]{1,2})|([0-9]{1,2})\\s*일)";

    private static final Pattern SAID = Pattern.compile(DAY);
    /** 날 칸 하나가 통째로 음력 날(뒤에 시각이 붙을 수 있다): "음력 9월 20일", "음력 9월 20일 19:00", "음력 9월 20일T19:00". */
    private static final Pattern FIELD =
            Pattern.compile("^\\s*" + DAY + "\\s*(?:T|\\s)?\\s*(?:([0-9]{1,2}):([0-9]{2}))?\\s*$");
    /** 해마다 돌아오는 날 — 생일·기일·기념일. */
    private static final Pattern YEARLY = Pattern.compile("생일|생신|기일|제사|기념일");
    /** 그날의 모임 — "생신 식사"는 그 시각의 보통 일정이다. */
    private static final Pattern GATHERING = Pattern.compile("식사|파티|모임|저녁|점심|아침|잔치");
    /** 달마다 — "매달 음력 1일". */
    private static final Pattern MONTHLY = Pattern.compile("(매달|매월)\\s*음력");

    /** 말 안에서 처음 나온 음력 날. 없거나 있을 수 없는 날(13월·31일)이면 비어 있다. */
    static Optional<LunarDay> in(String said) {
        if (said == null) {
            return Optional.empty();
        }
        Matcher found = SAID.matcher(said);
        return found.find() ? of(found) : Optional.empty();
    }

    /** 말 안에 음력 날이 몇 번 나오는가. */
    static int count(String said) {
        return said == null ? 0 : (int) SAID.matcher(said).results().count();
    }

    /**
     * 날 칸에 양력 날({@code said}, 종일)을 적은 항목이 이 턴({@code turn})의 하나뿐인 음력 날을 가리키는가 — 그렇다면 그 음력 날이다. 가리킨다고
     * 보는 것은 둘뿐이다: 옛 지시문의 꼴(양력 칸에 적힌 달·날 그대로 + 메모에 "음력")과, 모델이 스스로 셈한 날(그 양력 날이 바로 그 음력 날,
     * 실측 10-31). 성격·반복만으로는 아니다 — 한 말에 같이 든 양력 기념일("아빠 생신 3월 5일")을 음력 날로 덮었다(2026-11-02 점검).
     */
    static Optional<Written> meantInTurn(String turn, String said, Optional<String> notes) {
        if (said == null || said.length() > 10 || count(turn) != 1) {
            return Optional.empty();
        }
        Optional<LunarDay> day = in(turn);
        boolean pointed = notes.filter(text -> text.contains("음력")).isPresent()
                || day.filter(lunar -> lunar.isOn(said)).isPresent();
        return pointed ? day.map(lunar -> new Written(lunar, Optional.empty())) : Optional.empty();
    }

    /** 양력 날 칸("2027-04-09")의 그 날이 이 음력 날인가. 읽히지 않거나 자료 밖이면 아니다. */
    private boolean isOn(String solar) {
        LocalDate date;
        try {
            date = LocalDate.parse(solar);
        } catch (DateTimeParseException notADate) {
            return false;
        }
        return CALENDAR.table()
                .lunarOf(date)
                .filter(found -> (month == null || found.month() == month) && found.day() == day)
                .isPresent();
    }

    /** 음력 날을 뺀 메모. 남는 것이 없으면 비어 있다(옛 지시문이 메모에 적던 "음력 9월 20일"). */
    static Optional<String> withoutLunarWords(String notes) {
        if (notes == null) {
            return Optional.empty();
        }
        String left = SAID.matcher(notes).replaceAll("").replaceAll("^[\\s·,()]+|[\\s·,()]+$", "");
        return left.isBlank() ? Optional.empty() : Optional.of(left);
    }

    /**
     * 날 칸 하나가 음력 날인가 — 그렇다면 그 날과 함께 적힌 시각. 칸이 양력 날("2026-11-04")이면 비어 있다.
     *
     * @throws ToolRejectedException 음력이라고 적었는데 모양이 틀렸거나 있을 수 없는 날이다(13월·31일·25시)
     */
    static Optional<Written> written(String value, String field) {
        if (value == null || !value.contains("음력")) {
            return Optional.empty();
        }
        Matcher found = FIELD.matcher(value);
        if (!found.matches()) {
            throw ToolRejectedException.invalidInput(
                    field + " for a lunar date must look like 음력 9월 20일, 음력 윤6월 20일, or 음력 9월 20일 19:00");
        }
        LunarDay day = of(found)
                .orElseThrow(
                        () -> ToolRejectedException.invalidInput(field + " is not a lunar date: month 1-12, day 1-30"));
        LocalTime time = null;
        if (found.group(7) != null) {
            int hour = Integer.parseInt(found.group(7));
            int minute = Integer.parseInt(found.group(8));
            if (hour > 23 || minute > 59) {
                throw ToolRejectedException.invalidInput(field + " has a time that does not exist");
            }
            time = LocalTime.of(hour, minute);
        }
        return Optional.of(new Written(day, Optional.ofNullable(time)));
    }

    private static Optional<LunarDay> of(Matcher found) {
        boolean leap = found.group(1) != null;
        Integer month;
        int day;
        if (found.group(2) != null) {
            month = Integer.parseInt(found.group(2));
            day = Integer.parseInt(found.group(3));
        } else if (found.group(4) != null) {
            month = Integer.parseInt(found.group(4));
            day = Integer.parseInt(found.group(5));
        } else {
            month = null;
            day = Integer.parseInt(found.group(6));
        }
        if ((month != null && (month < 1 || month > 12)) || day < 1 || day > 30 || (month == null && leap)) {
            return Optional.empty();
        }
        return Optional.of(new LunarDay(month, day, leap));
    }

    /** 생일·기념일 같은 해마다 도는 날이고 그날의 모임이 아니다. */
    static boolean yearly(String said) {
        return YEARLY.matcher(said).find() && !GATHERING.matcher(said).find();
    }

    /** "매달 음력 …" — 음력 달마다 도는 날이다. */
    static boolean monthly(String said) {
        return MONTHLY.matcher(said).find();
    }

    /**
     * 오늘({@code today})부터 처음 오는 이 음력 날 — 양력 날과, 사람이 말한 음력 날(달 없이 말했으면 그 날의 달을 채운다). 윤달로 말했는데 그해에
     * 그 윤달이 없으면 같은 달 평달, 그 달에 30일이 없으면 마지막 날이다(매년 회차의 규칙과 같다). 자료 범위 밖이면 비어 있다 — 짐작해서 다른 날을
     * 대지 않는다.
     */
    Optional<Start> nextFrom(LocalDate today) {
        Optional<ScheduleLunar> said = month == null
                ? ScheduleLunar.nextDayOnOrAfter(CALENDAR, day, today)
                : Optional.of(new ScheduleLunar(CALENDAR, month, day, leap));
        return said.flatMap(lunar -> lunar.nextOnOrAfter(today).map(date -> new Start(date, lunar)));
    }

    /** 사람이 말한 꼴("음력 윤6월 20일"). */
    String words() {
        return "음력 " + (leap ? "윤" : "") + (month == null ? "" : month + "월 ") + day + "일";
    }

    /**
     * 날 칸에 적힌 음력 날과 시각.
     *
     * @param time 함께 적은 시각. 없으면 종일이다
     */
    record Written(LunarDay day, Optional<LocalTime> time) {

        /**
         * 그 날({@code from})부터 처음 오는 그 음력 날.
         *
         * @throws ToolRejectedException 음력 달 자료(음력 1900~2049년) 밖이다. 다른 날을 짐작하지 않는다
         */
        Start startFrom(LocalDate from, String field) {
            return day.nextFrom(from)
                    .orElseThrow(() -> ToolRejectedException.invalidInput(field
                            + ": this lunar date is outside the lunar calendar data (lunar years "
                            + CALENDAR.table().firstYear() + "-"
                            + CALENDAR.table().lastYear()
                            + "); propose nothing and tell the user it cannot be added"));
        }

        boolean allDay() {
            return time.isEmpty();
        }

        /** 그 날의 시작(그 사람의 시간대) — 시각이 없으면 그날 0시(종일). */
        OffsetDateTime at(LocalDate date, ZoneId zone) {
            return time.map(clock -> date.atTime(clock).atZone(zone).toOffsetDateTime())
                    .orElseGet(() -> date.atStartOfDay(zone).toOffsetDateTime());
        }
    }

    /**
     * 음력 날의 첫 양력 날.
     *
     * @param date 양력 날
     * @param lunar 사람이 말한 음력 날(달을 채운 것). 반복에 맞추는 일은 받는 쪽이 한다({@link ScheduleLunar#fittedTo})
     */
    record Start(LocalDate date, ScheduleLunar lunar) {}
}
