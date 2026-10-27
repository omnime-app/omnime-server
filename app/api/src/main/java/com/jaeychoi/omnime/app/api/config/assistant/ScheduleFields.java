package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;

/**
 * 일정 하나를 모델에게 보일 칸으로. 앱 목록이 그 사람에게 보여 주는 칸만 담는다 — 가린 칸({@code HiddenFields})은 부르는 쪽이
 * 먼저 지운 것을 받는다. 시각은 그 사람의 시간대로 적는다.
 */
final class ScheduleFields {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm (E)", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd (E)", Locale.ENGLISH);

    private ScheduleFields() {}

    static ToolEntity of(ScheduleOccurrence occurrence, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", nullToEmpty(occurrence.title()));
        when(fields, occurrence.startAt(), occurrence.endAt(), occurrence.allDay(), zone);
        location(fields, occurrence.location());
        fields.put("repeats", occurrence.schedule().recurrence() != ScheduleRecurrence.NONE);
        return new ToolEntity(AssistantKinds.SCHEDULE, occurrence.schedule().id(), fields);
    }

    static ToolEntity of(Schedule schedule, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", nullToEmpty(schedule.title()));
        when(fields, schedule.startAt(), schedule.endAt(), schedule.allDay(), zone);
        location(fields, schedule.location());
        fields.put("repeats", schedule.recurrence() != ScheduleRecurrence.NONE);
        return new ToolEntity(AssistantKinds.SCHEDULE, schedule.id(), fields);
    }

    private static void when(
            Map<String, Object> fields, OffsetDateTime start, OffsetDateTime end, boolean allDay, ZoneId zone) {
        if (start == null) {
            return;
        }
        DateTimeFormatter format = allDay ? DAY : WHEN;
        fields.put("start", start.atZoneSameInstant(zone).format(format));
        if (end != null) {
            fields.put("end", end.atZoneSameInstant(zone).format(format));
        }
        fields.put("all_day", allDay);
    }

    private static void location(Map<String, Object> fields, String location) {
        if (location != null && !location.isBlank()) {
            fields.put("location", location);
        }
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }
}
