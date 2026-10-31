package com.jaeychoi.omnime.domain.schedule.overtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 누가 연장을 남길 수 있나 — 개인 근무는 그 일정 주인만, 모임 근무는 그 근무에 배정된 멤버(= 근무 일정의 주인) 본인만, 그 밖의 일정은
 * 막는다. 읽기는 남긴 사람 자신의 것만이다.
 */
class RecordShiftOvertimeTest {

    private static final UUID ME = UUID.randomUUID();
    private static final UUID LEADER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final ShiftOvertime TWO_HOURS = new ShiftOvertime(120, ShiftOvertime.Side.AFTER, "재고 정리");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryShiftOvertimes overtimes = new InMemoryShiftOvertimes(schedules);
    private final RecordShiftOvertime record = new RecordShiftOvertime(
            schedules, overtimes, Clock.fixed(Instant.parse("2026-11-03T08:00:00Z"), ZoneOffset.UTC));

    private Schedule plain(UUID owner) {
        return Schedule.create(
                owner,
                new NewSchedule(
                        "근무",
                        null,
                        OffsetDateTime.parse("2026-11-03T07:00+09:00"),
                        OffsetDateTime.parse("2026-11-03T15:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null));
    }

    private Schedule personalShift(UUID owner) {
        Schedule schedule = plain(owner);
        return schedules.save(schedule.withPersonalShift(
                PersonalShift.copyOf(UUID.randomUUID(), "D", "데이", null), schedule.startAt(), schedule.endAt()));
    }

    /** 근무표가 만든 근무 — 배정 한 칸 = 그 멤버 한 사람만의 모임 일정 하나, 주인은 배정된 멤버다. */
    private Schedule teamShiftOf(UUID member) {
        return schedules.save(plain(member).asShiftOf(UUID.randomUUID()));
    }

    @Test
    void theOwnerRecordsOvertimeOnTheirPersonalShift() {
        Schedule shift = personalShift(ME);

        record.record(ME, shift.id(), TWO_HOURS);

        assertThat(record.mine(ME, shift.id())).contains(TWO_HOURS);
        assertThat(overtimes.mineOf(ME, List.of(shift.id()))).containsEntry(shift.id(), TWO_HOURS);
    }

    @Test
    void recordingAgainReplacesTheOneOvertimeAndClearRemovesIt() {
        Schedule shift = personalShift(ME);
        record.record(ME, shift.id(), TWO_HOURS);
        ShiftOvertime early = new ShiftOvertime(30, ShiftOvertime.Side.BEFORE, null);

        record.record(ME, shift.id(), early);
        assertThat(record.mine(ME, shift.id())).contains(early);
        assertThat(overtimes.size()).isEqualTo(1);

        record.clear(ME, shift.id());
        assertThat(record.mine(ME, shift.id())).isEmpty();
        record.clear(ME, shift.id());
    }

    @Test
    void nobodyElseRecordsOnSomeonesPersonalShift() {
        Schedule shift = personalShift(ME);

        assertThatThrownBy(() -> record.record(OTHER, shift.id(), TWO_HOURS))
                .isInstanceOf(ScheduleNotFoundException.class);
        assertThatThrownBy(() -> record.clear(OTHER, shift.id())).isInstanceOf(ScheduleNotFoundException.class);
        assertThat(overtimes.size()).isZero();
    }

    @Test
    void theAssignedMemberRecordsOvertimeOnTheirTeamShift() {
        Schedule shift = teamShiftOf(ME);

        record.record(ME, shift.id(), TWO_HOURS);

        assertThat(record.mine(ME, shift.id())).contains(TWO_HOURS);
    }

    @Test
    void theLeaderAndOtherMembersCannotRecordOnSomeonesTeamShift() {
        Schedule shift = teamShiftOf(ME);

        assertThatThrownBy(() -> record.record(LEADER, shift.id(), TWO_HOURS))
                .isInstanceOf(ScheduleNotFoundException.class);
        assertThatThrownBy(() -> record.record(OTHER, shift.id(), TWO_HOURS))
                .isInstanceOf(ScheduleNotFoundException.class);
        assertThat(overtimes.size()).isZero();
    }

    @Test
    void someoneElsesOvertimeIsNeverRead() {
        Schedule shift = teamShiftOf(ME);
        record.record(ME, shift.id(), TWO_HOURS);
        // 표에 줄이 있어도(예: 주인이 바뀌기 전에 남긴 것) 남긴 사람이 지금 주인이 아니면 실리지 않는다.
        overtimes.put(shift.id(), LEADER, new ShiftOvertime(60, ShiftOvertime.Side.AFTER, null), Instant.now());

        assertThat(overtimes.mineOf(LEADER, List.of(shift.id()))).isEmpty();
        assertThat(overtimes.mineOf(ME, List.of(shift.id()))).containsEntry(shift.id(), TWO_HOURS);
    }

    @Test
    void aScheduleThatIsNotAShiftRefusesOvertime() {
        Schedule dentist = schedules.save(plain(ME));

        assertThatThrownBy(() -> record.record(ME, dentist.id(), TWO_HOURS)).isInstanceOf(NotAShiftException.class);
        assertThat(overtimes.size()).isZero();
    }

    @Test
    void aDeletedShiftRefusesOvertimeAndHidesTheOneItHad() {
        Schedule shift = personalShift(ME);
        record.record(ME, shift.id(), TWO_HOURS);

        schedules.deleteById(shift.id(), ScheduleDeletion.by(ME, ScheduleDeletedVia.APP));

        assertThat(overtimes.mineOf(ME, List.of(shift.id()))).isEmpty();
        assertThatThrownBy(() -> record.record(ME, shift.id(), TWO_HOURS))
                .isInstanceOf(ScheduleNotFoundException.class);
    }
}
