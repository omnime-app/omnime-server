package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.history.InMemoryScheduleEditHistory;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 묶음 만들기의 규칙은 한 건 만들기와 같다 — 그리고 걸린 항목은 그 자리만 빠지고, 남은 것은 쓰기 한 번에 들어간다.
 */
class CreateSchedulesTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID MY_CATEGORY = UUID.randomUUID();
    private static final UUID TRIP_CATEGORY = UUID.randomUUID();
    private static final UUID FOREIGN_CATEGORY = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleEditHistory history = new InMemoryScheduleEditHistory();
    private final List<List<Schedule>> writes = new ArrayList<>();
    private final ScheduleCategoryOwnership categories = (userId, categoryId) -> {
        if (categoryId.equals(FOREIGN_CATEGORY)) {
            throw new DomainException("category not found: " + categoryId);
        }
    };
    private final CreateSchedules createSchedules = new CreateSchedules(
            schedules, categories, userId -> Set.of(TRIP_CATEGORY), new SaveNewSchedules(schedules, recordingEdits()) {
                @Override
                public List<Schedule> save(List<Schedule> fresh) {
                    writes.add(fresh);
                    return super.save(fresh);
                }
            });

    @Test
    void rejectsOnlyTheItemWithSomeoneElsesCategoryAndWritesTheRestOnce() {
        List<CreateSchedules.Outcome> outcomes = createSchedules.createAll(
                OWNER, List.of(paired("EK-1", MY_CATEGORY), paired("EK-2", FOREIGN_CATEGORY), paired("EK-3", null)));

        assertThat(outcomes.get(0).schedule()).isPresent();
        assertThat(outcomes.get(1).rejection()).hasValue("category not found: " + FOREIGN_CATEGORY);
        assertThat(outcomes.get(2).schedule()).isPresent();
        assertThat(writes).singleElement().satisfies(write -> assertThat(write)
                .extracting(schedule -> schedule.externalCalendar().eventId())
                .containsExactly("EK-1", "EK-3"));
        assertThat(history.newestFirst(outcomes.get(0).schedule().orElseThrow().id(), null, 10))
                .as("만든 줄도 같은 쓰기에서 남는다")
                .hasSize(1);
    }

    /** 모델이 거르는 규칙(여기서는 끝이 시작보다 앞)에 걸린 항목도 그 자리만 빠진다 — 묶음 전체가 막히면 매 맞추기가 같은 자리에서 멈춘다. */
    @Test
    void rejectsOnlyTheItemTheModelRefusesAndWritesTheRest() {
        NewSchedule backwards = new NewSchedule(
                "거꾸로", null, START_AT, START_AT.minusHours(1), false, "Asia/Seoul", null, null, List.of());

        List<CreateSchedules.Outcome> outcomes =
                createSchedules.createAll(OWNER, List.of(paired("EK-1", null), backwards, paired("EK-2", null)));

        assertThat(outcomes.get(1).rejection()).isPresent();
        assertThat(outcomes.get(0).schedule()).isPresent();
        assertThat(outcomes.get(2).schedule()).isPresent();
        assertThat(writes).singleElement().satisfies(write -> assertThat(write).hasSize(2));
    }

    /** 응답을 못 받고 다시 보낸 묶음이다. 이미 있는 것은 그대로 돌려주고 새로 쓰지 않는다. */
    @Test
    void returnsTheAlreadyPairedScheduleInsteadOfWritingItAgain() {
        Schedule existing = schedules.save(Schedule.create(OWNER, paired("EK-1", null)));

        List<CreateSchedules.Outcome> outcomes =
                createSchedules.createAll(OWNER, List.of(paired("EK-1", null), paired("EK-2", null)));

        assertThat(outcomes.get(0).schedule()).hasValue(existing);
        assertThat(writes).singleElement().satisfies(write -> assertThat(write)
                .extracting(schedule -> schedule.externalCalendar().eventId())
                .containsExactly("EK-2"));
    }

    /** 한 묶음에 같은 짝이 두 번 오면 한 번만 쓴다 — 두 번 쓰면 유니크 인덱스가 묶음 전체를 되돌린다. */
    @Test
    void writesASamePairOnceWhenItComesTwiceInOneBatch() {
        List<CreateSchedules.Outcome> outcomes =
                createSchedules.createAll(OWNER, List.of(paired("EK-1", null), paired("EK-1", null)));

        assertThat(outcomes.get(1).schedule()).isEqualTo(outcomes.get(0).schedule());
        assertThat(writes).singleElement().satisfies(write -> assertThat(write).hasSize(1));
    }

    @Test
    void shapesItineraryCategoriesLikeTheSingleCreate() {
        Schedule single = new CreateSchedule(schedules, categories, userId -> Set.of(TRIP_CATEGORY))
                .create(OWNER, paired("EK-1", TRIP_CATEGORY));

        Schedule batched = createSchedules
                .createAll(OWNER, List.of(paired("EK-2", TRIP_CATEGORY)))
                .getFirst()
                .schedule()
                .orElseThrow();

        assertThat(batched.allDay()).isEqualTo(single.allDay()).isTrue();
        assertThat(batched.startAt()).isEqualTo(single.startAt());
    }

    @Test
    void writesNothingWhenEveryItemIsRejectedOrAlreadyThere() {
        schedules.save(Schedule.create(OWNER, paired("EK-1", null)));

        createSchedules.createAll(OWNER, List.of(paired("EK-1", null), paired("EK-2", FOREIGN_CATEGORY)));

        assertThat(writes).isEmpty();
    }

    private RecordScheduleEdit recordingEdits() {
        return new RecordScheduleEdit(history, schedules, null, null, null, null, Clock.systemUTC());
    }

    private static NewSchedule paired(String eventId, UUID categoryId) {
        return new NewSchedule(
                "병원",
                null,
                START_AT,
                START_AT.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                categoryId,
                List.of(),
                ScheduleRecurrence.NONE,
                null,
                new ExternalCalendarLink("apple_local", eventId));
    }
}
