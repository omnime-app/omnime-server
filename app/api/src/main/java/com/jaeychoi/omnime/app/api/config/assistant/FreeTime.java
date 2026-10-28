package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 하루의 창({@code dayStart}~{@code dayEnd}) 안에서 바쁜 때를 빼고 남은 빈 칸. 종일 일정은 그날을 막지 않는다 — 앱 달력처럼
 * 시간 칸이 아니라서.
 */
record FreeTime(LocalTime dayStart, LocalTime dayEnd, Duration minimum) {

    record Busy(ZonedDateTime start, ZonedDateTime end) {}

    record Slot(ZonedDateTime start, ZonedDateTime end) {}

    List<Slot> within(LocalDate from, LocalDate to, ZoneId zone, List<Busy> busy) {
        List<Busy> sorted =
                busy.stream().sorted(Comparator.comparing(Busy::start)).toList();
        List<Slot> slots = new ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            ZonedDateTime cursor = day.atTime(dayStart).atZone(zone);
            ZonedDateTime close = day.atTime(dayEnd).atZone(zone);
            for (Busy taken : sorted) {
                if (!taken.end().isAfter(cursor) || !taken.start().isBefore(close)) {
                    continue;
                }
                add(slots, cursor, taken.start().isBefore(close) ? taken.start() : close);
                if (taken.end().isAfter(cursor)) {
                    cursor = taken.end();
                }
            }
            add(slots, cursor, close);
        }
        return List.copyOf(slots);
    }

    private void add(List<Slot> slots, ZonedDateTime start, ZonedDateTime end) {
        if (Duration.between(start, end).compareTo(minimum) >= 0) {
            slots.add(new Slot(start, end));
        }
    }
}
