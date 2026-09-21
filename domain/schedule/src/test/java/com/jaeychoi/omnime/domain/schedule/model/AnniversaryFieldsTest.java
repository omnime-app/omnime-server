package com.jaeychoi.omnime.domain.schedule.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidMilestoneDaysException;

class AnniversaryFieldsTest {

    private static final OffsetDateTime DAY = OffsetDateTime.parse("2026-10-05T00:00:00+09:00");

    private Schedule schedule(ScheduleRecurrence recurrence, Integer sinceYear, List<Integer> milestones) {
        return Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "결혼기념일",
                        null,
                        DAY,
                        DAY,
                        true,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        null,
                        null,
                        List.of(),
                        sinceYear,
                        milestones));
    }

    @Test
    void keepsTheFirstYearOfAYearlyAnniversary() {
        assertThat(schedule(ScheduleRecurrence.YEARLY, 2023, List.of()).anniversarySinceYear())
                .isEqualTo(2023);
    }

    /// 모르는 기념일도 있고, 그때는 D-수만 보이면 된다. 없는 해를 지어내면 몇 번째인지가 틀린다.
    @Test
    void leavesTheFirstYearEmptyWhenItIsNotKnown() {
        assertThat(schedule(ScheduleRecurrence.YEARLY, null, List.of()).anniversarySinceYear())
                .isNull();
    }

    /// 매년이 아니면 "몇 주년"을 셀 수 없다. 남겨 두면 읽지 않는 값이 조용히 쌓인다.
    @Test
    void clearsTheFirstYearWhenItIsNotYearly() {
        assertThat(schedule(ScheduleRecurrence.NONE, 2023, List.of()).anniversarySinceYear())
                .isNull();
        assertThat(schedule(ScheduleRecurrence.MONTHLY, 2023, List.of()).anniversarySinceYear())
                .isNull();
    }

    @Test
    void keepsTheMilestonesSortedAndDeduplicated() {
        assertThat(schedule(ScheduleRecurrence.NONE, null, List.of(1000, 100, 100))
                        .milestoneDays())
                .containsExactly(100, 1000);
    }

    /// 100·200·1000은 같은 간격이 아니라 어떤 반복 규칙으로도 떨어지지 않는다. 반복이 아니라 목록이다.
    @Test
    void clearsTheMilestonesWhenItRepeats() {
        assertThat(schedule(ScheduleRecurrence.YEARLY, null, List.of(100)).milestoneDays())
                .isEmpty();
    }

    @Test
    void refusesAMilestoneThatIsNotADayCount() {
        assertThatThrownBy(() -> schedule(ScheduleRecurrence.NONE, null, List.of(0)))
                .isInstanceOf(InvalidMilestoneDaysException.class);
        assertThatThrownBy(() -> schedule(ScheduleRecurrence.NONE, null, List.of(50_001)))
                .isInstanceOf(InvalidMilestoneDaysException.class);
    }

    /// 스무 개면 그것은 기념일이 아니라 달력을 채우는 일이다.
    @Test
    void refusesMoreMilestonesThanAnyoneWouldCelebrate() {
        List<Integer> tooMany = IntStream.rangeClosed(1, 21).boxed().toList();

        assertThatThrownBy(() -> schedule(ScheduleRecurrence.NONE, null, tooMany))
                .isInstanceOf(InvalidMilestoneDaysException.class);
    }

    /// 세는 방식 둘은 서로의 칸을 쓰지 않는다. 한 칸에 섞으면 며칠째를 넣을 자리가 없다.
    @Test
    void theTwoWaysOfCountingDoNotShareAColumn() {
        Schedule yearly = schedule(ScheduleRecurrence.YEARLY, 2023, List.of(100));
        Schedule counted = schedule(ScheduleRecurrence.NONE, 2023, List.of(100));

        assertThat(yearly.anniversarySinceYear()).isEqualTo(2023);
        assertThat(yearly.milestoneDays()).isEmpty();
        assertThat(counted.anniversarySinceYear()).isNull();
        assertThat(counted.milestoneDays()).containsExactly(100);
    }

    /// null은 "그대로 두기"다. 기념일 칸을 모르는 옛 앱의 수정이 골라 둔 값을 지우면 안 된다.
    @Test
    void leavesTheFieldsAloneWhenTheUpdateDoesNotMentionThem() {
        Schedule original = schedule(ScheduleRecurrence.YEARLY, 2023, List.of());

        Schedule updated = original.applying(new ScheduleUpdate(
                "결혼 기념일", null, null, null, null, null, null, null, null, false, null, null, null, null, false, null,
                false));

        assertThat(updated.anniversarySinceYear()).isEqualTo(2023);
        assertThat(updated.title()).isEqualTo("결혼 기념일");
    }
}
