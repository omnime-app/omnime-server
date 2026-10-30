package com.jaeychoi.omnime.domain.schedule.occurrence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTitleException;
import com.jaeychoi.omnime.domain.schedule.exception.ReadOnlyScheduleException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleEndAtRequiredException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 회차 하나를 바꾸고·지우고·원래대로 두는 유스케이스, 그리고 "모든 회차" 수정의 미리 보기. */
class OccurrenceWritesTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID USER = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 28);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ReviseOccurrence revise = new ReviseOccurrence(overrides);
    private final CancelOccurrence cancel = new CancelOccurrence(overrides);
    private final RestoreOccurrence restore = new RestoreOccurrence(overrides);
    private final PreviewSeriesEdit preview = new PreviewSeriesEdit(schedules, overrides);

    @Test
    void movesOneOccurrenceAndAnswersItsNewShape() {
        Schedule weekly = schedules.given(weekly());

        OccurrenceState state = revise.revise(
                USER,
                weekly.id(),
                MONDAY,
                new ReviseOccurrence.Change(
                        at("2026-09-30T14:00:00+09:00"),
                        at("2026-09-30T15:00:00+09:00"),
                        false,
                        "주간 회의 (장소 변경)",
                        "회의실 B"),
                SEOUL);

        assertThat(state.occurrence()).hasValueSatisfying(occurrence -> {
            assertThat(occurrence.startAt()).isEqualTo(at("2026-09-30T14:00:00+09:00"));
            assertThat(occurrence.originalDate()).isEqualTo(MONDAY);
            assertThat(occurrence.title()).isEqualTo("주간 회의 (장소 변경)");
            assertThat(occurrence.location()).isEqualTo("회의실 B");
        });
        assertThat(state.override())
                .hasValueSatisfying(override -> assertThat(override.moved()).isTrue());
        assertThat(overrides.writes()).isEqualTo(1);
    }

    /** OVR-22. 원래 회차와 같은 모양이면 예외가 남지 않는다 — 있던 예외도 없어진다(원래대로). */
    @Test
    void theSameShapeAsTheOriginalLeavesNoOverride() {
        Schedule weekly = schedules.given(weekly());
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(MONDAY));

        OccurrenceState state = revise.revise(
                USER,
                weekly.id(),
                MONDAY,
                new ReviseOccurrence.Change(
                        at("2026-09-28T01:00:00Z"), at("2026-09-28T02:00:00Z"), false, "주간 회의", "회의실 A"),
                SEOUL);

        assertThat(state.override()).isEmpty();
        assertThat(state.cancelled()).isFalse();
        assertThat(overrides.of(weekly.id()).isEmpty()).isTrue();
    }

    /** 이미 지운 회차에 오면 되살리며 고친다. 같은 요청을 두 번 보내도 결과가 같다. */
    @Test
    void revisingACancelledOccurrenceRevivesItAndRepeatsHarmlessly() {
        Schedule weekly = schedules.given(weekly());
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(MONDAY));
        ReviseOccurrence.Change titleOnly = new ReviseOccurrence.Change(null, null, null, "분기 회의", null);

        revise.revise(USER, weekly.id(), MONDAY, titleOnly, SEOUL);
        OccurrenceState again = revise.revise(USER, weekly.id(), MONDAY, titleOnly, SEOUL);

        assertThat(again.cancelled()).isFalse();
        assertThat(again.occurrence()).hasValueSatisfying(occurrence -> {
            assertThat(occurrence.title()).isEqualTo("분기 회의");
            assertThat(occurrence.startAt()).isEqualTo(at("2026-09-28T10:00:00+09:00"));
        });
        assertThat(overrides.writes()).as("두 번째는 같은 값이라 쓰지 않는다").isEqualTo(1);
    }

    /** 종일로 옮기며 끝을 비우면 계열 한 회차의 길이로 채운다. */
    @Test
    void fillsTheEndOfAnAllDayMove() {
        Schedule weekly = schedules.given(weekly());

        OccurrenceState state = revise.revise(
                USER,
                weekly.id(),
                MONDAY,
                new ReviseOccurrence.Change(at("2026-09-29T00:00:00+09:00"), null, true, null, null),
                SEOUL);

        assertThat(state.override()).hasValueSatisfying(override -> {
            assertThat(override.allDay()).isTrue();
            assertThat(override.endAt()).isEqualTo(at("2026-09-29T01:00:00+09:00"));
        });
    }

    @Test
    void refusesInTheDesignedOrder() {
        Schedule weekly = schedules.given(weekly());
        Schedule once = schedules.given(Schedule.create(USER, newSchedule(ScheduleRecurrence.NONE)));
        Schedule imported = schedules.given(Schedule.imported(
                USER,
                new ImportedScheduleContent(
                        "예약",
                        null,
                        at("2026-09-21T10:00:00+09:00"),
                        at("2026-09-21T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null),
                new ScheduleOrigin("naver", null, "캘린더", "event-1")));
        ReviseOccurrence.Change move = new ReviseOccurrence.Change(
                at("2026-09-30T14:00:00+09:00"), at("2026-09-30T15:00:00+09:00"), false, null, null);

        assertThatThrownBy(() -> revise.revise(UUID.randomUUID(), weekly.id(), MONDAY, move, SEOUL))
                .isInstanceOf(ScheduleNotFoundException.class);
        assertThatThrownBy(() -> revise.revise(USER, imported.id(), MONDAY, move, SEOUL))
                .isInstanceOf(ReadOnlyScheduleException.class);
        assertThatThrownBy(() -> revise.revise(USER, once.id(), MONDAY, move, SEOUL))
                .isInstanceOf(ScheduleNotRecurringException.class);
        assertThatThrownBy(() -> revise.revise(USER, weekly.id(), MONDAY.plusDays(1), move, SEOUL))
                .isInstanceOf(OccurrenceNotFoundException.class);
        assertThatThrownBy(() -> revise.revise(
                        USER,
                        weekly.id(),
                        MONDAY,
                        new ReviseOccurrence.Change(
                                at("2026-09-30T14:00:00+09:00"), at("2026-09-30T13:00:00+09:00"), false, null, null),
                        SEOUL))
                .isInstanceOf(InvalidScheduleTimeRangeException.class);
        assertThatThrownBy(() -> revise.revise(
                        USER,
                        weekly.id(),
                        MONDAY,
                        new ReviseOccurrence.Change(at("2026-09-30T14:00:00+09:00"), null, false, null, null),
                        SEOUL))
                .isInstanceOf(ScheduleEndAtRequiredException.class);
        assertThatThrownBy(() -> revise.revise(
                        USER,
                        weekly.id(),
                        MONDAY,
                        new ReviseOccurrence.Change(
                                at("2027-09-30T14:00:00+09:00"), at("2027-09-30T15:00:00+09:00"), false, null, null),
                        SEOUL))
                .isInstanceOf(OccurrenceMoveTooFarException.class);
        assertThatThrownBy(() -> revise.revise(
                        USER, weekly.id(), MONDAY, new ReviseOccurrence.Change(null, null, null, " ", null), SEOUL))
                .isInstanceOf(InvalidScheduleTitleException.class);
        assertThat(overrides.writes()).isZero();
    }

    /** 계열 하나에 예외는 500개까지다. 이미 있는 날짜를 고치는 것은 수가 늘지 않아 된다. */
    @Test
    void capsTheOverridesOfOneSeries() {
        Schedule daily = schedules.given(Schedule.create(USER, newSchedule(ScheduleRecurrence.DAILY)));
        IntStream.range(0, OccurrenceOverrides.MAX_PER_SERIES)
                .forEach(offset -> overrides.given(
                        daily.id(),
                        OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 21).plusDays(offset))));
        LocalDate next = LocalDate.of(2026, 9, 21).plusDays(OccurrenceOverrides.MAX_PER_SERIES);

        assertThatThrownBy(() -> cancel.cancel(USER, daily.id(), next, SEOUL))
                .isInstanceOf(TooManyOccurrenceOverridesException.class);
        revise.revise(
                USER,
                daily.id(),
                LocalDate.of(2026, 9, 21),
                new ReviseOccurrence.Change(null, null, null, "첫날", null),
                SEOUL);
        assertThat(overrides.of(daily.id()).on(LocalDate.of(2026, 9, 21)))
                .hasValueSatisfying(override -> assertThat(override.title()).isEqualTo("첫날"));
    }

    /** 지우기는 두 번 불러도 같고, 쓰기 전 예외를 돌려준다(되돌리기의 재료). */
    @Test
    void cancelsIdempotentlyAndReportsWhatWasThere() {
        Schedule weekly = schedules.given(weekly());
        OccurrenceOverride renamed = OccurrenceOverride.of(MONDAY, null, null, null, "분기 회의", null);
        overrides.given(weekly.id(), renamed);

        ScheduleOccurrenceOverrides.Written first = cancel.cancel(USER, weekly.id(), MONDAY, SEOUL);
        ScheduleOccurrenceOverrides.Written second = cancel.cancel(USER, weekly.id(), MONDAY, SEOUL);

        assertThat(first.previous()).contains(renamed);
        assertThat(second.previous())
                .hasValueSatisfying(previous -> assertThat(previous.cancelled()).isTrue());
        assertThat(ScheduleOccurrences.of(weekly, SEOUL, overrides.of(weekly.id()))
                        .occursOn(MONDAY))
                .isFalse();
    }

    /** OVR-12. 지운 회차의 완료 기록은 지우지 않는다 — 원래대로 두면 그대로 보인다. */
    @Test
    void cancellingKeepsTheCompletionRecords() throws Exception {
        JsonNode shared = OccurrenceOverrideFixtureTest.caseOf("OVR-12");
        InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
        Schedule series = schedules.given(ownedBy(USER, OccurrenceOverrideFixtureTest.seriesOf(shared.get("series"))));
        shared.get("completedDates")
                .forEach(date ->
                        completions.complete(series.id(), LocalDate.parse(date.asText()), java.time.Instant.EPOCH));
        LocalDate cancelled =
                LocalDate.parse(shared.get("overrides").get(0).get("date").asText());

        cancel.cancel(
                USER, series.id(), cancelled, ZoneId.of(shared.get("viewerZone").asText()));

        assertThat(completions.datesSince(series.id(), LocalDate.of(2026, 1, 1)))
                .extracting(LocalDate::toString)
                .containsExactlyElementsOf(textsOf(shared.get("expect").get("completedDates")));
    }

    @Test
    void restoresToTheOriginalAndToleratesNothingThere() {
        Schedule weekly = schedules.given(weekly());
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(MONDAY));

        restore.restore(USER, weekly.id(), MONDAY);
        restore.restore(USER, weekly.id(), MONDAY);
        restore.restore(USER, weekly.id(), MONDAY.plusDays(1));

        assertThat(overrides.of(weekly.id()).isEmpty()).isTrue();
        assertThatThrownBy(() -> restore.restore(UUID.randomUUID(), weekly.id(), MONDAY))
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    /** 되돌리기 사본의 예외로 되돌려 놓는다. 그 사이 규칙이 바뀌어 날짜가 회차가 아니면 되돌리지 못한다. */
    @Test
    void restoresToAPreviousOverride() {
        Schedule weekly = schedules.given(weekly());
        OccurrenceOverride renamed = OccurrenceOverride.of(MONDAY, null, null, null, "분기 회의", null);
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(MONDAY));

        restore.restoreTo(USER, weekly.id(), MONDAY, Optional.of(renamed), SEOUL);

        assertThat(overrides.of(weekly.id()).on(MONDAY)).contains(renamed);
        assertThatThrownBy(() -> restore.restoreTo(USER, weekly.id(), MONDAY.plusDays(1), Optional.empty(), SEOUL))
                .isInstanceOf(OccurrenceNotFoundException.class);
    }

    /** Q-A. 요일을 바꾸면 사라질 예외를 저장하기 전에 알려 준다. 같은 규칙이면 아무것도 사라지지 않는다. */
    @Test
    void previewsWhichOverridesASeriesEditWouldDrop() {
        Schedule weekly = schedules.given(weekly());
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(MONDAY));
        overrides.given(weekly.id(), OccurrenceOverride.of(MONDAY.plusDays(7), null, null, null, "분기 회의", null));

        PreviewSeriesEdit.Impact toWednesday = preview.preview(USER, weekly.id(), weekdays(List.of(3)), SEOUL);
        PreviewSeriesEdit.Impact sameRule = preview.preview(USER, weekly.id(), weekdays(List.of()), SEOUL);

        assertThat(toWednesday.dropped())
                .extracting(OccurrenceOverride::date)
                .containsExactly(MONDAY, MONDAY.plusDays(7));
        assertThat(sameRule.dropped()).isEmpty();
        assertThat(overrides.of(weekly.id()).size()).as("미리 보기는 저장하지 않는다").isEqualTo(2);
    }

    private static List<String> textsOf(JsonNode array) {
        List<String> texts = new java.util.ArrayList<>();
        array.forEach(node -> texts.add(node.asText()));
        return texts;
    }

    private static ScheduleUpdate weekdays(List<Integer> weekdays) {
        return new ScheduleUpdate(
                null, null, null, null, null, null, null, null, null, false, null, null, weekdays, null, false, null,
                false);
    }

    private static Schedule weekly() {
        return Schedule.create(USER, newSchedule(ScheduleRecurrence.WEEKLY));
    }

    private static NewSchedule newSchedule(ScheduleRecurrence recurrence) {
        return new NewSchedule(
                "주간 회의",
                null,
                at("2026-09-21T10:00:00+09:00"),
                at("2026-09-21T11:00:00+09:00"),
                false,
                "Asia/Seoul",
                "회의실 A",
                null,
                null,
                List.of(),
                recurrence,
                null);
    }

    private static Schedule ownedBy(UUID userId, Schedule schedule) {
        return new Schedule(
                schedule.id(),
                userId,
                schedule.title(),
                schedule.description(),
                schedule.startAt(),
                schedule.endAt(),
                schedule.allDay(),
                schedule.timezone(),
                schedule.location(),
                schedule.color(),
                schedule.categoryId(),
                schedule.source(),
                schedule.readOnly(),
                schedule.interpretationId(),
                schedule.origin(),
                schedule.externalCalendar(),
                schedule.status(),
                schedule.reminderMinutesBeforeList(),
                schedule.recurrence(),
                schedule.recurrenceEndAt(),
                schedule.recurrenceWeekdays(),
                schedule.anniversarySinceYear(),
                schedule.milestoneDays());
    }

    private static OffsetDateTime at(String value) {
        return OffsetDateTime.parse(value);
    }
}
