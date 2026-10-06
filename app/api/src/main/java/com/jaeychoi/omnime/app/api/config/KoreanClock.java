package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 알림 본문에 쓰는 시각 — 소리 내어 읽는 12시간제다. 분이 0이면 시만 쓴다("오후 3시", "오후 3시 30분"). 정오는 "오후 12시", 자정은
 * "오전 12시"다.
 *
 * <p>범위는 같은 날·같은 오전/오후면 끝의 오전/오후를 뺀다("오후 3시~5시"). 오전/오후가 갈리면 둘 다 쓴다("오전 11시~오후 1시"). 끝이 다른
 * 날이면 끝에도 날을 붙인다("10월 16일 오후 3시~10월 17일 오전 11시"). 뒤에 붙는 로/으로는 {@link QuotedTitle#withDirectionParticle()}이
 * 읽은 소리의 끝("시", "분", "일")으로 고른다.
 */
final class KoreanClock {

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d일", Locale.KOREAN);

    private KoreanClock() {}

    /** "오전 9시", "오후 3시 30분", "오후 12시"(정오), "오전 12시"(자정). */
    static String time(LocalTime at) {
        return (at.getHour() < 12 ? "오전 " : "오후 ") + clock(at);
    }

    /** 날과 시각 — "10월 20일 오후 6시". */
    static String dateTime(ZonedDateTime at) {
        return MONTH_DAY.format(at) + " " + time(at.toLocalTime());
    }

    /**
     * 시작~끝. {@code end}가 없거나 시작보다 앞서지 않으면 시작만 쓴다.
     *
     * @param dateOnStart 시작에 날을 붙인다
     * @param dateOnOtherDay 끝이 다른 날이면 끝에 날을 붙인다
     */
    static String range(ZonedDateTime start, ZonedDateTime end, boolean dateOnStart, boolean dateOnOtherDay) {
        String from = dateOnStart ? dateTime(start) : time(start.toLocalTime());
        if (end == null || !end.isAfter(start)) {
            return from;
        }
        boolean sameDay = end.toLocalDate().equals(start.toLocalDate());
        if (!sameDay && dateOnOtherDay) {
            return from + "~" + dateTime(end);
        }
        boolean sameMeridiem = (start.getHour() < 12) == (end.getHour() < 12);
        return from + "~" + (sameDay && sameMeridiem ? clock(end.toLocalTime()) : time(end.toLocalTime()));
    }

    /** 날짜 범위 — "10월 16일", "10월 16일~18일", "10월 30일~11월 2일". {@code last}가 {@code first}보다 앞서지 않으면 첫날만 쓴다. */
    static String days(LocalDate first, LocalDate last) {
        if (!last.isAfter(first)) {
            return MONTH_DAY.format(first);
        }
        DateTimeFormatter tail =
                last.getMonth() == first.getMonth() && last.getYear() == first.getYear() ? DAY : MONTH_DAY;
        return MONTH_DAY.format(first) + "~" + tail.format(last);
    }

    /** 오전/오후 없이 — "3시", "3시 30분", "12시". */
    private static String clock(LocalTime at) {
        int hour = at.getHour() % 12 == 0 ? 12 : at.getHour() % 12;
        return hour + "시" + (at.getMinute() == 0 ? "" : " " + at.getMinute() + "분");
    }
}
