package com.jaeychoi.omnime.domain.schedule.overtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 근무표가 근무를 지울 때 — 오늘·앞으로 근무의 연장은 지우고 남긴 사람에게 알린다, 지난날 근무의 연장은 남긴다. */
class DropShiftOvertimesTest {

    /** 근무표 시간대(서울)로 11월 3일 오전 10시. */
    private static final Instant NOW = Instant.parse("2026-11-03T01:00:00Z");

    private static final UUID MEMBER = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryShiftOvertimes overtimes = new InMemoryShiftOvertimes(schedules);
    private final List<DroppedShiftOvertime> dropped = new ArrayList<>();
    private final DropShiftOvertimes drop = new DropShiftOvertimes(
            overtimes,
            new ShiftOvertimeEvents() {
                @Override
                public void asked(ShiftOvertimeAsk ask) {}

                @Override
                public void dropped(DroppedShiftOvertime one) {
                    dropped.add(one);
                }
            },
            Clock.fixed(NOW, ZoneOffset.UTC));

    private Schedule teamShiftOn(String start, String end) {
        return schedules.save(Schedule.create(
                        MEMBER,
                        new NewSchedule(
                                "오픈",
                                null,
                                OffsetDateTime.parse(start),
                                OffsetDateTime.parse(end),
                                false,
                                "Asia/Seoul",
                                null,
                                null,
                                null,
                                List.of(),
                                ScheduleRecurrence.NONE,
                                null))
                .asShiftOf(UUID.randomUUID()));
    }

    @Test
    void dropsTheOvertimeOfTodaysShiftAndTellsWhoLeftIt() {
        Schedule today = teamShiftOn("2026-11-03T07:00+09:00", "2026-11-03T15:00+09:00");
        overtimes.put(today.id(), MEMBER, new ShiftOvertime(100, ShiftOvertime.Side.AFTER, null), NOW);

        assertThat(drop.rosterRemoved(today, TEAM)).isEqualTo(1);

        assertThat(overtimes.size()).isZero();
        assertThat(dropped)
                .containsExactly(
                        new DroppedShiftOvertime(MEMBER, today.id(), TEAM, LocalDate.parse("2026-11-03"), 100));
    }

    /** 근무 날은 근무표 시간대로 읽는다 — UTC로는 전날인 아침 근무도 그날 근무다. */
    @Test
    void readsTheShiftDayInTheShiftsOwnTimezone() {
        Schedule tomorrowEarly = teamShiftOn("2026-11-04T06:00+09:00", "2026-11-04T14:00+09:00");
        overtimes.put(tomorrowEarly.id(), MEMBER, new ShiftOvertime(30, ShiftOvertime.Side.BEFORE, null), NOW);

        drop.rosterRemoved(tomorrowEarly, TEAM);

        assertThat(dropped).singleElement().satisfies(one -> assertThat(one.day())
                .isEqualTo(LocalDate.parse("2026-11-04")));
    }

    @Test
    void keepsTheOvertimeOfAPastDaysShift() {
        Schedule yesterday = teamShiftOn("2026-11-02T07:00+09:00", "2026-11-02T15:00+09:00");
        overtimes.put(yesterday.id(), MEMBER, new ShiftOvertime(120, ShiftOvertime.Side.AFTER, null), NOW);

        assertThat(drop.rosterRemoved(yesterday, TEAM)).isZero();

        assertThat(overtimes.size()).isEqualTo(1);
        assertThat(dropped).isEmpty();
    }

    @Test
    void sendsNothingWhenTheShiftHadNoOvertime() {
        Schedule today = teamShiftOn("2026-11-03T15:00+09:00", "2026-11-03T23:00+09:00");

        assertThat(drop.rosterRemoved(today, TEAM)).isZero();
        assertThat(dropped).isEmpty();
    }
}
