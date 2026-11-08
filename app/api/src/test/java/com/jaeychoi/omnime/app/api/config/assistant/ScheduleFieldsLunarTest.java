package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarKind;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/** 목록·검색 결과에 음력 일정을 표시한다(2026-11-07) — 제목에는 음력 표시가 없어 "음력 일정 지워 줘"를 찾지 못했다. */
class ScheduleFieldsLunarTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Test
    void aLunarScheduleCarriesItsLunarDay() {
        LocalDate solar = LocalDate.of(2026, 11, 8);
        ScheduleLunar lunar = ScheduleLunar.on(LunarCalendarKind.KOREAN, solar);

        Schedule schedule =
                Schedule.create(UUID.randomUUID(), allDay("할머니 제사", solar).withLunar(lunar));

        assertThat(ScheduleFields.of(schedule, SEOUL).fields())
                .containsEntry("lunar", "음력 " + (lunar.leap() ? "윤" : "") + lunar.month() + "월 " + lunar.day() + "일");
    }

    @Test
    void aSolarScheduleHasNoLunarField() {
        Schedule schedule = Schedule.create(UUID.randomUUID(), allDay("테스트", LocalDate.of(2026, 11, 8)));

        assertThat(ScheduleFields.of(schedule, SEOUL).fields()).doesNotContainKey("lunar");
    }

    private static NewSchedule allDay(String title, LocalDate day) {
        OffsetDateTime start = day.atStartOfDay(SEOUL).toOffsetDateTime();
        return new NewSchedule(
                title,
                null,
                start,
                start.plusDays(1),
                true,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }
}
