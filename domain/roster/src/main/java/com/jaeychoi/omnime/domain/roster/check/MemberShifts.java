package com.jaeychoi.omnime.domain.roster.check;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;

/**
 * 한 사람의 근무 — 시작 차례로. <b>근무 조건 하나 = 여기 메서드 하나</b>다. 메서드는 어긴 자리를 모두 돌려주고 반드시/되도록은 보지
 * 않는다 — 무엇을 검사할지는 {@link RosterRules}가 근무 규칙을 보고 정한다.
 *
 * <p><b>한 주는 월요일부터 일요일까지</b>다. 같은 모임의 게시된 다른 근무표의 근무({@link WorkedShift#outside})도 함께 들어와 연속·휴식·
 * 한 주·한 달을 근무표 경계 너머로 잇는다. 어김의 칸에는 이번 근무표의 칸만 싣는다 — 다른 근무표의 칸만 든 어김은
 * {@link RosterRules}가 버린다(한 주 최소는 칸이 없어도 어김이다).
 */
final class MemberShifts {

    private final UUID memberId;
    private final List<WorkedShift> shifts;

    MemberShifts(UUID memberId, List<WorkedShift> shifts) {
        this.memberId = memberId;
        this.shifts =
                shifts.stream().sorted(Comparator.comparing(WorkedShift::start)).toList();
    }

    /** 한 주 최대 근무 일수. */
    List<ConditionViolation> weeklyMaxDays(int limit) {
        List<ConditionViolation> found = new ArrayList<>();
        byWeek().forEach((week, inWeek) -> {
            int days = distinctDays(inWeek);
            if (days > limit) {
                found.add(violation(ViolationKind.WEEKLY_MAX_DAYS, inWeek, limit, days));
            }
        });
        return found;
    }

    /**
     * 한 주 최소 근무 일수. 온전한 주만 본다 — 반쪽 주를 세면 근무표 첫 주가 늘 어김이 된다. 이번 기간에 날이 하나라도 들고, 나머지 날이
     * 게시된 다른 근무표({@code coveredElsewhere})로 덮이면 온전한 주다(근무표 경계).
     */
    List<ConditionViolation> weeklyMinDays(int min, LocalDate start, LocalDate end, Set<LocalDate> coveredElsewhere) {
        List<ConditionViolation> found = new ArrayList<>();
        Map<LocalDate, List<WorkedShift>> weeks = byWeek();
        for (LocalDate monday = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                !monday.isAfter(end);
                monday = monday.plusWeeks(1)) {
            boolean whole = monday.datesUntil(monday.plusDays(7))
                    .allMatch(date -> (!date.isBefore(start) && !date.isAfter(end)) || coveredElsewhere.contains(date));
            if (!whole) {
                continue;
            }
            List<WorkedShift> inWeek = weeks.getOrDefault(monday, List.of());
            int days = distinctDays(inWeek);
            if (days < min) {
                found.add(ConditionViolation.withDates(
                        ViolationKind.WEEKLY_MIN_DAYS,
                        List.of(memberId),
                        monday.datesUntil(monday.plusDays(7)).toList(),
                        cells(inWeek),
                        min,
                        days));
            }
        }
        return found;
    }

    /** 최대 연속 근무 일수. */
    List<ConditionViolation> maxConsecutiveDays(int limit) {
        return runsLongerThan(limit, shift -> true, ViolationKind.MAX_CONSECUTIVE_DAYS);
    }

    /**
     * 근무 사이 최소 휴식 시간 — 앞 근무가 끝나고 다음 날 이후의 근무가 시작하기까지. 같은 날 두 근무(하루 한 근무를 끈 경우)는 쪼갠
     * 근무로 보고 묻지 않는다.
     */
    List<ConditionViolation> minRestHours(int hours) {
        List<ConditionViolation> found = new ArrayList<>();
        for (int i = 0; i + 1 < shifts.size(); i++) {
            WorkedShift before = shifts.get(i);
            WorkedShift after = nextOnLaterDay(i);
            if (after == null) {
                continue;
            }
            long gap = Duration.between(before.end(), after.start()).toMinutes();
            if (gap < hours * 60L) {
                found.add(violation(
                        ViolationKind.MIN_REST_HOURS, List.of(before, after), hours, (int) Math.floorDiv(gap, 60)));
            }
        }
        return found;
    }

