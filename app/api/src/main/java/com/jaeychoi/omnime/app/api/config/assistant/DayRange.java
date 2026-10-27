package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;

/**
 * 모델이 준 날짜 둘(그 사람의 시간대에서 {@code from}부터 {@code to}까지, 끝 날 포함). 도구가 받는 기간은 모두 이 모양이다.
 *
 * <p>모델이 시각까지 계산하게 하지 않는다 — 날짜만 받고 시간대 계산은 서버가 한다.
 */
record DayRange(LocalDate from, LocalDate to, ZoneId zone) {
    static final int MAX_DAYS = 92;

    static DayRange of(String from, String to, ZoneId zone) {
        LocalDate start = parse(from, "from");
        LocalDate end = parse(to, "to");
        if (end.isBefore(start)) {
            throw ToolRejectedException.invalidInput("to is before from");
        }
        if (end.isAfter(start.plusDays(MAX_DAYS - 1))) {
            throw ToolRejectedException.invalidInput("at most " + MAX_DAYS + " days at once");
        }
        return new DayRange(start, end, zone);
    }

    OffsetDateTime startAt() {
        return from.atStartOfDay(zone).toOffsetDateTime();
    }

    /** 끝 날의 다음 날 0시(포함하지 않음). */
    OffsetDateTime endAt() {
        return to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
    }

    private static LocalDate parse(String value, String field) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException wrong) {
            throw ToolRejectedException.invalidInput(field + " must be a date like 2026-11-02");
        }
    }
}
