package com.jaeychoi.omnime.infrastructure.optimization;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.Constraint;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.LinearArgument;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;
import com.google.ortools.sat.Literal;
import com.jaeychoi.omnime.domain.roster.PublishedNeighbours;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCell;
import com.jaeychoi.omnime.domain.roster.solve.ConflictGroup;
import com.jaeychoi.omnime.domain.roster.solve.SlotDemand;
import com.jaeychoi.omnime.domain.roster.solve.SolveProblem;
import com.jaeychoi.omnime.domain.roster.solve.SolveWeights;
import com.jaeychoi.omnime.domain.roster.solve.SolverMode;

/**
 * 근무표 하나를 CP-SAT 모델로 옮긴다(설계 5절). <b>조건 하나 = {@code MemberShifts}의 검사 하나 = 여기 제약 하나</b>다 — 뜻이 갈리지 않게
 * 같은 것을 같은 범위로 센다: 한 주는 월~일, 한 달은 달력의 달, 같은 모임의 게시된 다른 근무표의 근무(근무표 경계)는 고정된 과거·미래로
 * 들어온다.
 *
 * <p><b>변수는 될 수 있는 칸에만</b> 만든다 — 그 포지션을 할 수 있고, "안 돼요"가 아니고, 그날 그 칸에 필요 인원이 있는 칸. 그래서 "안 돼요"인
 * 날은 어떤 모드에서도 배정되지 않는다(풀어 볼 변수가 없다).
 *
 * <p>모드마다 반드시 지킬 조건을 거는 법이 다르다({@link #enforce}): 최적화·되는지 보기는 그냥 걸고, 설명은 묶음마다 가정 변수로, 어김 최소화는
 * 자리마다 "지켰다" 변수로 걸어 어긴 수를 점수로 센다. 되도록(꺼 둔 반드시 조건·되도록 짝)은 최적화·어김 최소화에서만 점수로 들어간다.
 */
final class RosterModel {

    /** 어김 최소화에서 반드시 조건 하나를 어기거나 한 사람이 모자라는 값 — 되도록 점수 전부보다 크게. */
    static final long VIOLATION_WEIGHT = 1_000;

    /** 되도록으로 켠 근무 조건 하나를 어기는 값. */
    static final long SOFT_CONDITION_WEIGHT = 20;

    /** 되도록 짝 하나를 어기는 값. */
    static final long SOFT_PAIR_WEIGHT = 10;

    /** 쉬는 시간 계산에서 볼 만큼 뒤의 날(최대 168시간 + 근무 길이). */
    private static final int MAX_REST_DAYS = 9;

    final CpModel model = new CpModel();
    private final SolveProblem problem;
    private final SolverMode mode;
    private final SolveWeights weights;
    private final RuleBook rules;
    private final LocalDate windowStart;
    private final LocalDate windowEnd;

    /** 칸 변수 — 될 수 있는 칸만. */
    final Map<CandidateCell, BoolVar> cells = new LinkedHashMap<>();
    /** 묶음마다 가정 변수(설명 모드). */
    final Map<ConflictGroup, BoolVar> assumptions = new LinkedHashMap<>();

    private final Map<UUID, Map<LocalDate, List<ShiftOn>>> timeline = new HashMap<>();
    private final Map<String, Lit> dayCache = new HashMap<>();
    private final LinearExprBuilder objective = LinearExpr.newBuilder();
    private boolean hasObjective;
    private int softTerms;

    RosterModel(SolveProblem problem, SolverMode mode, SolveWeights weights) {
        this.problem = problem;
        this.mode = mode;
        this.weights = weights == null ? new SolveWeights(0, 0, 0, 0) : weights;
        this.rules = problem.rules();
        LocalDate[] window = RosterSheet.neighbourWindow(problem.start(), problem.end());
        this.windowStart = window[0];
        this.windowEnd = window[1];
        build();
    }

    // ---- 쌓기 ----

    private void build() {
        createCells();
        buildTimelines();
        demand();
        fixed();
        conditions();
        pairs();
        if (mode == SolverMode.OPTIMIZE || mode == SolverMode.RELAXED) {
            softObjective();
        }
        if (hasObjective) {
            model.minimize(objective);
        }
    }

