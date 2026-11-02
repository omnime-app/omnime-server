package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepProgress;

/**
 * 한 사람에게 가린 칸들. 링크에 적혀 있다가 들어올 때 멤버에게 옮겨 적힌다 — 링크를 꺼도 가림은 남는다. 소유자와 가린 것이
 * 없는 사람에게는 비어 있다.
 *
 * <p><b>가림은 읽는 모든 길에서 같은 자리를 지난다.</b> 일정 한 벌({@link #applyTo(Schedule)})·회차 예외·회차·하위 작업을 각각
 * 여기서 거른다. 한 곳이라도 빠지면 가린 메모가 목록이나 검색으로 새어 나간다.
 */
public record HiddenFields(Set<HiddenField> fields) {

    private static final HiddenFields NONE = new HiddenFields(Set.of());

    public HiddenFields {
        fields = fields == null || fields.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(fields));
    }

    public static HiddenFields none() {
        return NONE;
    }

    public static HiddenFields of(Collection<HiddenField> fields) {
        return fields == null || fields.isEmpty() ? NONE : new HiddenFields(Set.copyOf(fields));
    }

    /** 쉼표로 이은 목록({@code "MEMO,STEPS"})에서. 비었으면 가린 것이 없다. */
    public static HiddenFields parse(String commaSeparated) {
        if (commaSeparated == null || commaSeparated.isBlank()) {
            return NONE;
        }
        return of(Arrays.stream(commaSeparated.split(","))
                .map(String::strip)
                .map(HiddenField::valueOf)
                .toList());
    }

    /** 쉼표로 이은 목록, 늘 같은 순서. 가린 것이 없으면 비어 있다. */
    public Optional<String> commaSeparated() {
        if (fields.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(EnumSet.copyOf(fields).stream().map(Enum::name).collect(Collectors.joining(",")));
    }

    /** 늘 같은 순서의 목록 — 응답에 싣는다. */
    public List<HiddenField> ordered() {
        return fields.isEmpty() ? List.of() : List.copyOf(EnumSet.copyOf(fields));
    }

    public boolean isEmpty() {
        return fields.isEmpty();
    }

    public boolean hides(HiddenField field) {
        return fields.contains(field);
    }

    /** 메모·장소를 비운 일정. 가린 것이 없으면 그대로다. */
    public Schedule applyTo(Schedule schedule) {
        if (!hides(HiddenField.MEMO) && !hides(HiddenField.LOCATION)) {
            return schedule;
        }
        return new Schedule(
                schedule.id(),
                schedule.userId(),
                schedule.title(),
                hides(HiddenField.MEMO) ? null : schedule.description(),
                schedule.startAt(),
                schedule.endAt(),
                schedule.allDay(),
                schedule.timezone(),
                hides(HiddenField.LOCATION) ? null : schedule.location(),
                schedule.color(),
                schedule.categoryId(),
                schedule.source(),
                schedule.readOnly(),
                schedule.interpretationId(),
                schedule.origin(),
                schedule.externalCalendar(),
                schedule.reminderMinutesBeforeList(),
                schedule.recurrence(),
                schedule.recurrenceEndAt(),
                schedule.recurrenceWeekdays(),
                schedule.anniversarySinceYear(),
                schedule.milestoneDays(),
                schedule.rosterId(),
                schedule.personalShift(),
                schedule.lunar());
    }

    /**
     * 가린 칸을 건드리지 않는 수정. 앱은 PATCH에 모든 칸을 싣는데, 가린 사람의 앱은 그 칸을 모르므로 비워 보내거나 빈 글을
     * 보낸다 — 그대로 적으면 소유자의 메모가 지워진다. 비워 두면(null) 그대로 두기다.
     */
    public ScheduleUpdate applyTo(ScheduleUpdate update) {
        if (!hides(HiddenField.MEMO) && !hides(HiddenField.LOCATION)) {
            return update;
        }
        return new ScheduleUpdate(
                update.title(),
                hides(HiddenField.MEMO) ? null : update.description(),
                update.startAt(),
                update.endAt(),
                update.allDay(),
                update.timezone(),
                hides(HiddenField.LOCATION) ? null : update.location(),
                update.color(),
                update.categoryId(),
                update.clearCategory(),
                update.reminderMinutesBeforeList(),
                update.recurrence(),
                update.recurrenceWeekdays(),
                update.anniversarySinceYear(),
                update.milestoneDays(),
                update.recurrenceEndAt(),
                update.clearRecurrenceEndAt(),
                update.externalCalendar(),
                update.clearExternalCalendar(),
                null,
                update.lunar());
    }

    /** 회차마다 바꾼 장소를 뺀 예외들. 장소만 바꾼 예외는 통째로 빠진다 — 남기면 "이 회차는 뭔가 다르다"가 드러난다. */
    public OccurrenceOverrides applyTo(OccurrenceOverrides overrides) {
        if (overrides == null || !hides(HiddenField.LOCATION)) {
            return overrides;
        }
        return OccurrenceOverrides.of(overrides.all().stream()
                .map(HiddenFields::withoutLocation)
                .flatMap(Optional::stream)
                .toList());
    }

    /** 장소를 뺀 회차. 장소만 바꾼 회차는 예외가 없는 회차로 보인다. */
    public ScheduleOccurrence applyTo(ScheduleOccurrence occurrence) {
        if (!hides(HiddenField.LOCATION)) {
            return occurrence;
        }
        boolean overridden = occurrence.moved()
                || !Objects.equals(occurrence.title(), occurrence.schedule().title());
        return new ScheduleOccurrence(
                occurrence.schedule(),
                occurrence.startAt(),
                occurrence.endAt(),
                occurrence.date(),
                occurrence.originalDate(),
                occurrence.allDay(),
                occurrence.title(),
                null,
                occurrence.moved(),
                overridden);
    }

    public List<ScheduleStep> applyToSteps(List<ScheduleStep> steps) {
        return hides(HiddenField.STEPS) ? List.of() : steps;
    }

    public ScheduleStepProgress applyTo(ScheduleStepProgress progress) {
        return hides(HiddenField.STEPS) ? ScheduleStepProgress.none() : progress;
    }

    /** @throws SchedulePermissionDeniedException 하위 작업을 가린 사람이 하위 작업을 건드리려 했다 */
    public void requireStepsVisible(UUID scheduleId) {
        if (hides(HiddenField.STEPS)) {
            throw new SchedulePermissionDeniedException(
                    scheduleId, SchedulePermissionDeniedException.Reason.HIDDEN_FIELD);
        }
    }

    private static Optional<OccurrenceOverride> withoutLocation(OccurrenceOverride override) {
        if (override.cancelled() || override.location() == null) {
            return Optional.of(override);
        }
        if (override.startAt() == null && override.title() == null) {
            return Optional.empty();
        }
        return Optional.of(new OccurrenceOverride(
                override.date(),
                false,
                override.startAt(),
                override.endAt(),
                override.allDay(),
                override.title(),
                null));
    }
}
