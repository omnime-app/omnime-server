package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 한 일정이 <b>보는 사람의 시간대에서</b> 어느 날 어느 회차로 도는지. 서버는 계열을 한 행으로 두고 회차로 펼치지
 * 않는데, "이번 주에 실제로 무엇이 있나"(대상 찾기, 기간 안 회차 목록)에는 회차가 필요하다.
 *
 * <p><b>규칙은 앱과 한 글자도 다르지 않아야 한다</b> — omnime-ios {@code CalendarEvent}의 {@code occurs(on:)},
 * {@code occurrenceStart(on:)}, {@code earliestDay}, {@code lastDay}, {@code daySpan}, {@code startsOccurrence}를 옮겼다.
 * 어긋나면 달력에 보이는 회차와 서버가 말하는 회차가 다르다. 날은 {@code zone}에서 센다 — 앱이 사용자 시간대의
 * 달력({@code Calendar.app})으로 세는 것과 같다.
 *
 * <ul>
 *   <li>일정이 차지하는 마지막 날은 끝의 날이다. 끝이 자정 정각이면 그 전날까지다. 끝이 없거나 시작보다 앞서면 첫날뿐이다.
 *   <li>매일 — 날마다. 매주 — 고른 요일마다(1=월..7=일), 고르지 않았으면 첫날에서 7일 간격.
 *   <li>매월 — 첫날의 날짜. 그 달에 없으면(31일) 그 달의 마지막 날. 매년 — 첫날의 월·일, 날짜는 같은 방식으로 맞춘다.
 *   <li>처음 해를 적은 매년 기념일은 그 해부터 돈다(등록한 해보다 앞설 때만).
 *   <li>반복 종료일보다 뒤인 날에는 없다. 여러 날에 걸친 회차는 회차마다 같은 날 수를 차지한다.
 *   <li>반복하지 않는 며칠째 기념일은 첫날에서 센 회차(100·200일…)마다 그날 하나씩 더 있다.
 * </ul>
 */
public record ScheduleOccurrences(Schedule schedule, ZoneId zone) {

    /** 날을 짚어 볼 폭의 상한. 해마다 도는 계열도 이 안에 한 번은 온다. */
    private static final int MAX_SCANNED_DAYS = 400;

    public ScheduleOccurrences {
        if (schedule == null || zone == null) {
            throw new IllegalArgumentException("occurrences need a schedule and the viewer's zone");
        }
    }

    public static ScheduleOccurrences of(Schedule schedule, ZoneId zone) {
        return new ScheduleOccurrences(schedule, zone);
    }