    private void createCells() {
        Map<String, Integer> demandBySlot = new HashMap<>();
        problem.demand()
                .forEach(slot -> demandBySlot.merge(
                        slotKey(slot.date(), slot.shiftId(), slot.positionId()), slot.count(), Integer::sum));
        Set<String> fixedSlots = new HashSet<>();
        problem.fixed().forEach(cell -> fixedSlots.add(slotKey(cell.date(), cell.shiftId(), cell.positionId())));
        List<String> positions = rules.hasPositions()
                ? rules.positions().stream().map(position -> position.id()).toList()
                : java.util.Collections.singletonList(null);
        for (RosterMember member : problem.members()) {
            for (LocalDate date : problem.dates()) {
                if (problem.requests().has(member.memberId(), date, RequestKind.UNAVAILABLE)) {
                    continue;
                }
                for (ShiftType shift : rules.shifts()) {
                    for (String position : positions) {
                        String key = slotKey(date, shift.id(), position);
                        boolean wanted = demandBySlot.getOrDefault(key, 0) > 0 || fixedSlots.contains(key);
                        if (!wanted || !member.canDo(position)) {
                            continue;
                        }
                        CandidateCell cell = new CandidateCell(member.memberId(), date, shift.id(), position);
                        cells.put(cell, model.newBoolVar("x"));
                    }
                }
            }
        }
    }

    /** 사람마다 날마다 그날의 근무(이번 근무표의 변수 + 다른 근무표의 고정된 근무). 근무 하나는 포지션과 상관없이 하나다. */
    private void buildTimelines() {
        Map<String, List<BoolVar>> byShift = new LinkedHashMap<>();
        cells.forEach((cell, x) -> byShift.computeIfAbsent(
                        cell.memberId() + "|" + cell.date() + "|" + cell.shiftId(), any -> new ArrayList<>())
                .add(x));
        for (RosterMember member : problem.members()) {
            Map<LocalDate, List<ShiftOn>> days = new HashMap<>();
            timeline.put(member.memberId(), days);
            for (PublishedNeighbours.Shift outside : problem.neighbours().of(member.memberId())) {
                if (outside.date().isBefore(windowStart) || outside.date().isAfter(windowEnd)) {
                    continue;
                }
                days.computeIfAbsent(outside.date(), any -> new ArrayList<>()).add(new ShiftOn(outside.shift(), null));
            }
            for (LocalDate date : problem.dates()) {
                for (ShiftType shift : rules.shifts()) {
                    List<BoolVar> xs = byShift.get(member.memberId() + "|" + date + "|" + shift.id());
                    if (xs == null) {
                        continue;
                    }
                    Literal y;
                    if (xs.size() == 1) {
                        y = xs.getFirst();
                    } else {
                        BoolVar any = model.newBoolVar("y");
                        model.addEquality(LinearExpr.sum(xs.toArray(LinearArgument[]::new)), any);
                        y = any;
                    }
                    days.computeIfAbsent(date, any -> new ArrayList<>()).add(new ShiftOn(shift, y));
                }
            }
        }
    }

    private void demand() {
        Map<String, List<BoolVar>> bySlot = new LinkedHashMap<>();
        cells.forEach((cell, x) -> bySlot.computeIfAbsent(
                        slotKey(cell.date(), cell.shiftId(), cell.positionId()), any -> new ArrayList<>())
                .add(x));
        Map<String, Long> fixedBySlot = new HashMap<>();
        problem.fixed()
                .forEach(cell ->
                        fixedBySlot.merge(slotKey(cell.date(), cell.shiftId(), cell.positionId()), 1L, Long::sum));
        Map<String, SlotDemand> slots = new LinkedHashMap<>();
        problem.demand().forEach(slot -> slots.put(slotKey(slot.date(), slot.shiftId(), slot.positionId()), slot));
        problem.fixed()
                .forEach(cell -> slots.putIfAbsent(
                        slotKey(cell.date(), cell.shiftId(), cell.positionId()),
                        new SlotDemand(cell.date(), cell.shiftId(), cell.positionId(), 0)));
        slots.forEach((key, slot) -> {
            long count = Math.max(slot.count(), fixedBySlot.getOrDefault(key, 0L));
            List<BoolVar> xs = bySlot.getOrDefault(key, List.of());
            LinearExpr sum = LinearExpr.sum(xs.toArray(LinearArgument[]::new));
            if (mode == SolverMode.RELAXED) {
                IntVar shortBy = model.newIntVar(0, count, "short");
                model.addEquality(LinearExpr.newBuilder().add(sum).add(shortBy).build(), count);
                penalize(shortBy, VIOLATION_WEIGHT);
                return;
            }
            enforce(model.addEquality(sum, count), ConflictGroup.demand(slot.shiftId()), true);
        });
    }

