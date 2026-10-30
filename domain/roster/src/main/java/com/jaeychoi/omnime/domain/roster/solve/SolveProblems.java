package com.jaeychoi.omnime.domain.roster.solve;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.PublishedNeighbours;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.check.RosterRules;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;
import com.jaeychoi.omnime.domain.roster.check.Slot;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 근무표({@link RosterSheet} — 규칙 검사가 보는 것 그대로)에서 풀이기에 넘길 문제를 만든다.
 *
 * <ul>
 *   <li>필요 인원은 {@code RosterRules}가 세는 수 그대로이고, 모임을 떠나 "탈퇴한 멤버"로 남은 줄의 지난 칸만큼 뺀다 — 그 칸은 고르기·채우기가
 *       지우지 않고 필요 인원에 든다.
 *   <li>"부족한 칸은 비워 두고 만들기"(화면 4-1 ②)는 이번 계산에서만 그 칸의 필요 인원을 "안 돼요"가 아니고 그 포지션을 할 수 있는 사람
 *       수로 낮춘다.
 *   <li>고정 칸은 지금 근무할 멤버의 것, 그 포지션을 할 수 있고 "안 돼요"가 아닌 것만 — 풀이기에 그 밖의 칸은 변수가 없다.
 * </ul>
 */
public final class SolveProblems {

    private SolveProblems() {}

    /** 기간 전체를 푼다 — 지난날이 없는 근무표(게시 전). */
    public static SolveProblem of(RosterSheet sheet, List<CandidateCell> fixed, boolean allowShortCells) {
        return of(sheet, fixed, allowShortCells, sheet.start());
    }

    /**
     * {@code from}부터 기간 끝까지를 푼다. 그 앞의 날(게시된 근무표의 지난날)은 바꾸지 않는 과거다 — 다듬기의 그날 칸을 근무표 경계처럼 고정된
     * 근무로 넘겨 연속·휴식·한 주·한 달 조건이 이어서 세고, 그날의 필요 인원·부족·어김은 풀지 않는다(바꿀 수 없는 날을 고치려 들지 않는다).
     *
     * @param from 바꿀 수 있는 첫날({@code Roster#firstChangeableDay}). 첫날보다 앞서면 첫날, 마지막 날 다음 날보다 뒤면 그날로 본다
     */
    public static SolveProblem of(
            RosterSheet sheet, List<CandidateCell> fixed, boolean allowShortCells, LocalDate from) {
        LocalDate start = from.isBefore(sheet.start())
                ? sheet.start()
                : from.isAfter(sheet.end().plusDays(1)) ? sheet.end().plusDays(1) : from;
        RosterRules rules = new RosterRules(sheet);
        Map<UUID, RosterMember> working = new HashMap<>();
        sheet.members().forEach(member -> working.put(member.userId(), member));
        Map<String, Integer> leftCells = new HashMap<>();
        for (RosterAssignment cell : sheet.assignments()) {
            if (!working.containsKey(cell.userId())) {
                leftCells.merge(key(cell.date(), cell.shiftId(), cell.positionId()), 1, Integer::sum);
            }
        }
        List<CandidateCell> kept = fixed.stream()
                .filter(cell -> working.containsKey(cell.userId()))
                .filter(cell -> working.get(cell.userId()).canDo(cell.positionId()))
                .filter(cell -> !sheet.requests().has(cell.userId(), cell.date(), RequestKind.UNAVAILABLE))
                .filter(cell -> !cell.date().isBefore(start) && !cell.date().isAfter(sheet.end()))
                .distinct()
                .toList();
        List<SlotDemand> demand = new ArrayList<>();
        for (LocalDate date : start.datesUntil(sheet.end().plusDays(1)).toList()) {
            for (Slot slot : rules.slots()) {
                int count = rules.required(date, slot)
                        - leftCells.getOrDefault(key(date, slot.shiftId(), slot.positionId()), 0);
                if (allowShortCells) {
                    count = Math.min(count, available(sheet, date, slot.positionId()));
                }
                if (count > 0) {
                    demand.add(new SlotDemand(date, slot.shiftId(), slot.positionId(), count));
                }
            }
        }
        return new SolveProblem(
                start,
                sheet.end(),
                sheet.rules(),
                sheet.members(),
                demand,
                sheet.holidays(),
                withPast(sheet, start),
                sheet.requests(),
                kept,
                rules.openingShiftIds(),
                rules.closingShiftIds());
    }

    /**
     * 다듬기의 지난날 칸 — 바꾸지 않는 과거. 계산이 낸 대안에 그대로 붙여 대안의 숫자·미리 보기가 근무표 전체를 센다. 지금 근무할 멤버의
     * 것만(떠난 멤버의 칸은 다듬기에 그대로 남는다).
     */
    public static List<CandidateCell> pastCells(RosterSheet sheet, LocalDate from) {
        Set<UUID> working =
                new HashSet<>(sheet.members().stream().map(RosterMember::userId).toList());
        return sheet.assignments().stream()
                .filter(cell -> working.contains(cell.userId()) && cell.date().isBefore(from))
                .map(CandidateCell::of)
                .toList();
    }