    /** 한 주 최대 근무 시간(휴게 뺀 시간). */
    List<ConditionViolation> weeklyMaxHours(int hours) {
        List<ConditionViolation> found = new ArrayList<>();
        byWeek().forEach((week, inWeek) -> {
            int minutes = inWeek.stream()
                    .mapToInt(shift -> shift.shift().workedMinutes())
                    .sum();
            if (minutes > hours * 60) {
                found.add(violation(ViolationKind.WEEKLY_MAX_HOURS, inWeek, hours, (minutes + 59) / 60));
            }
        });
        return found;
    }

    /** 최대 연속 야간 일수. */
    List<ConditionViolation> maxConsecutiveNights(int limit) {
        return runsLongerThan(limit, WorkedShift::night, ViolationKind.MAX_CONSECUTIVE_NIGHTS);
    }

    /** 야간을 이틀 이상 이어 한 뒤, 마지막 야간이 끝나고 다음 근무까지 쉬는 시간. */
    List<ConditionViolation> restAfterNights(int hours) {
        List<ConditionViolation> found = new ArrayList<>();
        for (List<WorkedShift> run : runs(WorkedShift::night)) {
            if (distinctDays(run) < 2) {
                continue;
            }
            WorkedShift last = run.getLast();
            shifts.stream()
                    .filter(shift -> shift.start().isAfter(last.start()) && !run.contains(shift))
                    .findFirst()
                    .ifPresent(next -> {
                        long gap = Duration.between(last.end(), next.start()).toMinutes();
                        if (gap < hours * 60L) {
                            List<WorkedShift> involved = new ArrayList<>(run);
                            involved.add(next);
                            found.add(violation(
                                    ViolationKind.REST_AFTER_NIGHTS, involved, hours, (int) Math.floorDiv(gap, 60)));
                        }
                    });
        }
        return found;
    }

    /** 한 달(달력의 달) 최대 야간 일수. */
    List<ConditionViolation> monthlyMaxNights(int limit) {
        List<ConditionViolation> found = new ArrayList<>();
        Map<YearMonth, List<WorkedShift>> months = shifts.stream()
                .filter(WorkedShift::night)
                .collect(Collectors.groupingBy(
                        shift -> YearMonth.from(shift.date()), TreeMap::new, Collectors.toList()));
        months.forEach((month, nights) -> {
            int days = distinctDays(nights);
            if (days > limit) {
                found.add(violation(ViolationKind.MONTHLY_MAX_NIGHTS, nights, limit, days));
            }
        });
        return found;
    }

    /** 야간 → 휴무 → 데이. 야간 다음 날 근무가 없고 그다음 날 데이로 시작하면 어김이다. */
    List<ConditionViolation> noNightOffDay() {
        List<ConditionViolation> found = new ArrayList<>();
        Set<LocalDate> worked = workedDays();
        for (WorkedShift night : shifts) {
            if (!night.night() || worked.contains(night.date().plusDays(1))) {
                continue;
            }
            LocalDate dayAfter = night.date().plusDays(2);
            shifts.stream()
                    .filter(shift -> shift.date().equals(dayAfter) && shift.day())
                    .forEach(day ->
                            found.add(violation(ViolationKind.NO_NIGHT_OFF_DAY, List.of(night, day), null, null)));
        }
        return found;
    }

    /** 하루에 한 근무만. */
    List<ConditionViolation> oneShiftPerDay() {
        List<ConditionViolation> found = new ArrayList<>();
        Map<LocalDate, List<WorkedShift>> days =
                shifts.stream().collect(Collectors.groupingBy(WorkedShift::date, TreeMap::new, Collectors.toList()));
        days.forEach((date, onDay) -> {
            if (onDay.size() > 1) {
                found.add(violation(ViolationKind.ONE_SHIFT_PER_DAY, onDay, 1, onDay.size()));
            }
        });
        return found;
    }

