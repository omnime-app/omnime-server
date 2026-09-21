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

    /** 반년치가 밀린 사람에게 이백 건을 주면 예정 탭이 밀린 일로만 찬다. 전체 수는 따로 센다. */
    @Test
    void capsTheListButStillCountsEverything() {
        IntStream.rangeClosed(1, ListOverdueSchedules.MAX_ITEMS + 7)
                .forEach(day -> save("밀린 " + day, TODAY.minusDays(day), todoCategory, ScheduleRecurrence.NONE));

        OverdueSchedules overdue = list.list(userId, TODAY);

        assertThat(overdue.schedules()).hasSize(ListOverdueSchedules.MAX_ITEMS);
        assertThat(overdue.total()).isEqualTo(ListOverdueSchedules.MAX_ITEMS + 7L);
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
