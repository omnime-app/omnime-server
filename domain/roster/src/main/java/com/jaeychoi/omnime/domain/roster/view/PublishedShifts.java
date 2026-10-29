package com.jaeychoi.omnime.domain.roster.view;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 게시된 근무표 하나의 칸으로 세는 것 — 오늘 근무, 내 다음 근무, 내 근무 요약. 지금 근무할 멤버의 칸만 센다(빠진 멤버의 칸은 다음 게시까지
 * 게시 revision에 남아 있다).
 */
record PublishedShifts(Roster roster, List<RosterMember> members, List<RosterAssignment> cells) {

    static PublishedShifts of(RosterSnapshot published) {
        Set<UUID> current =
                published.members().stream().map(RosterMember::userId).collect(Collectors.toSet());
        return new PublishedShifts(
                published.roster(),
                published.members(),
                published.assignments().stream()
                        .filter(cell -> current.contains(cell.userId()))
                        .toList());
    }

    ZoneId zone() {
        return roster.timezone();
    }

    /** 근무하는 곳(근무표의 시간대)의 오늘. */
    LocalDate today(Instant now) {
        return LocalDate.ofInstant(now, zone());
    }

    boolean endedBefore(Instant now) {
        return roster.endDate().isBefore(today(now));
    }

    TodayShifts on(LocalDate date) {
        List<TodayShifts.Shift> shifts = roster.rules().shifts().stream()
                .map(shift -> new TodayShifts.Shift(
                        shift,
                        cells.stream()
                                .filter(cell -> cell.date().equals(date)
                                        && cell.shiftId().equals(shift.id()))
                                .sorted(Comparator.comparing(
                                                (RosterAssignment cell) -> String.valueOf(cell.positionId()))
                                        .thenComparing(RosterAssignment::userId))
                                .toList()))
                .filter(shift -> shift.headcount() > 0)
                .toList();
        return new TodayShifts(date, shifts);
    }

    List<RosterAssignment> of(UUID userId) {
        return cells.stream()
                .filter(cell -> cell.userId().equals(userId))
                .sorted(Comparator.comparing(RosterAssignment::date).thenComparing(this::startOf))
                .toList();
    }

    Optional<NextShift> nextOf(UUID userId, Instant now) {
        return of(userId).stream()
                .map(cell -> {
                    ShiftType shift = roster.rules().shift(cell.shiftId());
                    OffsetDateTime start =
                            shift.startOn(cell.date()).atZone(zone()).toOffsetDateTime();
                    OffsetDateTime end = shift.endOn(cell.date()).atZone(zone()).toOffsetDateTime();
                    return new NextShift(
                            cell, shift, start, end, !start.toInstant().isAfter(now));
                })
                .filter(next -> next.endAt().toInstant().isAfter(now))
                .min(Comparator.comparing((NextShift next) -> next.startAt().toInstant()));
    }

    int workDaysOf(UUID userId) {
        return (int) of(userId).stream().map(RosterAssignment::date).distinct().count();
    }

    int weekendDaysOf(UUID userId) {
        return (int) of(userId).stream()
                .map(RosterAssignment::date)
                .filter(PublishedShifts::weekend)
                .distinct()
                .count();
    }

    MyRosterSummary summaryOf(UUID userId) {
        List<RosterAssignment> mine = of(userId);
        int worked = mine.stream()
                .mapToInt(cell -> roster.rules().shift(cell.shiftId()).workedMinutes())
                .sum();
        int nights = (int) mine.stream()
                .filter(cell -> roster.rules().shift(cell.shiftId()).night())
                .count();
        double average = members.isEmpty()
                ? 0
                : members.stream()
                        .mapToInt(member -> weekendDaysOf(member.userId()))
                        .average()
                        .orElse(0);
        return new MyRosterSummary(
                mine, workDaysOf(userId), worked, weekendDaysOf(userId), Math.round(average * 10) / 10.0, nights);
    }

    private java.time.LocalTime startOf(RosterAssignment cell) {
        return roster.rules().shift(cell.shiftId()).start();
    }

    private static boolean weekend(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }
}