    /** 그 날에 이 일정이 걸려 있는가(회차가 그 날을 차지하는가). 앱의 {@code occurs(on:)}. */
    public boolean occursOn(LocalDate day) {
        if (schedule.startAt() == null || day.isBefore(earliestDay())) {
            return false;
        }
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            if (!schedule.milestoneDays().isEmpty()) {
                long elapsed = ChronoUnit.DAYS.between(firstDay(), day);
                return !day.isAfter(lastDay()) || schedule.milestoneDays().contains((int) elapsed);
            }
            return !day.isAfter(lastDay());
        }
        if (schedule.recurrenceEndAt() != null && day.isAfter(dayOf(schedule.recurrenceEndAt()))) {
            return false;
        }
        for (int offset = 0; offset <= daySpan(); offset++) {
            if (startsOccurrence(day.minusDays(offset))) {
                return true;
            }
        }
        return false;
    }

    /** 그 날이 속한 회차의 첫날. 반복하지 않으면 일정 자체의 첫날이다. 앱의 {@code occurrenceStart(on:)}. */
    public Optional<LocalDate> occurrenceStartOn(LocalDate day) {
        if (!occursOn(day)) {
            return Optional.empty();
        }
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            return Optional.of(firstDay());
        }
        for (int offset = 0; offset <= daySpan(); offset++) {
            LocalDate candidate = day.minusDays(offset);
            if (startsOccurrence(candidate)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    /**
     * {@code [from, to)}와 겹치는 회차들, 시작 순. 겹침은 기간 조회와 같은 규칙이다 — 회차가 {@code to}보다 먼저
     * 시작하고, {@code from} 이후에 시작하거나 {@code from}보다 늦게 끝나면 겹친다. {@code to}가 비었으면 끝이 열린
     * 기간이다. 날은 {@code from}부터 최대 {@value #MAX_SCANNED_DAYS}일까지만 짚는다.
     */
    public List<ScheduleOccurrence> within(OffsetDateTime from, OffsetDateTime to) {
        List<ScheduleOccurrence> found = new ArrayList<>();
        if (schedule.startAt() == null || from == null || (to != null && !to.isAfter(from))) {
            return found;
        }
        LocalDate scanFrom = dayOf(from).minusDays(daySpan() + 1L);
        LocalDate scanTo = scanFrom.plusDays(MAX_SCANNED_DAYS + daySpan() + 1L);
        if (to != null && dayOf(to).isBefore(scanTo)) {
            scanTo = dayOf(to);
        }
        for (LocalDate day = scanFrom; !day.isAfter(scanTo); day = day.plusDays(1)) {
            if (startsCountedOccurrence(day)) {
                ScheduleOccurrence occurrence = occurrenceStartingOn(day);
                if (overlaps(occurrence, from, to)) {
                    found.add(occurrence);
                }
            }
        }
        return found;
    }

    /** {@code [from, to)}와 겹치는 첫 회차. {@code to}가 비었으면 "그때 이후 다음 회차"다. */
    public Optional<ScheduleOccurrence> firstWithin(OffsetDateTime from, OffsetDateTime to) {
        return within(from, to).stream().findFirst();
    }

    /** {@code [from, to)}에 회차가 하나라도 있는가. */
    public boolean anyWithin(OffsetDateTime from, OffsetDateTime to) {
        return firstWithin(from, to).isPresent();
    }

    /** 회차 하나의 길이. 끝이 없거나 시작보다 앞서면 0이다. */
    public Duration length() {
        OffsetDateTime start = schedule.startAt();
        OffsetDateTime end = schedule.endAt();
        return end == null || start == null || end.isBefore(start) ? Duration.ZERO : Duration.between(start, end);
    }

    /**
     * 그 날 <b>시작하는</b> 회차가 있는가. 반복 계열은 {@link #startsOccurrence}에 반복 종료일을 더하고, 반복하지 않는
     * 일정은 첫날과 며칠째 회차의 날이다.
     */
    private boolean startsCountedOccurrence(LocalDate day) {
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            long elapsed = ChronoUnit.DAYS.between(firstDay(), day);
            return day.equals(firstDay())
                    || (elapsed > 0 && schedule.milestoneDays().contains((int) elapsed));
        }
        if (schedule.recurrenceEndAt() != null && day.isAfter(dayOf(schedule.recurrenceEndAt()))) {
            return false;
        }
        return startsOccurrence(day);
    }

    /**
     * 그 날 시작하는 회차. 시작은 계열 첫 회차와 같은 벽시계 시각이다. 오프셋은 계열의 시작과 맞춘다 — 순간은 같고, 같은
     * 응답의 다른 시각 칸과 같은 모양으로 나간다.
     */
    private ScheduleOccurrence occurrenceStartingOn(LocalDate day) {
        ZonedDateTime first = schedule.startAt().atZoneSameInstant(zone);
        OffsetDateTime start = day.equals(first.toLocalDate())
                ? schedule.startAt()
                : day.atTime(wallClock(first))
                        .atZone(zone)
                        .toOffsetDateTime()
                        .withOffsetSameInstant(schedule.startAt().getOffset());
        return new ScheduleOccurrence(schedule, start, start.plus(length()), day);
    }

    private static LocalTime wallClock(ZonedDateTime first) {
        return first.toLocalTime();
    }

    private boolean overlaps(ScheduleOccurrence occurrence, OffsetDateTime from, OffsetDateTime to) {
        OffsetDateTime start = occurrence.startAt();
        return (to == null || start.isBefore(to))
                && (!start.isBefore(from) || occurrence.endAt().isAfter(from));
    }

    private boolean startsOccurrence(LocalDate day) {
        LocalDate firstDay = firstDay();
        if (day.isBefore(earliestDay())) {
            return false;
        }
        return switch (schedule.recurrence()) {
            case NONE -> day.equals(firstDay);
            case DAILY -> true;
            case WEEKLY -> schedule.recurrenceWeekdays().isEmpty()
                    ? ChronoUnit.DAYS.between(firstDay, day) % 7 == 0
                    : schedule.recurrenceWeekdays().contains(day.getDayOfWeek().getValue());
            case MONTHLY -> day.getDayOfMonth() == dayOfMonthClampedTo(day);
            case YEARLY -> day.getMonth() == firstDay.getMonth() && day.getDayOfMonth() == dayOfMonthClampedTo(day);
        };
    }

    /** 첫날의 날짜를 그 달에 맞춘다. 31일은 30일까지인 달에서 30일이다. */
    private int dayOfMonthClampedTo(LocalDate month) {
        return Math.min(firstDay().getDayOfMonth(), month.lengthOfMonth());
    }

    private LocalDate firstDay() {
        return dayOf(schedule.startAt());
    }

    /**
     * 일정이 차지하는 마지막 날. 끝이 자정 정각이면 그 전날까지로 본다 — 종일 일정은 다음 날 0시에 끝나도록 저장된다.
     */
    private LocalDate lastDay() {
        OffsetDateTime end = schedule.endAt();
        if (end == null || !end.isAfter(schedule.startAt())) {
            return firstDay();
        }
        ZonedDateTime local = end.atZoneSameInstant(zone);
        return local.toLocalTime().equals(LocalTime.MIDNIGHT)
                ? end.minusSeconds(1).atZoneSameInstant(zone).toLocalDate()
                : local.toLocalDate();
    }

    /** 일정이 걸치는 날 수 - 1. 하루짜리면 0이다. */
    private int daySpan() {
        return (int) Math.max(0, ChronoUnit.DAYS.between(firstDay(), lastDay()));
    }

    /**
     * 회차가 있을 수 있는 가장 이른 날. 처음 해를 적은 매년 기념일은 그 해의 같은 월·일이다(등록한 해보다 앞설 때만).
     * 그 해에 없는 날(2월 29일)은 앱의 달력처럼 다음 날로 넘어간다.
     */
    private LocalDate earliestDay() {
        LocalDate firstDay = firstDay();
        Integer sinceYear = schedule.anniversarySinceYear();
        if (schedule.recurrence() != ScheduleRecurrence.YEARLY
                || sinceYear == null
                || sinceYear >= firstDay.getYear()) {
            return firstDay;
        }
        return LocalDate.of(sinceYear, firstDay.getMonth(), 1).plusDays(firstDay.getDayOfMonth() - 1L);
    }

    private LocalDate dayOf(OffsetDateTime moment) {
        return moment.atZoneSameInstant(zone).toLocalDate();
    }
}
