package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleSummaryResponse;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 목록 항목이 미리 알림을 담는다는 계약.
 *
 * <p>앱은 알림을 <b>기기에</b> 예약한다. 그러려면 목록을 훑으면서 각 일정이 언제 울려야 하는지를
 * 알아야 하는데, 이 필드가 상세에만 있으면 수십 건을 하나씩 다시 물어야 하고 그러면 예약 자체가
 * 현실적이지 않다. 무게를 줄이려고 목록에서 필드를 덜어낼 때 이것까지 함께 빠지기 쉬워서 못박는다.
 */
class ScheduleSummaryResponseTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-10T15:00:00+09:00");

    @Test
    void carriesTheRemindersSoTheAppCanScheduleThemOnTheDevice() {
        ScheduleSummaryResponse summary = ScheduleSummaryResponse.from(scheduleWithReminders(List.of(10, 60)));

        assertThat(summary.reminderMinutesBeforeList()).containsExactly(10, 60);
    }

    /** 알림이 없는 일정은 빈 목록이다. {@code null}로 내려보내면 앱이 "모른다"와 구별하지 못한다. */
    @Test
    void sendsAnEmptyListRatherThanNullWhenNoReminderIsSet() {
        ScheduleSummaryResponse summary = ScheduleSummaryResponse.from(scheduleWithReminders(List.of()));

        assertThat(summary.reminderMinutesBeforeList()).isEmpty();
    }

    private static Schedule scheduleWithReminders(List<Integer> minutesBefore) {
        return Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "팀 회의",
                        null,
                        START_AT,
                        START_AT.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        minutesBefore,
                        ScheduleRecurrence.NONE,
                        null));
    }
}
