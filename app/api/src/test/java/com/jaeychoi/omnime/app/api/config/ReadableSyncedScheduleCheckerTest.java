package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 아이폰 캘린더로 내보낼 수 있는 일정 — 내 것과 함께하는 것. 남의 것이 하나라도 섞이면 묶음 전체를 거절한다. */
class ReadableSyncedScheduleCheckerTest {

    private static final UUID ME = UUID.randomUUID();
    private static final UUID FRIEND = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ReadableSyncedScheduleChecker checker = new ReadableSyncedScheduleChecker(schedules, members);

    private final Schedule mine = schedules.save(Schedule.create(ME, meeting()));
    private final Schedule joined = schedules.save(Schedule.create(FRIEND, meeting()));
    private final Schedule theirs = schedules.save(Schedule.create(FRIEND, meeting()));

    {
        members.join(joined.id(), ME, ScheduleRole.VIEWER);
    }

    @Test
    void acceptsMySchedulesAndTheOnesIJoined() {
        assertThatCode(() -> checker.requireReadable(ME, List.of(mine.id(), joined.id())))
                .doesNotThrowAnyException();
    }

    @Test
    void refusesTheWholeBatchWhenOneIsSomeoneElses() {
        assertThatThrownBy(() -> checker.requireReadable(ME, List.of(mine.id(), theirs.id())))
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    @Test
    void refusesAScheduleIHaveLeft() {
        members.remove(joined.id(), ME);

        assertThatThrownBy(() -> checker.requireReadable(ME, List.of(joined.id())))
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    private static NewSchedule meeting() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
        return new NewSchedule(
                "주간 회의", null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }
}