    private void fixed() {
        for (CandidateCell cell : problem.fixed()) {
            BoolVar x = cells.get(cell);
            if (x == null) {
                continue;
            }
            Constraint constraint = model.addEquality(x, 1);
            if (mode == SolverMode.EXPLAIN) {
                constraint.onlyEnforceIf(assumption(ConflictGroup.FIXED));
            }
        }
    }

    // ---- 근무 조건 ----

    private void conditions() {
        for (RosterMember member : problem.members()) {
            UUID user = member.memberId();
            weeklyMaxDays(member);
            condition(ConditionType.WEEKLY_MIN_DAYS).ifPresent(c -> weeklyMinDays(user, c));
            condition(ConditionType.MAX_CONSECUTIVE_DAYS)
                    .ifPresent(c -> consecutive(user, c, this::day, ConflictGroup.condition(c.type())));
            condition(ConditionType.MIN_REST_HOURS).ifPresent(c -> minRest(user, c));
            condition(ConditionType.WEEKLY_MAX_HOURS).ifPresent(c -> weeklyMaxHours(user, c));
            condition(ConditionType.MAX_CONSECUTIVE_NIGHTS)
                    .ifPresent(c -> consecutive(user, c, this::night, ConflictGroup.condition(c.type())));
            condition(ConditionType.REST_AFTER_NIGHTS).ifPresent(c -> restAfterNights(user, c));
            condition(ConditionType.MONTHLY_MAX_NIGHTS).ifPresent(c -> monthlyMaxNights(user, c));
            condition(ConditionType.NO_NIGHT_OFF_DAY).ifPresent(c -> noNightOffDay(user, c));
            condition(ConditionType.ONE_SHIFT_PER_DAY).ifPresent(c -> oneShiftPerDay(user, c));
            if (!problem.closingShiftIds().isEmpty()) {
                condition(ConditionType.NO_CLOSE_THEN_OPEN).ifPresent(c -> noCloseThenOpen(user, c));
            }
        }
    }

    /** 켜져 있고 이 모드에서 거는 조건. 값이 있어야 하는 조건은 값이 있을 때만. */
    private Optional<Condition> condition(ConditionType type) {
        return rules.condition(type)
                .filter(condition -> active(condition.hard()))
                .filter(condition -> type.unit() == ConditionType.Unit.NONE || condition.value() != null);
    }

