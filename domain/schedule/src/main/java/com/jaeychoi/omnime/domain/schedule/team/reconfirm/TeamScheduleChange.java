package com.jaeychoi.omnime.domain.schedule.team.reconfirm;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;

/**
 * 모임 일정을 고치기 앞뒤로 무엇이 바뀌었나 — 다시 묻기를 정하는 재료({@link TeamChangeEffect#decide}). 제목·메모는 묻지 않으므로
 * 칸이 없다. 날은 일정 자신의 시간대에서 센다(계열) · 고친 사람의 시간대에서 센다(회차).
 *
 * @param timeChanged 시작이나 끝의 순간이 바뀌었다
 * @param allDayChanged 종일이 바뀌었다
 * @param startDayChanged 시작하는 날이 바뀌었다
 * @param endDayChanged 끝나는 날(차지하는 마지막 날)이 바뀌었다
 * @param daysChanged 반복 규칙이 바뀌었다 — 주기·요일·반복 끝·처음 해·며칠째
 * @param locationChanged 장소가 바뀌었다
 */
public record TeamScheduleChange(
        boolean timeChanged,
        boolean allDayChanged,
        boolean startDayChanged,
        boolean endDayChanged,
        boolean daysChanged,
        boolean locationChanged) {

    /** 계열(또는 반복하지 않는 일정)을 고쳤다. */
    public static TeamScheduleChange ofSeries(Schedule before, Schedule after) {
        ZoneId zone = after.timezone();
        return new TeamScheduleChange(
                !sameInstant(before.startAt(), after.startAt()) || !sameInstant(before.endAt(), after.endAt()),
                before.allDay() != after.allDay(),
                !Objects.equals(dayOf(before.startAt(), zone), dayOf(after.startAt(), zone)),
                !Objects.equals(
                        lastDay(before.startAt(), before.endAt(), zone), lastDay(after.startAt(), after.endAt(), zone)),
                before.recurrence() != after.recurrence()
                        || !before.recurrenceWeekdays().equals(after.recurrenceWeekdays())
                        || !sameInstant(before.recurrenceEndAt(), after.recurrenceEndAt())
                        || !Objects.equals(before.anniversarySinceYear(), after.anniversarySinceYear())
                        || !before.milestoneDays().equals(after.milestoneDays()),
                !Objects.equals(before.location(), after.location()));
    }

    /**
     * 회차 하나를 고쳤다. 지운 회차를 되살렸으면(앞이 비었다) 날짜·시간이 새로 생긴 것으로 본다. 회차를 지웠으면(뒤가 비었다) 물을
     * 것이 없다.
     */
    public static TeamScheduleChange ofOccurrence(
            Optional<ScheduleOccurrence> before, Optional<ScheduleOccurrence> after, ZoneId zone) {
        if (after.isEmpty()) {
            return none();
        }
        if (before.isEmpty()) {
            return new TeamScheduleChange(true, false, true, true, false, false);
        }
        ScheduleOccurrence was = before.get();
        ScheduleOccurrence now = after.get();
        return new TeamScheduleChange(
                !sameInstant(was.startAt(), now.startAt()) || !sameInstant(was.endAt(), now.endAt()),
                was.allDay() != now.allDay(),
                !Objects.equals(dayOf(was.startAt(), zone), dayOf(now.startAt(), zone)),
                !Objects.equals(lastDay(was.startAt(), was.endAt(), zone), lastDay(now.startAt(), now.endAt(), zone)),
                false,
                !Objects.equals(was.location(), now.location()));
    }

    public static TeamScheduleChange none() {
        return new TeamScheduleChange(false, false, false, false, false, false);
    }

    /** 날짜·시간·종일·반복 중 무엇이든 바뀌었다. */
    public boolean touchesTime() {
        return timeChanged || allDayChanged || startDayChanged || endDayChanged || daysChanged;
    }

    private static boolean sameInstant(OffsetDateTime left, OffsetDateTime right) {
        return left == null ? right == null : right != null && left.isEqual(right);
    }

    private static LocalDate dayOf(OffsetDateTime at, ZoneId zone) {
        return at == null ? null : at.atZoneSameInstant(zone).toLocalDate();
    }

    /** 차지하는 마지막 날. 끝이 자정 정각이면 그 전날까지다. 끝이 없거나 시작보다 앞서면 첫날이다(앱의 규칙과 같다). */
    private static LocalDate lastDay(OffsetDateTime start, OffsetDateTime end, ZoneId zone) {
        if (start == null) {
            return null;
        }
        if (end == null || !end.isAfter(start)) {
            return dayOf(start, zone);
        }
        ZonedDateTime local = end.atZoneSameInstant(zone);
        LocalDate day = local.toLocalDate();
        return local.toLocalTime().equals(LocalTime.MIDNIGHT) ? day.minusDays(1) : day;
    }
}
