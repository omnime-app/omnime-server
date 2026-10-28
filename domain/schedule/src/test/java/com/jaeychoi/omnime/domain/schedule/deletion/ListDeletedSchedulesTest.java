package com.jaeychoi.omnime.domain.schedule.deletion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

class ListDeletedSchedulesTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-11-04T10:00:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();

    /** 낱말은 푼 제목과 장소에서 찾는다. 남이 지운 것·동기화가 지운 것은 없다. */
    @Test
    void findsWhatTheOwnerDeletedByAWordInTheTitleOrPlace() {
        Schedule dentist = deleted(OWNER, "치과 검진", null, ScheduleDeletedVia.APP);
        Schedule lunch = deleted(OWNER, "점심", "강남 치과 옆", ScheduleDeletedVia.PROPOSAL);
        deleted(OWNER, "회의", null, ScheduleDeletedVia.APP);
        deleted(OWNER, "치과 예약", null, ScheduleDeletedVia.SYNC);
        deleted(UUID.randomUUID(), "남의 치과", null, ScheduleDeletedVia.APP);

        List<DeletedSchedule> found =
                new ListDeletedSchedules(schedules, Clock.systemUTC()).recent(OWNER, Duration.ofDays(30), " 치과 ", 10);

        assertThat(found).extracting(DeletedSchedule::id).containsExactlyInAnyOrder(dentist.id(), lunch.id());
    }

    /** 기간은 지운 때로 본다. */
    @Test
    void looksOnlyAsFarBackAsAsked() {
        deleted(OWNER, "치과", null, ScheduleDeletedVia.APP);
        Clock aMonthLater = Clock.fixed(Instant.now().plus(Duration.ofDays(31)), ZoneOffset.UTC);

        assertThat(new ListDeletedSchedules(schedules, aMonthLater).recent(OWNER, Duration.ofDays(30), "", 10))
                .isEmpty();
    }

    /** 되살리면 같은 일정이 돌아오고, 남의 것은 없는 일정이다. */
    @Test
    void restoresTheSameScheduleForItsOwnerOnly() {
        Schedule dentist = deleted(OWNER, "치과", null, ScheduleDeletedVia.APP);
        RestoreSchedule restore = new RestoreSchedule(schedules);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> restore.restore(UUID.randomUUID(), dentist.id()))
                .isInstanceOf(ScheduleNotFoundException.class);
        assertThat(restore.restore(OWNER, dentist.id())).isEqualTo(dentist.id());
        assertThat(schedules.findByIdAndUserId(dentist.id(), OWNER)).contains(dentist);
    }

    private Schedule deleted(UUID owner, String title, String location, ScheduleDeletedVia via) {
        Schedule schedule = schedules.save(Schedule.create(
                owner,
                new NewSchedule(
                        title, null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", location, null, List.of())));
        schedules.deleteById(schedule.id(), ScheduleDeletion.by(owner, via));
        return schedule;
    }
}
