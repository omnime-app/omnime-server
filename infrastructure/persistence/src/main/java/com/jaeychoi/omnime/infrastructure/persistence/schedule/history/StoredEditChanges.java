package com.jaeychoi.omnime.infrastructure.persistence.schedule.history;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditChange;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditField;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditValue;

/**
 * 바뀐 칸을 JSON으로 쓰고 읽는다(저장소가 잠가서 {@code changes_enc}에 둔다). 시각은 ISO-8601 문자열이다 — 오프셋이 그대로 남고, 저장된 기록이 코드보다 오래 살아도
 * 읽힌다. 모르는 칸(나중에 더한 칸을 옛 코드가 읽을 때)은 건너뛰고, 모르는 {@code field}의 줄은 뺀다.
 */
final class StoredEditChanges {

    private static final ObjectMapper JSON =
            new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final TypeReference<List<Change>> CHANGES = new TypeReference<>() {};

    private StoredEditChanges() {}

    static String write(List<ScheduleEditChange> changes) {
        try {
            return JSON.writeValueAsString(changes.stream().map(Change::of).toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not write schedule edit changes", e);
        }
    }

    static List<ScheduleEditChange> read(String json) {
        try {
            return JSON.readValue(json, CHANGES).stream()
                    .filter(change -> known(change.field()))
                    .map(Change::toDomain)
                    .toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not read schedule edit changes", e);
        }
    }

    private static boolean known(String field) {
        for (ScheduleEditField value : ScheduleEditField.values()) {
            if (value.name().equals(field)) {
                return true;
            }
        }
        return false;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Change(String field, Value before, Value after) {

        static Change of(ScheduleEditChange change) {
            return new Change(change.field().name(), Value.of(change.before()), Value.of(change.after()));
        }

        ScheduleEditChange toDomain() {
            return new ScheduleEditChange(
                    ScheduleEditField.valueOf(field),
                    before == null ? null : before.toDomain(),
                    after == null ? null : after.toDomain());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Value(
            String title,
            String location,
            String startAt,
            String endAt,
            Boolean allDay,
            String timezone,
            String recurrence,
            List<Integer> recurrenceWeekdays,
            String recurrenceEndAt,
            String categoryType,
            List<String> stepTitles,
            String occurrenceDate,
            Boolean cancelled,
            Boolean participantsCanEdit) {

        static Value of(ScheduleEditValue value) {
            if (value == null) {
                return null;
            }
            return new Value(
                    value.title(),
                    value.location(),
                    text(value.startAt()),
                    text(value.endAt()),
                    value.allDay(),
                    value.timezone(),
                    value.recurrence(),
                    value.recurrenceWeekdays(),
                    text(value.recurrenceEndAt()),
                    value.categoryType(),
                    value.stepTitles(),
                    value.occurrenceDate() == null
                            ? null
                            : value.occurrenceDate().toString(),
                    value.cancelled(),
                    value.participantsCanEdit());
        }

        ScheduleEditValue toDomain() {
            return new ScheduleEditValue(
                    title,
                    location,
                    time(startAt),
                    time(endAt),
                    allDay,
                    timezone,
                    recurrence,
                    recurrenceWeekdays,
                    time(recurrenceEndAt),
                    categoryType,
                    stepTitles,
                    occurrenceDate == null ? null : LocalDate.parse(occurrenceDate),
                    cancelled,
                    participantsCanEdit);
        }

        private static String text(OffsetDateTime value) {
            return value == null ? null : value.toString();
        }

        private static OffsetDateTime time(String value) {
            return value == null ? null : OffsetDateTime.parse(value);
        }
    }
}
