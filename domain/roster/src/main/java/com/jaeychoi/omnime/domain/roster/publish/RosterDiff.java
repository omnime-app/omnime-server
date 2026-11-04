package com.jaeychoi.omnime.domain.roster.publish;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 게시된 revision과 다음 revision의 차이 — "무엇이 바뀌었나"는 두 revision의 차이다(설계 2절). 칸은 사람 × 날 × 근무로 맞댄다
 * ({@link CellKey}). 같은 칸에 포지션만 다르면 바뀐 칸이고(일정 이름을 고친다), 사람·날·근무가 달라지면 빠진 칸과 새 칸이다(일정을 지우고
 * 새로 만든다).
 */
record RosterDiff(
        List<LinkedCell> previous,
        List<RosterAssignment> next,
        List<RosterAssignment> added,
        List<LinkedCell> removed,
        List<Changed> changed,
        List<LinkedCell> unchanged) {

    /** 같은 칸의 앞뒤 — 포지션이 바뀌었다. */
    record Changed(LinkedCell before, RosterAssignment after) {}

    static RosterDiff between(List<LinkedCell> previous, List<RosterAssignment> next) {
        Map<CellKey, LinkedCell> before = previous.stream()
                .collect(Collectors.toMap(
                        linked -> linked.cell().key(), Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Map<CellKey, RosterAssignment> after = next.stream()
                .collect(Collectors.toMap(RosterAssignment::key, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        List<RosterAssignment> added = new ArrayList<>();
        List<Changed> changed = new ArrayList<>();
        List<LinkedCell> unchanged = new ArrayList<>();
        after.forEach((key, cell) -> {
            LinkedCell old = before.get(key);
            if (old == null) {
                added.add(cell);
            } else if (!Objects.equals(old.cell().positionId(), cell.positionId())) {
                changed.add(new Changed(old, cell));
            } else {
                unchanged.add(old);
            }
        });
        List<LinkedCell> removed = before.entrySet().stream()
                .filter(entry -> !after.containsKey(entry.getKey()))
                .map(Map.Entry::getValue)
                .toList();
        return new RosterDiff(previous, next, added, removed, changed, unchanged);
    }

    /** 앞 revision에 칸이 있던 사람. */
    Set<UUID> previousMembers() {
        return previous.stream().map(linked -> linked.cell().memberId()).collect(Collectors.toSet());
    }

    /** 다음 revision에서 이 사람의 근무 날 수. */
    int workDaysOf(UUID memberId) {
        return (int) next.stream()
                .filter(cell -> cell.memberId().equals(memberId))
                .map(RosterAssignment::date)
                .distinct()
                .count();
    }

    /** 사람마다 바뀐 날들, 날짜 차례. 칸이 하나라도 다른 날만 든다. */
    Map<UUID, List<ShiftDayChange>> dayChanges(RuleBook rules) {
        Map<MemberDay, Boolean> touched = new LinkedHashMap<>();
        added.forEach(cell -> touched.put(new MemberDay(cell.memberId(), cell.date()), true));
        removed.forEach(linked -> touched.put(
                new MemberDay(linked.cell().memberId(), linked.cell().date()), true));
        changed.forEach(pair ->
                touched.put(new MemberDay(pair.after().memberId(), pair.after().date()), true));
        Map<UUID, TreeMap<LocalDate, ShiftDayChange>> byMember = new LinkedHashMap<>();
        for (MemberDay day : touched.keySet()) {
            List<RosterAssignment> was = previous.stream()
                    .map(LinkedCell::cell)
                    .filter(cell -> cell.memberId().equals(day.memberId())
                            && cell.date().equals(day.date()))
                    .toList();
            List<RosterAssignment> is = next.stream()
                    .filter(cell -> cell.memberId().equals(day.memberId())
                            && cell.date().equals(day.date()))
                    .toList();
            boolean sameShifts = shiftIds(was).equals(shiftIds(is));
            byMember.computeIfAbsent(day.memberId(), any -> new TreeMap<>())
                    .put(
                            day.date(),
                            new ShiftDayChange(
                                    day.date(), labels(rules, was, sameShifts), labels(rules, is, sameShifts)));
        }
        Map<UUID, List<ShiftDayChange>> result = new LinkedHashMap<>();
        byMember.forEach((member, days) -> result.put(member, List.copyOf(days.values())));
        return result;
    }

    private static Set<String> shiftIds(List<RosterAssignment> cells) {
        return cells.stream().map(RosterAssignment::shiftId).collect(Collectors.toSet());
    }

    /** 근무 이름, 시작 시각 차례. 근무가 같은데 포지션만 바뀐 날이면 포지션을 붙인다. */
    private static List<String> labels(RuleBook rules, List<RosterAssignment> cells, boolean withPosition) {
        return cells.stream()
                .sorted(Comparator.comparing((RosterAssignment cell) ->
                                rules.shift(cell.shiftId()).start())
                        .thenComparing(RosterAssignment::shiftId))
                .map(cell -> {
                    ShiftType shift = rules.shift(cell.shiftId());
                    if (!withPosition) {
                        return shift.name();
                    }
                    return rules.position(cell.positionId())
                            .map(Position::name)
                            .map(position -> shift.name() + ShiftEntry.TITLE_SEPARATOR + position)
                            .orElse(shift.name());
                })
                .toList();
    }
}
