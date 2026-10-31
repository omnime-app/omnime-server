package com.jaeychoi.omnime.domain.schedule.shift;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.InMemoryShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.overtime.RecordShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/** 만든 뒤의 개인 근무 — PATCH 규칙(시각 옮기기·시간대 바꾸기·반복 막기)과 외부 캘린더 제목. */
class PersonalShiftScheduleTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID SHIFT_CATEGORY = UUID.randomUUID();
    private static final UUID PLAIN_CATEGORY = UUID.randomUUID();

    private ShiftTypeRef day =
            new ShiftTypeRef(UUID.randomUUID(), "데이", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, "#2563EB");
    private final ShiftTypeRef night =
            new ShiftTypeRef(UUID.randomUUID(), "나이트", "N", LocalTime.of(23, 0), LocalTime.of(7, 0), 90, "#7C3AED");

    private final ShiftTypes shiftTypes = new ShiftTypes() {
        @Override
        public Set<UUID> shiftCategoryIds(UUID userId) {
            return Set.of(SHIFT_CATEGORY);
        }

        @Override
        public Optional<ShiftCategory> shiftCategory(UUID userId, UUID categoryId) {
            return SHIFT_CATEGORY.equals(categoryId)
                    ? Optional.of(new ShiftCategory(SHIFT_CATEGORY, "근무", List.of(day, night)))
                    : Optional.empty();
        }
    };
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final UpdateSchedule update = new UpdateSchedule(
            schedules, InMemoryScheduleCategoryOwnership.allowingAll(), ItineraryCategories.NONE, shiftTypes);

    private Schedule dayShiftOn(String date) {
        ShiftSpan span = ShiftSpan.of(LocalDate.parse(date), day.start(), day.end(), java.time.ZoneId.of("Asia/Seoul"));
        Schedule plain =
                Schedule.create(USER, input(SHIFT_CATEGORY, span.start(), span.end(), ScheduleRecurrence.NONE));
        return schedules.save(plain.withPersonalShift(day.copy(), span.start(), span.end()));
    }

    private static NewSchedule input(
            UUID category, OffsetDateTime start, OffsetDateTime end, ScheduleRecurrence recurrence) {
        return new NewSchedule(
                "근무",
                null,
                start,
                end,
                false,
                "Asia/Seoul",
                null,
                null,
                category,
                List.of(),
                recurrence,
                null,
                ExternalCalendarLink.none(),
                List.of());
    }

    private static ScheduleUpdate times(OffsetDateTime start, OffsetDateTime end, UUID shiftTypeId) {
        return new ScheduleUpdate(
                null,
                null,
                start,
                end,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                false,
                shiftTypeId);
    }

    @Test
    void movingTheTimesKeepsTheShiftTypeAndRecountsTheShiftDay() {
        Schedule shift = dayShiftOn("2026-11-03");

        Schedule moved = update.update(
                USER,
                shift.id(),
                times(
                        OffsetDateTime.parse("2026-11-04T08:00+09:00"),
                        OffsetDateTime.parse("2026-11-04T16:00+09:00"),
                        null));

        assertThat(moved.personalShift().typeId()).isEqualTo(day.id());
        assertThat(moved.personalShift().code()).isEqualTo("D");
        assertThat(moved.personalShift().date()).isEqualTo(LocalDate.parse("2026-11-04"));
    }

    @Test
    void changingTheShiftTypeCopiesTheNewValuesAndFillsItsTimesOnTheSameDay() {
        Schedule shift = dayShiftOn("2026-11-03");

        Schedule retyped = update.update(USER, shift.id(), times(shift.startAt(), shift.endAt(), night.id()));

        assertThat(retyped.personalShift().typeId()).isEqualTo(night.id());
        assertThat(retyped.personalShift().code()).isEqualTo("N");
        assertThat(retyped.personalShift().name()).isEqualTo("나이트");
        assertThat(retyped.personalShift().color()).isEqualTo("#7C3AED");
        assertThat(retyped.personalShift().breakMinutes()).as("휴게도 새 시간대 값으로").isEqualTo(90);
        assertThat(retyped.startAt())
                .as("앱이 다시 보낸 같은 시각은 고치지 않은 것")
                .isEqualTo(OffsetDateTime.parse("2026-11-03T23:00+09:00"));
        assertThat(retyped.endAt()).isEqualTo(OffsetDateTime.parse("2026-11-04T07:00+09:00"));
        assertThat(retyped.personalShift().date()).isEqualTo(LocalDate.parse("2026-11-03"));
    }

    @Test
    void changingTheShiftTypeWithOtherTimesFollowsThoseTimes() {
        Schedule shift = dayShiftOn("2026-11-03");
        OffsetDateTime start = OffsetDateTime.parse("2026-11-03T22:00+09:00");
        OffsetDateTime end = OffsetDateTime.parse("2026-11-04T06:00+09:00");

        Schedule retyped = update.update(USER, shift.id(), times(start, end, night.id()));

        assertThat(retyped.personalShift().code()).isEqualTo("N");
        assertThat(retyped.startAt()).isEqualTo(start);
        assertThat(retyped.endAt()).isEqualTo(end);
    }

    @Test
    void changingTheShiftTypeKeepsTheOvertime() {
        Schedule shift = dayShiftOn("2026-11-03");
        ShiftOvertime overtime = new ShiftOvertime(100, ShiftOvertime.Side.AFTER, "재고 정리");
        InMemoryShiftOvertimes overtimes = new InMemoryShiftOvertimes(schedules);
        new RecordShiftOvertime(schedules, overtimes, Clock.systemUTC()).record(USER, shift.id(), overtime);

        Schedule retyped = update.update(USER, shift.id(), times(null, null, night.id()));

        assertThat(retyped.personalShift().code()).isEqualTo("N");
        assertThat(overtimes.find(shift.id(), USER))
                .as("연장은 따로 된 표라 시간대를 바꿔도 남는다")
                .contains(overtime);
    }

    @Test
    void sendingTheSameShiftTypeAgainCopiesNothing() {
        Schedule shift = dayShiftOn("2026-11-03");
        day = new ShiftTypeRef(day.id(), "주간", "J", day.start(), day.end(), 0, "#000000");

        Schedule same = update.update(
                USER, shift.id(), times(null, null, shift.personalShift().typeId()));

        assertThat(same.personalShift().code()).as("그 사이 시간대를 고쳐도 지난 근무는 그대로").isEqualTo("D");
        assertThat(same.personalShift().name()).isEqualTo("데이");
        assertThat(same.personalShift().breakMinutes())
                .as("휴게도 그대로 — 지난 근무의 근무 시간 합계가 바뀌지 않는다")
                .isEqualTo(60);
    }

    @Test
    void refusesAShiftTypeThatIsNotOneOfTheCategorysTypes() {
        Schedule shift = dayShiftOn("2026-11-03");

        assertThatThrownBy(() -> update.update(USER, shift.id(), times(null, null, UUID.randomUUID())))
                .isInstanceOfSatisfying(ShiftTypeNotFoundException.class, e -> assertThat(e.dates())
                        .containsExactly(LocalDate.parse("2026-11-03")));
    }

    @Test
    void refusesARecurrenceOnAShiftCategorySchedule() {
        Schedule shift = dayShiftOn("2026-11-03");
        ScheduleUpdate weekly = new ScheduleUpdate(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                ScheduleRecurrence.WEEKLY,
                null,
                false);

        assertThatThrownBy(() -> update.update(USER, shift.id(), weekly))
                .isInstanceOf(ShiftRecurrenceNotAllowedException.class);
    }

    @Test
    void refusesMovingARepeatingScheduleIntoAShiftCategory() {
        Schedule repeating = schedules.save(Schedule.create(
                USER,
                input(
                        PLAIN_CATEGORY,
                        OffsetDateTime.parse("2026-11-03T09:00+09:00"),
                        OffsetDateTime.parse("2026-11-03T10:00+09:00"),
                        ScheduleRecurrence.DAILY)));
        ScheduleUpdate move = new ScheduleUpdate(
                null, null, null, null, null, null, null, null, SHIFT_CATEGORY, false, null, null, null, false);

        assertThatThrownBy(() -> update.update(USER, repeating.id(), move))
                .isInstanceOf(ShiftRecurrenceNotAllowedException.class);
    }

    @Test
    void refusesCreatingARepeatingScheduleInAShiftCategory() {
        CreateSchedule create = new CreateSchedule(
                schedules,
                InMemoryScheduleCategoryOwnership.allowingAll(),
                ItineraryCategories.NONE,
                RecordScheduleEdit.none(),
                shiftTypes);

        assertThatThrownBy(() -> create.create(
                        USER,
                        input(
                                SHIFT_CATEGORY,
                                OffsetDateTime.parse("2026-11-03T09:00+09:00"),
                                OffsetDateTime.parse("2026-11-03T10:00+09:00"),
                                ScheduleRecurrence.WEEKLY)))
                .isInstanceOf(ShiftRecurrenceNotAllowedException.class);
        assertThat(schedules.saved()).isEmpty();
    }

    @Test
    void writesTheCodeAfterTheTitleForAnExternalCalendarAndTakesItOffWhenReadingBack() {
        PersonalShift shift = PersonalShift.copyOf(night.id(), "N", "나이트", null, 90);

        String exported = shift.exportTitle("근무");

        assertThat(exported).isEqualTo("근무 · N");
        assertThat(PersonalShift.importedTitle(exported, "N")).isEqualTo("근무");
        assertThat(PersonalShift.importedTitle("근무 · N · N", "N")).as("한 번만 뗀다").isEqualTo("근무 · N");
        assertThat(PersonalShift.importedTitle("병원", "N")).as("밖에서 통째로 바꾼 제목").isEqualTo("병원");
        assertThat(PersonalShift.importedTitle("근무 · D", "N")).isEqualTo("근무 · D");
        assertThat(PersonalShift.importedTitle(" · N", "N"))
                .as("떼고 남는 것이 없으면 그대로")
                .isEqualTo(" · N");
    }
}
