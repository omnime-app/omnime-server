package com.jaeychoi.omnime.domain.schedule.shift;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.SaveNewSchedules;

/** 근무 여러 날 만들기 — 권한·상한·같은 날 같은 시간대·시각 규칙을 서버가 다시 센다(개인 근무 서버 설계 5-2). */
class CreateShiftSchedulesTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID CATEGORY = UUID.randomUUID();
    private static final UUID OTHER_CATEGORY = UUID.randomUUID();
    private static final String SEOUL = "Asia/Seoul";

    private final ShiftTypeRef day =
            new ShiftTypeRef(UUID.randomUUID(), "데이", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, "#2563EB");
    private final ShiftTypeRef evening =
            new ShiftTypeRef(UUID.randomUUID(), "이브닝", "E", LocalTime.of(14, 0), LocalTime.of(22, 0), 30, "#16A34A");
    private final ShiftTypeRef night =
            new ShiftTypeRef(UUID.randomUUID(), "나이트", "N", LocalTime.of(23, 0), LocalTime.of(7, 0), 60, "#7C3AED");
    private final ShiftTypeRef foreign =
            new ShiftTypeRef(UUID.randomUUID(), "남의", "X", LocalTime.of(9, 0), LocalTime.of(18, 0), 0, null);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final ShiftTypes shiftTypes = new ShiftTypes() {
        @Override
        public Set<UUID> shiftCategoryIds(UUID userId) {
            return USER.equals(userId) ? Set.of(CATEGORY) : Set.of();
        }

        @Override
        public Optional<ShiftCategory> shiftCategory(UUID userId, UUID categoryId) {
            return USER.equals(userId) && CATEGORY.equals(categoryId)
                    ? Optional.of(new ShiftCategory(CATEGORY, "근무", List.of(day, evening, night)))
                    : Optional.empty();
        }
    };
    /** 저장소에 있는 근무 날 — 실제 어댑터처럼 지운 일정은 보지 않는다. */
    private final ShiftDays shiftDays = (typeIds, from, to) -> schedules.findAllByCategoryId(USER, CATEGORY).stream()
            .map(Schedule::personalShift)
            .filter(shift -> shift != null && typeIds.contains(shift.typeId()))
            .filter(shift -> !shift.date().isBefore(from) && !shift.date().isAfter(to))
            .map(shift -> new ShiftDayKey(shift.typeId(), shift.date()))
            .collect(Collectors.toSet());

    private CreateShiftSchedules create(SaveNewSchedules save, int limit) {
        return new CreateShiftSchedules(
                InMemoryScheduleCategoryOwnership.owning(USER, CATEGORY),
                shiftTypes,
                shiftDays,
                save,
                new ShiftBatchLimit(limit));
    }

    private final CreateShiftSchedules create = create(new SaveNewSchedules(schedules, RecordScheduleEdit.none()), 62);

    private static ShiftScheduleBatch batch(ShiftDay... days) {
        return new ShiftScheduleBatch(CATEGORY, SEOUL, null, null, null, List.of(60), List.of(days));
    }

    private static ShiftDay on(String date, ShiftTypeRef type) {
        return new ShiftDay(LocalDate.parse(date), type.id(), null, null);
    }

    @Test
    void makesOnePlainScheduleADayAndCopiesTheShiftTypeAsValues() {
        ShiftBatchResult result = create.create(USER, batch(on("2026-11-02", day), on("2026-11-03", day)));

        assertThat(result.skipped()).isEmpty();
        assertThat(result.created()).hasSize(2);
        Schedule first = result.created().get(0);
        assertThat(first.title()).as("제목을 비우면 종류 이름").isEqualTo("근무");
        assertThat(first.categoryId()).isEqualTo(CATEGORY);
        assertThat(first.recurrence()).isEqualTo(ScheduleRecurrence.NONE);
        assertThat(first.allDay()).isFalse();
        assertThat(first.reminderMinutesBeforeList()).containsExactly(60);
        assertThat(first.startAt()).isEqualTo(OffsetDateTime.parse("2026-11-02T07:00+09:00"));
        assertThat(first.endAt()).isEqualTo(OffsetDateTime.parse("2026-11-02T15:00+09:00"));
        assertThat(first.personalShift().typeId()).isEqualTo(day.id());
        assertThat(first.personalShift().code()).isEqualTo("D");
        assertThat(first.personalShift().name()).isEqualTo("데이");
        assertThat(first.personalShift().color()).isEqualTo("#2563EB");
        assertThat(first.personalShift().breakMinutes()).as("휴게를 넣을 때 복사한다").isEqualTo(60);
        assertThat(first.personalShift().date()).isEqualTo(LocalDate.parse("2026-11-02"));
    }

    @Test
    void endsANightShiftTheNextMorning() {
        Schedule shift =
                create.create(USER, batch(on("2026-11-03", night))).created().getFirst();

        assertThat(shift.startAt()).isEqualTo(OffsetDateTime.parse("2026-11-03T23:00+09:00"));
        assertThat(shift.endAt()).isEqualTo(OffsetDateTime.parse("2026-11-04T07:00+09:00"));
        assertThat(shift.personalShift().date()).as("근무 날은 시작한 날").isEqualTo(LocalDate.parse("2026-11-03"));
    }

    @Test
    void takesTheTimesChangedForThatDayOnly() {
        ShiftDay changed =
                new ShiftDay(LocalDate.parse("2026-11-12"), night.id(), LocalTime.of(22, 0), LocalTime.of(6, 0));

        Schedule shift = create.create(USER, batch(changed)).created().getFirst();

        assertThat(shift.startAt()).isEqualTo(OffsetDateTime.parse("2026-11-12T22:00+09:00"));
        assertThat(shift.endAt()).isEqualTo(OffsetDateTime.parse("2026-11-13T06:00+09:00"));
        assertThat(shift.personalShift().code()).isEqualTo("N");
    }

    @Test
    void refusesAChangedTimeWhoseStartAndEndAreTheSame() {
        ShiftDay changed =
                new ShiftDay(LocalDate.parse("2026-11-12"), day.id(), LocalTime.of(9, 0), LocalTime.of(9, 0));

        assertThatThrownBy(() -> create.create(USER, batch(changed))).isInstanceOf(InvalidShiftTimeException.class);
        assertThat(schedules.saved()).isEmpty();
    }

    @Test
    void keepsTheBreakOutOfTheScheduleTimes() {
        Schedule shift =
                create.create(USER, batch(on("2026-11-02", day))).created().getFirst();

        assertThat(shift.endAt().toInstant().getEpochSecond()
                        - shift.startAt().toInstant().getEpochSecond())
                .as("휴게 1시간은 일정 시각을 줄이지 않는다 — 근무 시간대의 시작~끝 그대로")
                .isEqualTo(8 * 3600);
    }

    @Test
    void letsTwoDifferentShiftTypesShareADay() {
        ShiftBatchResult result = create.create(USER, batch(on("2026-11-09", day), on("2026-11-09", evening)));

        assertThat(result.created()).extracting(s -> s.personalShift().code()).containsExactly("D", "E");
        assertThat(result.skipped()).isEmpty();
    }

    @Test
    void skipsTheSameShiftTypeTwiceOnADayWithinOneRequest() {
        ShiftBatchResult result = create.create(USER, batch(on("2026-11-09", day), on("2026-11-09", day)));

        assertThat(result.created()).hasSize(1);
        assertThat(result.skipped())
                .containsExactly(new SkippedShift(LocalDate.parse("2026-11-09"), day.id(), "D", "ALREADY_EXISTS"));
    }

    @Test
    void skipsOnlyTheDaysThatAlreadyHaveThatShiftType() {
        create.create(USER, batch(on("2026-11-09", evening)));

        ShiftBatchResult result =
                create.create(USER, batch(on("2026-11-08", day), on("2026-11-09", evening), on("2026-11-09", day)));

        assertThat(result.created())
                .extracting(s ->
                        s.personalShift().date().toString() + s.personalShift().code())
                .containsExactly("2026-11-08D", "2026-11-09D");
        assertThat(result.skipped())
                .containsExactly(new SkippedShift(LocalDate.parse("2026-11-09"), evening.id(), "E", "ALREADY_EXISTS"));
    }

    @Test
    void sendingTheSameRequestAgainMakesNoSecondCopy() {
        ShiftScheduleBatch month = batch(on("2026-11-02", day), on("2026-11-03", night), on("2026-11-04", evening));
        create.create(USER, month);

        ShiftBatchResult again = create.create(USER, month);

        assertThat(again.created()).isEmpty();
        assertThat(again.skipped()).hasSize(3);
        assertThat(schedules.findAllByCategoryId(USER, CATEGORY)).hasSize(3);
    }

    @Test
    void retriesOnceWithoutTheDayAnotherDeviceTookMeanwhile() {
        List<Integer> sizes = new ArrayList<>();
        SaveNewSchedules racing = new SaveNewSchedules(schedules, RecordScheduleEdit.none()) {
            @Override
            public List<Schedule> save(List<Schedule> fresh) {
                sizes.add(fresh.size());
                if (sizes.size() == 1) {
                    // 그 사이 다른 기기가 11월 2일 데이를 넣었다 — DB 유니크가 거절해 묶음이 되돌아갔다.
                    super.save(List.of(fresh.getFirst()));
                    throw new ShiftAlreadyExistsException(new RuntimeException("ux_schedules_shift_day"));
                }
                return super.save(fresh);
            }
        };

        ShiftBatchResult result = create(racing, 62).create(USER, batch(on("2026-11-02", day), on("2026-11-03", day)));

        assertThat(sizes).containsExactly(2, 1);
        assertThat(result.created())
                .extracting(s -> s.personalShift().date())
                .containsExactly(LocalDate.parse("2026-11-03"));
        assertThat(result.skipped()).extracting(SkippedShift::date).containsExactly(LocalDate.parse("2026-11-02"));
    }

    @Test
    void refusesMoreDaysThanTheLimitAndMakesNothing() {
        List<ShiftDay> days = new ArrayList<>();
        LocalDate start = LocalDate.parse("2026-11-01");
        for (int i = 0; i < 63; i++) {
            days.add(new ShiftDay(start.plusDays(i), day.id(), null, null));
        }

        assertThatThrownBy(() ->
                        create.create(USER, new ShiftScheduleBatch(CATEGORY, SEOUL, null, null, null, null, days)))
                .isInstanceOfSatisfying(ShiftBatchLimitExceededException.class, e -> assertThat(e.limit())
                        .isEqualTo(62));
        assertThat(schedules.saved()).isEmpty();

        ShiftBatchResult sixtyTwo = create.create(
                USER, new ShiftScheduleBatch(CATEGORY, SEOUL, null, null, null, null, days.subList(0, 62)));
        assertThat(sixtyTwo.created()).hasSize(62);
    }

    @Test
    void refusesAShiftTypeOfAnotherCategoryAndMakesNothing() {
        assertThatThrownBy(() -> create.create(USER, batch(on("2026-11-02", day), on("2026-11-03", foreign))))
                .isInstanceOfSatisfying(ShiftTypeNotFoundException.class, e -> assertThat(e.dates())
                        .containsExactly(LocalDate.parse("2026-11-03")));
        assertThat(schedules.saved()).isEmpty();
    }

    @Test
    void refusesSomeoneElsesCategory() {
        UUID stranger = UUID.randomUUID();

        assertThatThrownBy(() -> create.create(stranger, batch(on("2026-11-02", day))))
                .as("소유 확인이 먼저다 — 실제 조립에서는 404 CATEGORY_NOT_FOUND")
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("does not belong");
        assertThat(schedules.saved()).isEmpty();
    }

    @Test
    void refusesACategoryThatIsNotAShiftCategory() {
        CreateShiftSchedules plain = new CreateShiftSchedules(
                InMemoryScheduleCategoryOwnership.owning(USER, OTHER_CATEGORY),
                shiftTypes,
                shiftDays,
                new SaveNewSchedules(schedules, RecordScheduleEdit.none()),
                new ShiftBatchLimit(62));

        assertThatThrownBy(() -> plain.create(
                        USER,
                        new ShiftScheduleBatch(
                                OTHER_CATEGORY, SEOUL, null, null, null, null, List.of(on("2026-11-02", day)))))
                .isInstanceOf(ShiftCategoryRequiredException.class);
    }

    @Test
    void writesTheGivenTitleOnEveryDay() {
        ShiftBatchResult result = create.create(
                USER,
                new ShiftScheduleBatch(CATEGORY, SEOUL, "편의점", "역 앞", "메모", List.of(), List.of(on("2026-11-02", day))));

        Schedule shift = result.created().getFirst();
        assertThat(shift.title()).isEqualTo("편의점");
        assertThat(shift.location()).isEqualTo("역 앞");
        assertThat(shift.description()).isEqualTo("메모");
    }

    @Test
    void pushesAStartInsideADaylightSavingGapLater() {
        ShiftTypeRef early = new ShiftTypeRef(day.id(), "데이", "D", LocalTime.of(2, 30), LocalTime.of(10, 0), 0, null);
        CreateShiftSchedules newYork = new CreateShiftSchedules(
                InMemoryScheduleCategoryOwnership.owning(USER, CATEGORY),
                new ShiftTypes() {
                    @Override
                    public Set<UUID> shiftCategoryIds(UUID userId) {
                        return Set.of(CATEGORY);
                    }

                    @Override
                    public Optional<ShiftCategory> shiftCategory(UUID userId, UUID categoryId) {
                        return Optional.of(new ShiftCategory(CATEGORY, "근무", List.of(early)));
                    }
                },
                shiftDays,
                new SaveNewSchedules(schedules, RecordScheduleEdit.none()),
                new ShiftBatchLimit(62));

        Schedule shift = newYork.create(
                        USER,
                        new ShiftScheduleBatch(
                                CATEGORY,
                                "America/New_York",
                                null,
                                null,
                                null,
                                null,
                                List.of(new ShiftDay(LocalDate.parse("2027-03-14"), early.id(), null, null))))
                .created()
                .getFirst();

        assertThat(shift.startAt()).isEqualTo(OffsetDateTime.parse("2027-03-14T03:30-04:00"));
        assertThat(shift.personalShift().date()).isEqualTo(LocalDate.parse("2027-03-14"));
    }
}
