package com.jaeychoi.omnime.domain.roster.rules;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException.Reason;

/**
 * 근무 시간대 하나(오픈·마감·나이트). <b>끝이 시작보다 이르면 다음 날 끝난다.</b> 시작과 끝이 같은 근무는 받지 않는다 — 0시간인지
 * 24시간인지 가를 수 없다.
 *
 * @param code 약칭("D"). 배정 표 칸과 월 보기에 보인다. 근무 규칙 안에서 겹치지 않는다
 * @param breakMinutes 휴게 시간. 근무 시간 합계에서 뺀다
 * @param night 야간 근무 — 야간 조건이 이 근무에 걸린다
 * @param color 화면이 고른 색 이름. 서버는 뜻을 보지 않는다
 */
public record ShiftType(
        String id,
        String name,
        String code,
        LocalTime start,
        LocalTime end,
        int breakMinutes,
        boolean night,
        String color) {

    static final int MAX_NAME_LENGTH = 20;
    static final int MAX_CODE_LENGTH = 3;
    static final int MAX_COLOR_LENGTH = 16;

    /** 22시~06시에 이만큼 넘게 걸치면 따로 정하지 않아도 야간 근무로 본다. */
    static final Duration AUTO_NIGHT_OVERLAP = Duration.ofHours(3);

    private static final LocalTime NIGHT_START = LocalTime.of(22, 0);
    private static final int NIGHT_LENGTH_MINUTES = 8 * 60;

    public ShiftType {
        RuleBook.requireId(id);
        name = RuleBook.requireName(name, MAX_NAME_LENGTH, "shift name");
        code = RuleBook.requireName(code, MAX_CODE_LENGTH, "shift code");
        if (start == null || end == null || start.equals(end)) {
            throw new InvalidRuleBookException(Reason.INVALID_TIME, "a shift needs a start and a different end");
        }
        start = start.withSecond(0).withNano(0);
        end = end.withSecond(0).withNano(0);
        if (breakMinutes < 0 || breakMinutes >= lengthMinutes(start, end)) {
            throw new InvalidRuleBookException(Reason.INVALID_BREAK, "break must be shorter than the shift");
        }
        if (color != null && (color.isBlank() || color.length() > MAX_COLOR_LENGTH)) {
            throw new InvalidRuleBookException(Reason.INVALID_NAME, "shift color is too long");
        }
    }

    /**
     * 야간 여부를 정하지 않았으면({@code null}) 시각으로 정한다 — 22시~06시와 {@link #AUTO_NIGHT_OVERLAP} 이상 겹치면 야간이다.
     * "걸치기만 하면"으로 하면 15~23시 마감이 야간이 되어 야간 조건이 마감에 걸린다. 3시간은 EU 근로시간 지침이 야간 근로자를 가르는
     * 기준이다.
     */
    public static ShiftType of(
            String id,
            String name,
            String code,
            LocalTime start,
            LocalTime end,
            int breakMinutes,
            Boolean night,
            String color) {
        boolean resolved = night != null ? night : start != null && end != null && autoNight(start, end);
        return new ShiftType(id, name, code, start, end, breakMinutes, resolved, color);
    }

    static boolean autoNight(LocalTime start, LocalTime end) {
        if (start.equals(end)) {
            return false;
        }
        int from = start.toSecondOfDay() / 60;
        int to = from + lengthMinutes(start, end);
        int overlap = 0;
        // 전날 밤 창(-2h~6h)과 그날 밤 창(22h~30h), 다음 날 밤 창(46h~54h)까지 본다.
        for (int nightFrom = NIGHT_START.toSecondOfDay() / 60 - 24 * 60; nightFrom <= 48 * 60; nightFrom += 24 * 60) {
            int nightTo = nightFrom + NIGHT_LENGTH_MINUTES;
            overlap += Math.max(0, Math.min(to, nightTo) - Math.max(from, nightFrom));
        }
        return overlap >= AUTO_NIGHT_OVERLAP.toMinutes();
    }

    private static int lengthMinutes(LocalTime start, LocalTime end) {
        int minutes = (end.toSecondOfDay() - start.toSecondOfDay()) / 60;
        return minutes > 0 ? minutes : minutes + 24 * 60;
    }

    /** 시작부터 끝까지(휴게 포함). */
    public int lengthMinutes() {
        return lengthMinutes(start, end);
    }

    /** 근무 시간 합계에 드는 시간 — 휴게를 뺀다. */
    public int workedMinutes() {
        return lengthMinutes() - breakMinutes;
    }

    public LocalDateTime startOn(LocalDate date) {
        return date.atTime(start);
    }

    public LocalDateTime endOn(LocalDate date) {
        return startOn(date).plusMinutes(lengthMinutes());
    }
}
