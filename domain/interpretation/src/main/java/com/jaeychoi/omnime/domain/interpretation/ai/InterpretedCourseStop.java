package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;

/**
 * 읽는 쪽이 옮겨 준 코스 한 곳({@code schedule.courseStops[]}). 날과 시각을 <b>글로</b> 받는다 — 모델이 {@code "둘째 날"}이나
 * {@code "25:00"}을 적어도 역직렬화가 죽지 않고, 그 칸만 없는 것으로 읽는다. 날이 없는 줄은 제안을 만들 때 여정의 첫 날에 선다.
 */
public record InterpretedCourseStop(String day, String time, String title, String location) {

    DraftCourseStop toDraft() {
        return new DraftCourseStop(dayOf(day), timeOf(time), title, location);
    }

    /** 시각까지 붙여 온 날({@code 2026-10-03T10:00+09:00})도 앞의 날짜만 읽는다. */
    private static LocalDate dayOf(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        try {
            return LocalDate.parse(text.length() > 10 ? text.substring(0, 10) : text);
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }

    private static LocalTime timeOf(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(value.strip());
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }
}
