package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.exception.ReadOnlyScheduleException;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;

class SyncImportedSchedulesTest {

    private static final UUID USER = UUID.randomUUID();
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-09-27T14:00:00+09:00");
    private static final ScheduleOrigin ORIGIN =
            new ScheduleOrigin("naver_calendar", "/calendar/booking/", "네이버 예약", "uid-1");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final SyncImportedSchedules sync = new SyncImportedSchedules(schedules);
    private final UpdateSchedule updateSchedule = new UpdateSchedule(schedules, (userId, categoryId) -> {});
    private final DeleteSchedule deleteSchedule = new DeleteSchedule(schedules);

    @Test
    void importedScheduleCarriesItsCalendarAsOriginAndIsReadOnly() {
        Schedule schedule = sync.create(USER, content("OO헤어 강남점"), ORIGIN);

        assertThat(schedule.source()).isEqualTo(ScheduleSource.CALENDAR);
        assertThat(schedule.isReadOnly()).isTrue();
        assertThat(schedule.origin()).isEqualTo(ORIGIN);
        assertThat(schedule.externalCalendar().isPresent()).isFalse();
    }

    @Test
    void creatingTheSameEventTwiceFollowsTheExistingScheduleInsteadOfAddingAnother() {
        Schedule first = sync.create(USER, content("OO헤어"), ORIGIN);

        Schedule second = sync.create(USER, content("OO헤어 강남점"), ORIGIN);

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.title()).isEqualTo("OO헤어 강남점");
    }

    /**
     * 연결을 끊었다(지움 표시) 다시 이으면 같은 예약은 새 일정으로 돌아온다. 지운 일정을 원본과 잇던 이음은 지울 때 사라져 되살릴
     * 길이 없다(배포 B). 지운 일정은 그대로 지운 채 남는다.
     */
    @Test
    void reconnectingImportsTheSameBookingAsANewSchedule() {
        Schedule first = sync.create(USER, content("OO헤어"), ORIGIN);
        sync.deleteAll(USER, "naver_calendar");
        assertThat(schedules.findByIdAndUserId(first.id(), USER)).isEmpty();

        Schedule back = sync.create(USER, content("OO헤어 강남점"), ORIGIN);

        assertThat(back.id()).isNotEqualTo(first.id());
        assertThat(back.title()).isEqualTo("OO헤어 강남점");
        assertThat(schedules.findByIdAndUserId(first.id(), USER)).isEmpty();
        assertThat(schedules.findImported(USER, "naver_calendar", "uid-1"))
                .get()
                .extracting(Schedule::id)
                .isEqualTo(back.id());
    }

    @Test
    void userEditsAndDeletesAreRejected() {
        Schedule schedule = sync.create(USER, content("OO헤어"), ORIGIN);
        ScheduleUpdate retitle = new ScheduleUpdate("다른 제목", null, null, null, null, null, null, null, List.of());

        assertThatThrownBy(() -> updateSchedule.update(USER, schedule.id(), retitle))
                .isInstanceOf(ReadOnlyScheduleException.class);
        assertThatThrownBy(() -> deleteSchedule.delete(USER, schedule.id(), ScheduleDeletedVia.APP))
                .isInstanceOf(ReadOnlyScheduleException.class);
        assertThat(schedules.findByIdAndUserId(schedule.id(), USER))
                .get()
                .extracting(Schedule::title)
                .isEqualTo("OO헤어");
    }

    @Test
    void pairingWithTheDeviceCalendarIsStillAllowed() {
        Schedule schedule = sync.create(USER, content("OO헤어"), ORIGIN);
        ScheduleUpdate pairing = new ScheduleUpdate(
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
                null,
                null,
                null,
                false,
                new ExternalCalendarLink("apple_local", "EK-1"),
                false);

        Schedule paired = updateSchedule.update(USER, schedule.id(), pairing);

        assertThat(paired.externalCalendar()).isEqualTo(new ExternalCalendarLink("apple_local", "EK-1"));
    }

    @Test
    void syncUpdatesAndDeletesOnlyImportedSchedules() {
        Schedule mine = schedules.save(Schedule.create(
                USER, new NewSchedule("내 일정", null, START, START.plusHours(1), false, "UTC", null, null, List.of())));

        sync.update(USER, mine.id(), content("덮으면 안 됨"));
        sync.delete(USER, mine.id());

        assertThat(schedules.findByIdAndUserId(mine.id(), USER))
                .get()
                .extracting(Schedule::title)
                .isEqualTo("내 일정");
    }

    @Test
    void deleteAllRemovesOnlyThatProvidersImports() {
        sync.create(USER, content("예약 1"), ORIGIN);
        sync.create(
                USER, content("예약 2"), new ScheduleOrigin("naver_calendar", "/calendar/booking/", "네이버 예약", "uid-2"));
        Schedule mine = schedules.save(Schedule.create(
                USER, new NewSchedule("내 일정", null, START, START.plusHours(1), false, "UTC", null, null, List.of())));

        int deleted = sync.deleteAll(USER, "naver_calendar");

        assertThat(deleted).isEqualTo(2);
        assertThat(schedules.findByIdAndUserId(mine.id(), USER)).isPresent();
    }

    @Test
    void importedSchedulesAreNeverTargetCandidates() {
        sync.create(USER, content("OO헤어"), ORIGIN);

        assertThat(schedules.findTargetCandidates(USER, new ScheduleTargetQuery(null, null, null, null, START, 20)))
                .isEmpty();
    }

    private static ImportedScheduleContent content(String title) {
        return new ImportedScheduleContent(title, null, START, START.plusHours(1), false, "Asia/Seoul", "강남구");
    }
}
