package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.OverdueSchedules;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

class ListOverdueSchedulesTest {

    private static final OffsetDateTime TODAY = OffsetDateTime.parse("2026-09-18T00:00:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final UUID userId = UUID.randomUUID();
    private final UUID todoCategory = UUID.randomUUID();
    private final UUID plainCategory = UUID.randomUUID();

    private final ListOverdueSchedules list = new ListOverdueSchedules(schedules, user -> Set.of(todoCategory));

    @Test
    void pushesWhatPassedItsDeadlineWithoutBeingChecked() {
        Schedule late = save("세금 신고", TODAY.minusDays(8), todoCategory, ScheduleRecurrence.NONE);

        OverdueSchedules overdue = list.list(userId, TODAY);

        assertThat(overdue.schedules()).extracting(Schedule::id).containsExactly(late.id());
        assertThat(overdue.total()).isEqualTo(1);
    }

    /** 오늘 마감은 아직 밀린 것이 아니다. */
    @Test
    void leavesTodaysDeadlineAlone() {
        save("보고서", TODAY.plusHours(9), todoCategory, ScheduleRecurrence.NONE);

        assertThat(list.list(userId, TODAY).schedules()).isEmpty();
    }

    @Test
    void leavesWhatWasAlreadyChecked() {
        Schedule done = save("끝낸 것", TODAY.minusDays(3), todoCategory, ScheduleRecurrence.NONE);
        schedules.markCompleted(done.id());

        assertThat(list.list(userId, TODAY).schedules()).isEmpty();
    }

    /** 성격이 기본인 종류는 해낼 것이 아니라 밀릴 수가 없다. */
    @Test
    void ignoresCategoriesThatHaveNoDeadline() {
        save("지난 회의", TODAY.minusDays(3), plainCategory, ScheduleRecurrence.NONE);

        assertThat(list.list(userId, TODAY).schedules()).isEmpty();
    }

    /** 반복의 지난 회차는 오늘로 넘어오지 않는다. 넣으면 며칠 빠뜨린 사람의 예정 탭이 덮인다. */
    @Test
    void ignoresRepeatingSchedules() {
        save("매주 보고", TODAY.minusDays(3), todoCategory, ScheduleRecurrence.WEEKLY);

        assertThat(list.list(userId, TODAY).schedules()).isEmpty();
    }

    @Test
    void ordersTheLatestDeadlineFirst() {
        Schedule older = save("오래된 것", TODAY.minusDays(20), todoCategory, ScheduleRecurrence.NONE);
        Schedule newer = save("최근 것", TODAY.minusDays(2), todoCategory, ScheduleRecurrence.NONE);

        assertThat(list.list(userId, TODAY).schedules())
                .extracting(Schedule::id)
                .containsExactly(newer.id(), older.id());
    }

    /** 묶음이 예정 탭을 다 차지하지 않게 자른다. 전체 수는 따로 센다. */
    @Test
    void capsTheListButStillCountsEverything() {
        IntStream.rangeClosed(1, ListOverdueSchedules.DEFAULT_MAX_ITEMS + 7)
                .forEach(hour -> save("밀린 " + hour, TODAY.minusHours(hour), todoCategory, ScheduleRecurrence.NONE));

        OverdueSchedules overdue = list.list(userId, TODAY);

        assertThat(overdue.schedules()).hasSize(ListOverdueSchedules.DEFAULT_MAX_ITEMS);
        assertThat(overdue.total()).isEqualTo(ListOverdueSchedules.DEFAULT_MAX_ITEMS + 7L);
    }

    /** 기간보다 오래 밀린 것은 묶음에도 수에도 없다. 경계 날(오늘 0시에서 정확히 90일 전)까지는 든다. */
    @Test
    void leavesWhatIsOlderThanTheWindow() {
        Schedule edge = save(
                "경계", TODAY.minusDays(ListOverdueSchedules.DEFAULT_WINDOW_DAYS), todoCategory, ScheduleRecurrence.NONE);
        save(
                "너무 오래됨",
                TODAY.minusDays(ListOverdueSchedules.DEFAULT_WINDOW_DAYS).minusSeconds(1),
                todoCategory,
                ScheduleRecurrence.NONE);

        OverdueSchedules overdue = list.list(userId, TODAY);

        assertThat(overdue.schedules()).extracting(Schedule::id).containsExactly(edge.id());
        assertThat(overdue.total()).isEqualTo(1);
    }

    /** 기간과 상한은 설정으로 바꾼다. */
    @Test
    void followsTheConfiguredWindowAndCap() {
        ListOverdueSchedules narrow = new ListOverdueSchedules(schedules, user -> Set.of(todoCategory), 7, 2);
        IntStream.rangeClosed(1, 10)
                .forEach(day -> save("밀린 " + day, TODAY.minusDays(day), todoCategory, ScheduleRecurrence.NONE));

        OverdueSchedules overdue = narrow.list(userId, TODAY);

        assertThat(overdue.schedules()).hasSize(2);
        assertThat(overdue.total()).isEqualTo(7);
    }

    /** 마감을 쓰는 종류가 하나도 없으면 물어볼 것도 없다. */
    @Test
    void asksNothingWhenNoCategoryHasADeadline() {
        save("세금 신고", TODAY.minusDays(8), todoCategory, ScheduleRecurrence.NONE);
        ListOverdueSchedules empty = new ListOverdueSchedules(schedules, user -> Set.of());

        assertThat(empty.list(userId, TODAY).schedules()).isEmpty();
        assertThat(empty.list(userId, TODAY).total()).isZero();
    }

    @Test
    void leavesOtherPeoplesSchedulesAlone() {
        save("세금 신고", TODAY.minusDays(8), todoCategory, ScheduleRecurrence.NONE);

        assertThat(list.list(UUID.randomUUID(), TODAY).schedules()).isEmpty();
    }

    private Schedule save(String title, OffsetDateTime deadline, UUID categoryId, ScheduleRecurrence recurrence) {
        return schedules.save(Schedule.create(
                userId,
                new NewSchedule(
                        title,
                        null,
                        deadline,
                        deadline,
                        true,
                        "Asia/Seoul",
                        null,
                        null,
                        categoryId,
                        List.of(),
                        recurrence,
                        null,
                        null)));
    }
}