    /** 근무표 경계에 지난날 칸을 고정된 근무로 더한다 — 지난날은 그 사람이 이 근무표로 덮인 날이기도 하다(한 주 최소가 온전한 주로 센다). */
    private static PublishedNeighbours withPast(RosterSheet sheet, LocalDate start) {
        if (!start.isAfter(sheet.start())) {
            return sheet.neighbours();
        }
        Map<String, ShiftType> shifts = new HashMap<>();
        sheet.rules().shifts().forEach(shift -> shifts.put(shift.id(), shift));
        List<PublishedNeighbours.Shift> all = new ArrayList<>(sheet.neighbours().shifts());
        for (CandidateCell cell : pastCells(sheet, start)) {
            ShiftType shift = shifts.get(cell.shiftId());
            if (shift != null) {
                all.add(new PublishedNeighbours.Shift(null, cell.userId(), cell.date(), shift));
            }
        }
        Map<UUID, Set<LocalDate>> covered = new HashMap<>();
        sheet.neighbours().covered().forEach((user, dates) -> covered.put(user, new HashSet<>(dates)));
        List<LocalDate> past = sheet.start().datesUntil(start).toList();
        sheet.members().forEach(member -> covered.computeIfAbsent(member.userId(), any -> new HashSet<>())
                .addAll(past));
        return new PublishedNeighbours(all, covered);
    }

    /** 그날 "안 돼요"가 아니고 그 포지션을 할 수 있는 근무할 멤버 수 — 사전 점검 ②와 같은 산수. */
    static int available(RosterSheet sheet, LocalDate date, String positionId) {
        return (int) sheet.members().stream()
                .filter(member -> member.canDo(positionId))
                .filter(member -> !sheet.requests().has(member.userId(), date, RequestKind.UNAVAILABLE))
                .count();
    }

    /**
     * 조건 하나만 바꾼 근무 규칙(WHAT_IF, 화면 4-1 ③ "하나를 풀면"). 값이 비면 그 조건을 끈다. 반드시 지킬 조건으로 켜져 있는 것만 풀 수 있다.
     *
     * @throws InvalidRosterException 반드시 지킬 조건으로 켜져 있지 않다({@code ROSTER_INVALID_RELAX})
     * @throws com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException 값이 그 조건의 범위 밖이다
     */
    public static RuleBook relaxed(RuleBook rules, ConditionType type, Integer value) {
        if (type == null || !rules.isHard(type)) {
            throw new InvalidRosterException(Reason.INVALID_RELAX, "only a hard condition can be relaxed");
        }
        List<Condition> conditions = new ArrayList<>();
        for (Condition condition : rules.conditions()) {
            if (condition.type() != type) {
                conditions.add(condition);
            } else if (value != null && type.unit() != ConditionType.Unit.NONE) {
                conditions.add(new Condition(type, value, true));
            }
        }
        return RuleBook.of(
                rules.positions(),
                rules.shifts(),
                rules.demand(),
                rules.holidayMode(),
                conditions,
                rules.pairs(),
                rules.swap());
    }

    /** 칸들이 같은 근무표인지(차례 무시). */
    static boolean same(List<CandidateCell> a, List<CandidateCell> b) {
        return a.size() == b.size() && new HashSet<>(a).equals(new HashSet<>(b));
    }

    /** 칸들의 지문 — 빈 칸만 채우기가 계산한 뒤 다듬기가 바뀌었는지 가른다. */
    public static String fingerprint(List<RosterAssignment> cells) {
        StringBuilder text = new StringBuilder();
        cells.stream()
                .sorted(java.util.Comparator.comparing(RosterAssignment::date)
                        .thenComparing(RosterAssignment::userId)
                        .thenComparing(RosterAssignment::shiftId))
                .forEach(cell -> text.append(cell.userId())
                        .append(cell.date())
                        .append(cell.shiftId())
                        .append(Objects.toString(cell.positionId(), ""))
                        .append(cell.origin())
                        .append(cell.waived())
                        .append(cell.forced())
                        .append('\n'));
        return SolveProblem.sha256(text.toString());
    }

    static Set<String> keysOf(List<CandidateCell> cells) {
        Set<String> keys = new HashSet<>();
        cells.forEach(cell -> keys.add(key(cell.date(), cell.shiftId(), cell.positionId()) + "/" + cell.userId()));
        return keys;
    }

    private static String key(LocalDate date, String shiftId, String positionId) {
        return date + "/" + shiftId + "/" + Objects.toString(positionId, "");
    }
}
