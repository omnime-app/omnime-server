package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.Objects;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;

/**
 * 함께 보는 값. 카테고리·알림은 사람마다 따로라 여기 없고, 기기 캘린더와의 짝({@code externalCalendar})도 그 기기의
 * 것이라 없다.
 */
final class SharedContent {

    private SharedContent() {}

    /** 시각은 순간으로 견준다 — 같은 순간을 다른 오프셋으로 보내도 바뀐 것이 아니다. */
    static boolean same(Schedule a, Schedule b) {
        return Objects.equals(a.title(), b.title())
                && Objects.equals(a.description(), b.description())
                && sameInstant(a.startAt(), b.startAt())
                && sameInstant(a.endAt(), b.endAt())
                && a.allDay() == b.allDay()
                && Objects.equals(a.timezone(), b.timezone())
                && Objects.equals(a.location(), b.location())
                && Objects.equals(a.color(), b.color())
                && a.recurrence() == b.recurrence()
                && sameInstant(a.recurrenceEndAt(), b.recurrenceEndAt())
                && Objects.equals(a.recurrenceWeekdays(), b.recurrenceWeekdays())
                && Objects.equals(a.anniversarySinceYear(), b.anniversarySinceYear())
                && Objects.equals(a.milestoneDays(), b.milestoneDays())
                && Objects.equals(a.lunar(), b.lunar());
    }

    private static boolean sameInstant(java.time.OffsetDateTime a, java.time.OffsetDateTime b) {
        return a == null ? b == null : b != null && a.toInstant().equals(b.toInstant());
    }

    /** 사람마다 따로인 칸(카테고리·알림)과 그 기기의 캘린더 짝을 뺀 수정. */
    static ScheduleUpdate sharedPartOf(ScheduleUpdate update) {
        return new ScheduleUpdate(
                update.title(),
                update.description(),
                update.startAt(),
                update.endAt(),
                update.allDay(),
                update.timezone(),
                update.location(),
                update.color(),
                null,
                false,
                null,
                update.recurrence(),
                update.recurrenceWeekdays(),
                update.anniversarySinceYear(),
                update.milestoneDays(),
                update.recurrenceEndAt(),
                update.clearRecurrenceEndAt(),
                null,
                false,
                null,
                update.lunar());
    }
}