    /** 마감 다음 날 오픈 금지. 어느 근무가 마감·오픈인지는 {@link RosterRules}가 근무 시간대의 시각으로 정해 준다. */
    List<ConditionViolation> noCloseThenOpen(Set<String> closingShiftIds, Set<String> openingShiftIds) {
        List<ConditionViolation> found = new ArrayList<>();
        for (WorkedShift closing : shifts) {
            if (!closingShiftIds.contains(closing.shift().id())) {
                continue;
            }
            LocalDate next = closing.date().plusDays(1);
            shifts.stream()
                    .filter(shift -> shift.date().equals(next)
                            && openingShiftIds.contains(shift.shift().id()))
                    .filter(shift -> !shift.shift().id().equals(closing.shift().id()))
                    .forEach(opening -> found.add(
                            violation(ViolationKind.NO_CLOSE_THEN_OPEN, List.of(closing, opening), null, null)));
        }
        return found;
    }

    /** 할 수 없는 포지션에 든 칸. */
    List<ConditionViolation> positionsNotAllowed(Predicate<String> canDo) {
        return shifts.stream()
                .filter(shift -> !canDo.test(shift.cell().positionId()))
                .map(shift -> violation(ViolationKind.POSITION_NOT_ALLOWED, List.of(shift), null, null))
                .toList();
    }

    Set<LocalDate> workedDays() {
        return shifts.stream().map(WorkedShift::date).collect(Collectors.toSet());
    }

    private WorkedShift nextOnLaterDay(int index) {
        WorkedShift from = shifts.get(index);
        for (int j = index + 1; j < shifts.size(); j++) {
            if (shifts.get(j).date().isAfter(from.date())) {
                return shifts.get(j);
            }
        }
        return null;
    }

    private Map<LocalDate, List<WorkedShift>> byWeek() {
        return shifts.stream()
                .collect(Collectors.groupingBy(
                        shift -> shift.date().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
                        TreeMap::new,
                        Collectors.toList()));
    }

    /** {@code counts}에 드는 근무가 있는 날이 이어지는 묶음들. 묶음마다 그 근무들. */
    private List<List<WorkedShift>> runs(Predicate<WorkedShift> counts) {
        List<List<WorkedShift>> runs = new ArrayList<>();
        List<WorkedShift> current = new ArrayList<>();
        LocalDate lastDay = null;
        for (WorkedShift shift : shifts) {
            if (!counts.test(shift)) {
                continue;
            }
            if (lastDay != null
                    && !shift.date().equals(lastDay)
                    && !shift.date().equals(lastDay.plusDays(1))) {
                runs.add(current);
                current = new ArrayList<>();
            }
            current.add(shift);
            lastDay = shift.date();
        }
        if (!current.isEmpty()) {
            runs.add(current);
        }
        return runs;
    }

    private List<ConditionViolation> runsLongerThan(int limit, Predicate<WorkedShift> counts, ViolationKind kind) {
        return runs(counts).stream()
                .filter(run -> distinctDays(run) > limit)
                .map(run -> violation(kind, run, limit, distinctDays(run)))
                .toList();
    }

    private ConditionViolation violation(
            ViolationKind kind, List<WorkedShift> involved, Integer limit, Integer actual) {
        return ConditionViolation.of(kind, List.of(memberId), cells(involved), limit, actual);
    }

    /** 어김에 실을 칸 — 이번 근무표의 것만. */
    private static List<RosterAssignment> cells(List<WorkedShift> involved) {
        return involved.stream()
                .filter(shift -> !shift.outside())
                .map(WorkedShift::cell)
                .toList();
    }

    private static int distinctDays(List<WorkedShift> involved) {
        return (int) involved.stream().map(WorkedShift::date).distinct().count();
    }
}
