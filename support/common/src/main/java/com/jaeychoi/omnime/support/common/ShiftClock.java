package com.jaeychoi.omnime.support.common;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 근무 시간대의 시각 규칙 한 곳. 모임 근무 시간대({@code domain:roster}의 {@code ShiftType})와 개인 근무 종류의 시간대
 * ({@code domain:category})가 함께 부른다 — 같은 규칙이 두 곳에서 다르게 읽히지 않게(개인 근무 서버 설계 1절).
 *
 * <ul>
 *   <li><b>끝이 시작보다 이르면 다음 날 끝난다.</b> 23:00~07:00은 여덟 시간이다
 *   <li>시작과 끝이 같은 근무는 없다 — 0시간인지 24시간인지 가를 수 없다. 길이를 묻기 전에 부르는 쪽이 막는다
 *   <li>22시~06시와 {@link #AUTO_NIGHT_OVERLAP} 이상 겹치면 따로 정하지 않아도 야간이다
 * </ul>
 */
public final class ShiftClock {

    /** 22시~06시에 이만큼 넘게 걸치면 따로 정하지 않아도 야간 근무로 본다. */
    public static final Duration AUTO_NIGHT_OVERLAP = Duration.ofHours(3);

    private static final LocalTime NIGHT_START = LocalTime.of(22, 0);
    private static final int NIGHT_LENGTH_MINUTES = 8 * 60;
    private static final int DAY_MINUTES = 24 * 60;

    private ShiftClock() {}

    /** 시작부터 끝까지의 분(휴게 포함). 끝이 시작보다 이르면 다음 날로 센다. 시작과 끝이 같으면 0이다 — 부르는 쪽이 먼저 막는다. */
    public static int lengthMinutes(LocalTime start, LocalTime end) {
        int minutes = (end.toSecondOfDay() - start.toSecondOfDay()) / 60;
        return minutes > 0 ? minutes : minutes + DAY_MINUTES;
    }

    /** 끝이 다음 날인가("23:00 ~ 다음 날 07:00"). */
    public static boolean endsNextDay(LocalTime start, LocalTime end) {
        return !end.isAfter(start);
    }

    /**
     * 시각으로 정한 야간 여부 — 22시~06시와 {@link #AUTO_NIGHT_OVERLAP} 이상 겹치면 야간이다. "걸치기만 하면"으로 하면 15~23시
     * 마감이 야간이 되어 야간 조건이 마감에 걸린다. 3시간은 EU 근로시간 지침이 야간 근로자를 가르는 기준이다.
     */
    public static boolean autoNight(LocalTime start, LocalTime end) {
        if (start.equals(end)) {
            return false;
        }
        int from = start.toSecondOfDay() / 60;
        int to = from + lengthMinutes(start, end);
        int overlap = 0;
        // 전날 밤 창(-2h~6h)과 그날 밤 창(22h~30h), 다음 날 밤 창(46h~54h)까지 본다.
        for (int nightFrom = NIGHT_START.toSecondOfDay() / 60 - DAY_MINUTES;
                nightFrom <= 2 * DAY_MINUTES;
                nightFrom += DAY_MINUTES) {
            int nightTo = nightFrom + NIGHT_LENGTH_MINUTES;
            overlap += Math.max(0, Math.min(to, nightTo) - Math.max(from, nightFrom));
        }
        return overlap >= AUTO_NIGHT_OVERLAP.toMinutes();
    }

    /** 그날 시작하는 벽시계 시각. */
    public static LocalDateTime startOn(LocalDate date, LocalTime start) {
        return date.atTime(start);
    }

    /** 그날 시작한 근무가 끝나는 벽시계 시각 — 끝이 시작보다 이르면 다음 날이다. */
    public static LocalDateTime endOn(LocalDate date, LocalTime start, LocalTime end) {
        return startOn(date, start).plusMinutes(lengthMinutes(start, end));
    }
}
