package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedules;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedules;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.TeamScheduleNotRestorableException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.RestoreOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftAlreadyExistsException;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;

import lombok.RequiredArgsConstructor;

/**
 * 제안으로 지울 일정을 되돌릴 수 있게 적어 두고 되돌린다. 두 도메인을 함께 아는 곳이 {@code app:api}뿐이라 여기에 둔다.
 *
 * <p><b>일정째 지운 것은 사본이 없다.</b> 지우기가 지움 표시라 행이 남아 있다 — 되돌리면 표시를 지워 같은 id로, 공유·모임·수정
 * 기록·하위 작업·코스가 붙은 채 돌아온다({@link DeletedSchedules#restore}). 기기 캘린더에는 동기화가 다시 내보낸다.
 *
 * <p><b>"이번 회차만" 지운 것은 회차 사본을 남긴다</b> — {@code {"kind":"occurrence","date":…,"previous":null|{…}}}. 계열은 지우지
 * 않았으니 그 회차의 예외가 지우기 전에 어땠는지(없음·옮김·이름·이미 지움)만 남기고, 되돌리면 그 모습으로 돌려놓는다. 시각은
 * ISO-8601 문자열이다 — 저장된 사본이 코드보다 오래 살아도 읽힌다.
 *
 * <p>사본 칸에 회차 사본이 아닌 것(지움 표시 전의 일정째 사본)이 있으면 일정째 기록으로 읽는다 — 그 일정은 진짜로 지워져 되살릴
 * 행이 없어 실패한다.
 */
@RequiredArgsConstructor
final class CancelledScheduleRecords implements CancelledSchedules {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String OCCURRENCE = "occurrence";

    private final ScheduleRepository schedules;
    private final DeletedSchedules deleted;
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    private final RestoreOccurrence restoreOccurrence;
    private final UserTimezoneResolver timezones;
    /** 되살린 회차가 모임 일정의 것이면 손으로 원래대로 돌린 것처럼 다시 묻는다. */
    private final TeamScheduleChanges teamChanges;

    /** 모임 일정을 모르는 조립. */
    CancelledScheduleRecords(
            ScheduleRepository schedules,
            DeletedSchedules deleted,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            RestoreOccurrence restoreOccurrence,
            UserTimezoneResolver timezones) {
        this(schedules, deleted, occurrenceOverrides, restoreOccurrence, timezones, TeamScheduleChanges.none());
    }

    @Override
    public CancelledSchedule recordOf(UUID userId, UUID scheduleId) {
        return CancelledSchedule.whole(owned(userId, scheduleId).id());
    }

    /**
     * "이번 회차만" 지우기 직전의 사본 — 그 회차의 예외가 어땠는지. 반복이 아닌 일정이면 일정째 기록과 같다(그 일정 자체를 지우는
     * 길로 간다).
     */
    @Override
    public CancelledSchedule recordOfOccurrence(UUID userId, UUID scheduleId, LocalDate occurrenceDate) {
        Schedule schedule = owned(userId, scheduleId);
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            return CancelledSchedule.whole(scheduleId);
        }
        OverrideCopy previous = occurrenceOverrides
                .of(scheduleId)
                .on(occurrenceDate)
                .map(OverrideCopy::of)
                .orElse(null);
        return new CancelledSchedule(
                scheduleId, write(new OccurrenceCopy(OCCURRENCE, occurrenceDate.toString(), previous)));
    }

    @Override
    public UUID restore(UUID userId, CancelledSchedule cancelled) {
        if (cancelled.copy() != null && isOccurrenceCopy(cancelled.copy())) {
            return restoreOccurrence(userId, cancelled.scheduleId(), readOccurrence(cancelled.copy()));
        }
        return switch (deleted.restore(userId, cancelled.scheduleId())) {
            case RESTORED -> cancelled.scheduleId();
            case NOT_FOUND -> throw new ScheduleTargetGoneException(
                    cancelled.scheduleId(), new ScheduleNotFoundException(cancelled.scheduleId()));
                // 돌아갈 모임이 없다 — 되돌리기는 이 까닭(409 TEAM_SCHEDULE_NOT_RESTORABLE)으로 실패한다.
            case TEAM_UNAVAILABLE -> throw new TeamScheduleNotRestorableException(cancelled.scheduleId());
                // 그날 같은 시간대 근무가 이미 다시 있다 — 되돌리면 같은 근무가 둘이 된다(409 SHIFT_ALREADY_EXISTS).
            case SHIFT_TAKEN -> throw ShiftAlreadyExistsException.onRestore();
        };
    }

    private Schedule owned(UUID userId, UUID scheduleId) {
        return schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(
                        () -> new ScheduleTargetGoneException(scheduleId, new ScheduleNotFoundException(scheduleId)));
    }

    /**
     * 그 회차의 예외를 사본대로 돌려놓는다 — 없었으면 예외를 없애고, 있었으면 그 값으로 덮는다. 계열이 그사이 지워졌거나
     * 규칙이 바뀌어 날짜가 회차가 아니면 되살리지 못한다(실패).
     */
    private UUID restoreOccurrence(UUID userId, UUID scheduleId, OccurrenceCopy copy) {
        LocalDate date = LocalDate.parse(copy.date());
        ZoneId zone = timezones.timezoneOf(userId);
        ScheduleOccurrenceOverrides.Written written = restoreOccurrence.restoreTo(
                userId, scheduleId, date, Optional.ofNullable(copy.previous()).map(OverrideCopy::toOverride), zone);
        // 모임 일정이면 앱의 "원래대로"와 같이 그 회차를 다시 묻는다(되돌리는 사람은 일정 주인이다).
        teamChanges.occurrenceChanged(userId, written, date, zone);
        return scheduleId;
    }

    private static boolean isOccurrenceCopy(String json) {
        try {
            return OCCURRENCE.equals(JSON.readTree(json).path("kind").asText(null));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not read a schedule copy", e);
        }
    }

    private static OccurrenceCopy readOccurrence(String json) {
        try {
            return JSON.readValue(json, OccurrenceCopy.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not read an occurrence copy", e);
        }
    }

    private static String write(Object copy) {
        try {
            return JSON.writeValueAsString(copy);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not write an occurrence copy", e);
        }
    }

    private static String textOf(Object value) {
        return value == null ? null : value.toString();
    }

    private static OffsetDateTime timeOf(String value) {
        return value == null ? null : OffsetDateTime.parse(value);
    }

    /** 회차 예외 하나. 시각은 ISO-8601 문자열이다. */
    record OverrideCopy(
            String date,
            boolean cancelled,
            String startAt,
            String endAt,
            Boolean allDay,
            String title,
            String location) {

        static OverrideCopy of(OccurrenceOverride override) {
            return new OverrideCopy(
                    override.date().toString(),
                    override.cancelled(),
                    textOf(override.startAt()),
                    textOf(override.endAt()),
                    override.allDay(),
                    override.title(),
                    override.location());
        }

        OccurrenceOverride toOverride() {
            return new OccurrenceOverride(
                    LocalDate.parse(date), cancelled, timeOf(startAt), timeOf(endAt), allDay, title, location);
        }
    }

    /** "이번 회차만" 지운 것의 사본. {@code previous}가 비었으면 그 회차에 예외가 없었다. */
    record OccurrenceCopy(String kind, String date, OverrideCopy previous) {}
}