    /** 개인 한 주 최대가 있으면 그것을 반드시로(조건이 꺼져 있거나 되도록이어도) — {@code RosterRules}와 같다. */
    private void weeklyMaxDays(RosterMember member) {
        int limit;
        boolean hard;
        ConflictGroup group;
        if (member.weeklyMaxDays() != null) {
            limit = member.weeklyMaxDays();
            hard = true;
            group = ConflictGroup.MEMBER_WEEKLY_MAX;
        } else {
            Optional<Condition> condition = condition(ConditionType.WEEKLY_MAX_DAYS);
            if (condition.isEmpty()) {
                return;
            }
            limit = condition.get().value();
            hard = condition.get().hard();
            group = ConflictGroup.condition(ConditionType.WEEKLY_MAX_DAYS);
        }
        for (LocalDate monday : mondays()) {
            List<Lit> days = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                days.add(day(member.memberId(), monday.plusDays(i)));
            }
            atMost(days, null, limit, group, hard);
        }
    }

    /** 온전한 주만 — 모든 날이 이번 기간이거나 다른 게시된 근무표가 덮는다. */
    private void weeklyMinDays(UUID user, Condition condition) {
        Set<LocalDate> covered = problem.neighbours().coveredFor(user);
        for (LocalDate monday : mondays()) {
            boolean whole =
                    monday.datesUntil(monday.plusDays(7)).allMatch(date -> inPeriod(date) || covered.contains(date));
            if (!whole) {
                continue;
            }
            List<Lit> days = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                days.add(day(user, monday.plusDays(i)));
            }
            atLeast(days, condition.value(), ConflictGroup.condition(condition.type()), condition.hard());
        }
    }

    /** 이어진 {@code limit + 1}일 창마다 다 일하지 않는다(연속 근무·연속 야간). */
    private void consecutive(UUID user, Condition condition, DayLit lit, ConflictGroup group) {
        int limit = condition.value();
        for (LocalDate from = windowStart; !from.plusDays(limit).isAfter(windowEnd); from = from.plusDays(1)) {
            LocalDate to = from.plusDays(limit);
            if (to.isBefore(problem.start()) || from.isAfter(problem.end())) {
                continue;
            }
            List<Lit> days = new ArrayList<>();
            for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
                days.add(lit.of(user, date));
            }
            atMost(days, null, limit, group, condition.hard());
        }
    }

    /** 앞 근무가 끝나고 다음 날 이후의 근무가 시작하기까지 {@code hours}시간 — 모자라는 근무 쌍을 함께 하지 않는다. */
    private void minRest(UUID user, Condition condition) {
        long minutes = condition.value() * 60L;
        ConflictGroup group = ConflictGroup.condition(condition.type());
        for (LocalDate date = windowStart; !date.isAfter(windowEnd); date = date.plusDays(1)) {
            for (ShiftOn before : on(user, date)) {
                for (int k = 1; k <= 3; k++) {
                    LocalDate later = date.plusDays(k);
                    for (ShiftOn after : on(user, later)) {
                        long gap = Duration.between(
                                        before.type().endOn(date), after.type().startOn(later))
                                .toMinutes();
                        if (gap < minutes) {
                            clause(List.of(before.lit().not(), after.lit().not()), group, condition.hard());
                        }
                    }
                }
            }
        }
    }

    private void weeklyMaxHours(UUID user, Condition condition) {
        for (LocalDate monday : mondays()) {
            List<Lit> shifts = new ArrayList<>();
            List<Long> minutes = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                for (ShiftOn shift : on(user, monday.plusDays(i))) {
                    shifts.add(shift.lit());
                    minutes.add((long) shift.type().workedMinutes());
                }
            }
            atMost(
                    shifts,
                    minutes,
                    condition.value() * 60L,
                    ConflictGroup.condition(condition.type()),
                    condition.hard());
        }
    }

    /**
     * 야간을 이틀 이상 이어 한 뒤 다음 근무까지 쉬는 시간. 어제도 야간이고, 오늘 야간이 묶음의 마지막(내일 야간이 아님)이면, 그 뒤 {@code
     * hours}시간 안에 시작하는 근무를 넣지 않는다.
     */
    private void restAfterNights(UUID user, Condition condition) {
        long minutes = condition.value() * 60L;
        ConflictGroup group = ConflictGroup.condition(condition.type());
        for (LocalDate date = windowStart.plusDays(1); !date.isAfter(windowEnd); date = date.plusDays(1)) {
            Lit nightBefore = night(user, date.minusDays(1));
            Lit nightAfter = night(user, date.plusDays(1));
            for (ShiftOn last : on(user, date)) {
                if (!last.type().night()) {
                    continue;
                }
                for (int k = 0; k <= MAX_REST_DAYS; k++) {
                    LocalDate later = date.plusDays(k);
                    for (ShiftOn next : on(user, later)) {
                        if (next == last || (k == 1 && next.type().night())) {
                            continue;
                        }
                        if (!next.type().startOn(later).isAfter(last.type().startOn(date))) {
                            continue;
                        }
                        long gap = Duration.between(
                                        last.type().endOn(date), next.type().startOn(later))
                                .toMinutes();
                        if (gap < minutes) {
                            clause(
                                    List.of(
                                            nightBefore.not(),
                                            last.lit().not(),
                                            nightAfter,
                                            next.lit().not()),
                                    group,
                                    condition.hard());
                        }
                    }
                }
            }
        }
    }

    private void monthlyMaxNights(UUID user, Condition condition) {
        for (YearMonth month = YearMonth.from(problem.start());
                !month.isAfter(YearMonth.from(problem.end()));
                month = month.plusMonths(1)) {
            List<Lit> nights = new ArrayList<>();
            for (LocalDate date = month.atDay(1); !date.isAfter(month.atEndOfMonth()); date = date.plusDays(1)) {
                nights.add(night(user, date));
            }
            atMost(nights, null, condition.value(), ConflictGroup.condition(condition.type()), condition.hard());
        }
    }

    /** 야간 → 휴무 → 데이 금지: 야간 다음 날 쉬면 그다음 날 데이로 시작하지 않는다. */
    private void noNightOffDay(UUID user, Condition condition) {
        for (LocalDate date = windowStart; !date.plusDays(2).isAfter(windowEnd); date = date.plusDays(1)) {
            clause(
                    List.of(
                            night(user, date).not(),
                            day(user, date.plusDays(1)),
                            dayShift(user, date.plusDays(2)).not()),
                    ConflictGroup.condition(condition.type()),
                    condition.hard());
        }
    }

    private void oneShiftPerDay(UUID user, Condition condition) {
        for (LocalDate date : problem.dates()) {
            List<Lit> shifts = on(user, date).stream().map(ShiftOn::lit).toList();
            if (shifts.size() > 1) {
                atMost(shifts, null, 1, ConflictGroup.condition(condition.type()), condition.hard());
            }
        }
    }

    private void noCloseThenOpen(UUID user, Condition condition) {
        for (LocalDate date = windowStart; date.isBefore(windowEnd); date = date.plusDays(1)) {
            for (ShiftOn closing : on(user, date)) {
                if (!problem.closingShiftIds().contains(closing.type().id())) {
                    continue;
                }
                for (ShiftOn opening : on(user, date.plusDays(1))) {
                    if (problem.openingShiftIds().contains(opening.type().id())
                            && !opening.type().id().equals(closing.type().id())) {
                        clause(
                                List.of(closing.lit().not(), opening.lit().not()),
                                ConflictGroup.condition(condition.type()),
                                condition.hard());
                    }
                }
            }
        }
    }

    // ---- 짝 ----

    /**
     * 함께 근무는 첫째가 그날 그 근무면 둘째도, 따로 근무는 둘이 같은 날 같은 근무에 함께 있지 않다. 둘 다 근무할 멤버일 때만. 짝은 회원 번호로
     * 적혀 있어 근무 멤버 번호로 옮겨 센다({@link Pair#onMembers(java.util.Collection)}). 부딪힌 묶음의 번호는 근무 규칙의 짝 차례 그대로다.
     */
    private void pairs() {
        List<Pair> pairs = rules.pairs();
        for (int index = 0; index < pairs.size(); index++) {
            if (!active(pairs.get(index).hard())) {
                continue;
            }
            Optional<Pair> onMembers = pairs.get(index).onMembers(problem.members());
            if (onMembers.isEmpty()) {
                continue;
            }
            Pair pair = onMembers.get();
            ConflictGroup group = ConflictGroup.pair(index);
            for (LocalDate date : problem.dates()) {
                if (!pair.covers(date)) {
                    continue;
                }
                for (ShiftType shift : rules.shifts()) {
                    Lit first = shiftLit(pair.first(), date, shift.id());
                    Lit second = shiftLit(pair.second(), date, shift.id());
                    if (pair.kind() == PairKind.TOGETHER) {
                        clause(List.of(first.not(), second), group, pair.hard(), SOFT_PAIR_WEIGHT);
                    } else {
                        clause(List.of(first.not(), second.not()), group, pair.hard(), SOFT_PAIR_WEIGHT);
                    }
                }
            }
        }
    }

    // ---- 되도록(점수) ----

    private void softObjective() {
        List<UUID> counted = new ArrayList<>();
        List<LinearExpr> counts = new ArrayList<>();
        List<LinearExpr> weekendCounts = new ArrayList<>();
        boolean carry = rules.condition(ConditionType.CARRY_OVER_COUNTS).isPresent();
        for (RosterMember member : problem.members()) {
            UUID user = member.memberId();
            List<ShiftOn> mine = new ArrayList<>();
            LinearExprBuilder count = LinearExpr.newBuilder();
            LinearExprBuilder weekend = LinearExpr.newBuilder();
            for (LocalDate date : problem.dates()) {
                for (ShiftOn shift : on(user, date)) {
                    if (shift.lit().var() == null) {
                        continue;
                    }
                    mine.add(shift);
                    count.add(shift.lit().var());
                    if (weekendOrHoliday(date)) {
                        weekend.add(shift.lit().var());
                    }
                }
            }
            if (carry) {
                weekend.add(previousWeekends(user));
            }
            requests(member, mine, count);
            if (!mine.isEmpty()) {
                counted.add(user);
                counts.add(count.build());
                weekendCounts.add(weekend.build());
            }
            if (weights.runs() > 0) {
                runs(user);
            }
        }
        long maxShifts = (long) problem.dates().size() * rules.shifts().size() + 400;
        if (weights.counts() > 0 && counted.size() > 1) {
            spread(counts, weights.counts(), maxShifts);
        }
        if (weights.weekends() > 0 && counted.size() > 1) {
            spread(weekendCounts, weights.weekends(), maxShifts);
        }
    }

    /** 휴무 희망한 날의 근무, 원해요인데 그 근무가 아닌 것, 원하는 근무 수와의 차이. */
    private void requests(RosterMember member, List<ShiftOn> mine, LinearExprBuilder count) {
        if (weights.requests() == 0) {
            return;
        }
        MemberRequest request = problem.requests().of(member.memberId()).orElse(null);
        if (request == null) {
            return;
        }
        for (RequestDay day : request.days()) {
            if (!inPeriod(day.date())) {
                continue;
            }
            if (day.kind() == RequestKind.OFF_WISH) {
                Lit worked = day(member.memberId(), day.date());
                if (worked.var() != null) {
                    penalize(worked.var(), weights.requests());
                }
            } else if (day.kind() == RequestKind.SHIFT_WISH) {
                Lit wished = shiftLit(member.memberId(), day.date(), day.shiftId());
                if (wished.var() != null) {
                    penalize(wished.var().not(), weights.requests());
                }
            }
        }
        Integer desired = request.desiredShiftCount();
        if (desired != null && !mine.isEmpty()) {
            long bound = (long) problem.dates().size() * rules.shifts().size() + desired;
            IntVar deviation = model.newIntVar(0, bound, "dev");
            LinearExpr total = count.build();
            model.addGreaterOrEqual(
                    LinearExpr.newBuilder().add(deviation).addTerm(total, -1).build(), -desired);
            model.addGreaterOrEqual(
                    LinearExpr.newBuilder().add(deviation).add(total).build(), desired);
            penalize(deviation, weights.requests());
        }
    }

    /** 가장 많은 사람 − 가장 적은 사람. */
    private void spread(List<LinearExpr> counts, long weight, long bound) {
        IntVar most = model.newIntVar(0, bound, "max");
        IntVar least = model.newIntVar(0, bound, "min");
        model.addMaxEquality(most, counts);
        model.addMinEquality(least, counts);
        penalize(most, weight);
        penalize(least, -weight);
    }

    /** 사흘·나흘 내리 일하는 창마다 점수 — 연속 근무가 짧을수록 좋다. */
    private void runs(UUID user) {
        for (int length : new int[] {3, 4}) {
            long weight = length == 3 ? weights.runs() : 2L * weights.runs();
            for (LocalDate from = problem.start();
                    !from.plusDays(length - 1).isAfter(problem.end());
                    from = from.plusDays(1)) {
                List<Lit> days = new ArrayList<>();
                for (int i = 0; i < length; i++) {
                    days.add(day(user, from.plusDays(i)));
                }
                if (days.stream().allMatch(lit -> lit.var() == null)) {
                    continue;
                }
                BoolVar run = model.newBoolVar("run");
                LinearExprBuilder sum = LinearExpr.newBuilder();
                long constant = 0;
                for (Lit lit : days) {
                    if (lit.var() == null) {
                        constant += lit.value() ? 1 : 0;
                    } else {
                        sum.add(lit.var());
                    }
                }
                sum.addTerm(run, -1);
                model.addLessOrEqual(sum, length - 1 - constant);
                penalize(run, weight);
            }
        }
    }

    /** 근무표 경계: 이번 기간 앞의 게시된 근무표에서 한 주말 근무 — "지난 근무표 반영"이 이어서 고르게 한다. */
    private long previousWeekends(UUID user) {
        return problem.neighbours().of(user).stream()
                .filter(shift -> shift.date().isBefore(problem.start()))
                .filter(shift -> weekend(shift.date()))
                .count();
    }

    // ---- 거는 법 ----

    /** 이 모드에서 이 조건을 거나 — 반드시는 늘, 되도록은 점수를 보는 모드에서만. */
    private boolean active(boolean hard) {
        return hard || mode == SolverMode.OPTIMIZE || mode == SolverMode.RELAXED;
    }

    private void enforce(Constraint constraint, ConflictGroup group, boolean hard) {
        enforce(constraint, group, hard, SOFT_CONDITION_WEIGHT);
    }

    private void enforce(Constraint constraint, ConflictGroup group, boolean hard, long softWeight) {
        if (!hard) {
            BoolVar kept = model.newBoolVar("soft");
            constraint.onlyEnforceIf(kept);
            penalize(kept.not(), softWeight);
            softTerms++;
            return;
        }
        switch (mode) {
            case OPTIMIZE, FEASIBILITY -> {}
            case EXPLAIN -> constraint.onlyEnforceIf(assumption(group));
            case RELAXED -> {
                BoolVar kept = model.newBoolVar("kept");
                constraint.onlyEnforceIf(kept);
                penalize(kept.not(), VIOLATION_WEIGHT);
            }
        }
    }

    private BoolVar assumption(ConflictGroup group) {
        return assumptions.computeIfAbsent(group, any -> model.newBoolVar("assume"));
    }

    private void penalize(LinearArgument term, long weight) {
        objective.addTerm(term, weight);
        hasObjective = true;
    }

    /** 하나라도 참. 이미 참인 상수가 있으면 걸 것이 없고, 변수가 없으면(다른 근무표끼리의 일) 걸지 않는다. */
    private void clause(List<Lit> lits, ConflictGroup group, boolean hard) {
        clause(lits, group, hard, SOFT_CONDITION_WEIGHT);
    }

    private void clause(List<Lit> lits, ConflictGroup group, boolean hard, long softWeight) {
        List<Literal> vars = new ArrayList<>();
        for (Lit lit : lits) {
            if (lit.var() == null) {
                if (lit.value()) {
                    return;
                }
            } else {
                vars.add(lit.var());
            }
        }
        if (vars.isEmpty()) {
            return;
        }
        enforce(model.addBoolOr(vars), group, hard, softWeight);
    }

    /**
     * {@code Σ coef·lit ≤ bound}. 상수(다른 근무표의 근무)가 이미 상한을 넘었으면 이번 근무표의 칸을 하나도 넣지 않는다 — 넣으면 그 칸이 든
     * 어김이 되기 때문이다(이번 칸이 없는 어김은 이번 근무표의 일이 아니다).
     */
    private void atMost(List<Lit> lits, List<Long> coefs, long bound, ConflictGroup group, boolean hard) {
        LinearExprBuilder sum = LinearExpr.newBuilder();
        long constant = 0;
        boolean anyVar = false;
        for (int i = 0; i < lits.size(); i++) {
            Lit lit = lits.get(i);
            long coef = coefs == null ? 1 : coefs.get(i);
            if (lit.var() == null) {
                constant += lit.value() ? coef : 0;
            } else {
                sum.addTerm(lit.var(), coef);
                anyVar = true;
            }
        }
        if (!anyVar) {
            return;
        }
        enforce(model.addLessOrEqual(sum, Math.max(0, bound - constant)), group, hard);
    }

    /** {@code Σ lit ≥ min}. 변수가 없어도 건다 — 한 번도 못 나오는 주도 어김이다(한 주 최소). */
    private void atLeast(List<Lit> lits, long min, ConflictGroup group, boolean hard) {
        LinearExprBuilder sum = LinearExpr.newBuilder();
        long constant = 0;
        for (Lit lit : lits) {
            if (lit.var() == null) {
                constant += lit.value() ? 1 : 0;
            } else {
                sum.add(lit.var());
            }
        }
        if (constant >= min) {
            return;
        }
        enforce(model.addGreaterOrEqual(sum, min - constant), group, hard);
    }

    // ---- 사람·날 ----

    private List<ShiftOn> on(UUID user, LocalDate date) {
        return timeline.getOrDefault(user, Map.of()).getOrDefault(date, List.of());
    }

    /** 그날 근무가 있나. */
    Lit day(UUID user, LocalDate date) {
        return any(user, date, "d", shift -> true);
    }

    /** 그날 야간 근무가 있나. */
    Lit night(UUID user, LocalDate date) {
        return any(user, date, "n", ShiftType::night);
    }

    /** 그날 데이(정오 전에 시작하는 야간 아닌 근무)가 있나 — {@code WorkedShift#day}와 같은 뜻. */
    Lit dayShift(UUID user, LocalDate date) {
        return any(user, date, "s", shift -> !shift.night() && shift.start().getHour() < 12);
    }

    private Lit any(UUID user, LocalDate date, String kind, java.util.function.Predicate<ShiftType> counts) {
        String key = kind + user + date;
        Lit cached = dayCache.get(key);
        if (cached != null) {
            return cached;
        }
        List<Literal> vars = new ArrayList<>();
        boolean constant = false;
        for (ShiftOn shift : on(user, date)) {
            if (!counts.test(shift.type())) {
                continue;
            }
            if (shift.lit().var() == null) {
                constant = true;
            } else {
                vars.add(shift.lit().var());
            }
        }
        Lit lit;
        if (constant) {
            lit = Lit.TRUE;
        } else if (vars.isEmpty()) {
            lit = Lit.FALSE;
        } else if (vars.size() == 1) {
            lit = Lit.of(vars.getFirst());
        } else {
            BoolVar or = model.newBoolVar(kind);
            model.addBoolOr(vars).onlyEnforceIf(or);
            vars.forEach(var -> model.addImplication(var, or));
            lit = Lit.of(or);
        }
        dayCache.put(key, lit);
        return lit;
    }

    private Lit shiftLit(UUID user, LocalDate date, String shiftId) {
        for (ShiftOn shift : on(user, date)) {
            if (shift.lit().var() != null && shift.type().id().equals(shiftId)) {
                return shift.lit();
            }
        }
        return Lit.FALSE;
    }

    private List<LocalDate> mondays() {
        List<LocalDate> mondays = new ArrayList<>();
        for (LocalDate monday = problem.start().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                !monday.isAfter(problem.end());
                monday = monday.plusWeeks(1)) {
            mondays.add(monday);
        }
        return mondays;
    }

    private boolean inPeriod(LocalDate date) {
        return !date.isBefore(problem.start()) && !date.isAfter(problem.end());
    }

    private boolean weekendOrHoliday(LocalDate date) {
        return weekend(date) || problem.holidays().contains(date);
    }

    private static boolean weekend(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private static String slotKey(LocalDate date, String shiftId, String positionId) {
        return date + "/" + shiftId + "/" + Objects.toString(positionId, "");
    }

    int softTerms() {
        return softTerms;
    }

    /** 그날 근무 하나 — 이번 근무표의 변수이거나 다른 근무표의 고정된 근무({@code lit}이 참 상수). */
    record ShiftOn(ShiftType type, Literal var) {

        Lit lit() {
            return var == null ? Lit.TRUE : Lit.of(var);
        }
    }

    @FunctionalInterface
    private interface DayLit {
        Lit of(UUID user, LocalDate date);
    }

    /** 변수이거나 상수인 참/거짓. */
    record Lit(Literal var, boolean value) {

        static final Lit TRUE = new Lit(null, true);
        static final Lit FALSE = new Lit(null, false);

        static Lit of(Literal var) {
            return new Lit(var, false);
        }

        Lit not() {
            return var == null ? new Lit(null, !value) : Lit.of(var.not());
        }
    }
}
