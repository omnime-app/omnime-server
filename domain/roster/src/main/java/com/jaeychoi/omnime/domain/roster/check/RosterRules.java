package com.jaeychoi.omnime.domain.roster.check;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.PublishedNeighbours;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 근무표의 정해진 규칙 — 풀이기 없이 코드로 답하는 셋.
 *
 * <ol>
 *   <li>{@link #check()} — 다듬기 경고: 부족한 칸과 반드시 지킬 조건의 어김.
 *   <li>{@link #candidates} — 부족 경고 시트의 사람 분류(바로 추가·맞바꾸기·조건 무시하고 추가·추가할 수 없음).
 *   <li>{@link #precheck()} — 사전 점검의 산수(화면 4-1 ①).
 *   <li>{@link #evaluateChange} — 근무 바꾸기의 "바꾼 뒤 모양": 게시된 칸에 바꿈을 얹고 바뀐 사람들만 다시 센다.
 * </ol>
 *
 * <p><b>반드시 지킬 조건만 경고한다.</b> 되도록(고르게·짝의 되도록)은 점수라 풀이기와 합계 숫자가 다룬다. 신청 상한 둘(휴무 희망·
 * 안 돼요)은 신청을 받을 때 막는 것이라 여기서는 보지 않는다.
 *
 * <p><b>신청</b>: "안 돼요"는 반드시다 — 칸 후보에서는 넣을 수 없음(물어볼 수 있음)이고 칠하기가 막는다(경고가 될 칸이 생기지
 * 않는다 — 채우는 길은 물어보기 수락뿐이고 수락하면 그날의 "안 돼요"가 빠진다). 휴무 희망·원해요는 되도록이다 — 경고하지 않고 합계의 신청 반영으로 보이며, 휴무 희망을 낸 사람은 칸 후보에서 "조건 무시하고
 * 추가"({@link ViolationKind#OFF_WISH})다.
 *
 * <p>개인 한 주 최대는 그 멤버에게 정한 값이 있으면 그것을 반드시로 본다(조건이 꺼져 있거나 되도록이어도).
 */
public final class RosterRules {

    private final RosterSheet sheet;
    private final SubmittedRequests requests;
    private final RuleBook rules;
    private final DemandTable demand;
    private final Map<UUID, RosterMember> members = new LinkedHashMap<>();
    private final MemberAccounts accounts;
    /** 반드시 지킬 짝(사람은 근무 멤버 번호). 둘 중 하나라도 근무할 멤버가 아니면 빠진다(묻지 않는다). */
    private final List<Pair> hardPairs;

    private final Set<String> openingShiftIds;
    private final Set<String> closingShiftIds;

    public RosterRules(RosterSheet sheet) {
        this.sheet = sheet;
        this.requests = sheet.requests();
        this.rules = sheet.rules();
        this.demand = new DemandTable(rules, sheet.dayDemands(), sheet.holidays());
        sheet.members().forEach(member -> members.put(member.memberId(), member));
        this.accounts = MemberAccounts.of(sheet.members());
        this.hardPairs = Pair.among(rules.pairs(), sheet.members()).stream()
                .filter(Pair::hard)
                .toList();
        List<ShiftType> dayShifts =
                rules.shifts().stream().filter(shift -> !shift.night()).toList();
        Set<String> opening = edgeShifts(dayShifts, true);
        Set<String> closing = edgeShifts(dayShifts, false);
        boolean meaningful = dayShifts.size() > 1 && !opening.equals(closing);
        this.openingShiftIds = meaningful ? opening : Set.of();
        this.closingShiftIds = meaningful ? closing : Set.of();
    }

    /** 근무할 멤버의 근무 멤버 번호 ↔ 회원 번호 — 결과의 사람을 응답에 회원 번호로 싣는다. */
    public MemberAccounts accounts() {
        return accounts;
    }

    // ---- 풀이기와 나누는 뜻 ----

    /** 필요 인원의 칸들 — 근무 시간대 차례, 그 안에서 포지션 차례. 풀이기가 같은 칸으로 모델을 만든다. */
    public List<Slot> slots() {
        return demand.slots();
    }

    /** 그날 그 칸의 필요 인원(특정 날 인원·공휴일을 따른다) — 부족 경고와 풀이기가 같은 수를 쓴다. */
    public int required(LocalDate date, Slot slot) {
        return demand.required(date, slot);
    }

    /** 오픈 근무 — 마감 다음 날 오픈 금지가 보는 것. 의미가 없으면(야간 아닌 근무가 하나뿐 등) 비어 있다. */
    public Set<String> openingShiftIds() {
        return openingShiftIds;
    }

    /** 마감 근무. */
    public Set<String> closingShiftIds() {
        return closingShiftIds;
    }

    // ---- 1. 경고 ----

    public RosterCheck check() {
        List<RosterAssignment> cells = sheet.assignments();
        return new RosterCheck(shortages(cells), violations(cells), tallies(cells), accounts);
    }

    private List<Shortage> shortages(List<RosterAssignment> cells) {
        Map<String, Integer> assigned = new LinkedHashMap<>();
        for (RosterAssignment cell : cells) {
            assigned.merge(slotKey(cell.date(), cell.shiftId(), cell.positionId()), 1, Integer::sum);
        }
        List<Shortage> found = new ArrayList<>();
        for (LocalDate date : period()) {
            for (Slot slot : demand.slots()) {
                int required = demand.required(date, slot);
                int have = assigned.getOrDefault(slotKey(date, slot.shiftId(), slot.positionId()), 0);
                if (have < required) {
                    found.add(new Shortage(date, slot.shiftId(), slot.positionId(), required, have));
                }
            }
        }
        return found;
    }

    /** 모든 근무할 멤버의 어김, 첫 날 차례. */
    List<ConditionViolation> violations(List<RosterAssignment> cells) {
        Map<UUID, List<RosterAssignment>> byMember = byMember(cells);
        List<ConditionViolation> found = new ArrayList<>();
        for (RosterMember member : members.values()) {
            found.addAll(memberViolations(member, byMember.getOrDefault(member.memberId(), List.of())));
        }
        for (Pair pair : hardPairs()) {
            found.addAll(pairViolations(pair, byMember));
        }
        found.sort(Comparator.comparing(ConditionViolation::firstDate).thenComparing(ConditionViolation::kind));
        return found;
    }

    /** 이 사람이 든 어김만 — 그 사람 혼자의 조건과 그 사람이 든 짝. */
    List<ConditionViolation> violationsOf(UUID memberId, List<RosterAssignment> cells) {
        RosterMember member = members.get(memberId);
        Map<UUID, List<RosterAssignment>> byMember = byMember(cells);
        List<ConditionViolation> found =
                new ArrayList<>(memberViolations(member, byMember.getOrDefault(memberId, List.of())));
        for (Pair pair : hardPairs()) {
            if (pair.involves(memberId)) {
                found.addAll(pairViolations(pair, byMember));
            }
        }
        return found;
    }

    private List<ConditionViolation> memberViolations(RosterMember member, List<RosterAssignment> cells) {
        List<WorkedShift> worked = new ArrayList<>();
        cells.forEach(cell -> worked.add(new WorkedShift(cell, rules.shift(cell.shiftId()))));
        worked.addAll(outsideOf(member.memberId()));
        MemberShifts shifts = new MemberShifts(member.memberId(), worked);
        List<ConditionViolation> found = conditionViolations(member, shifts);
        // 다른 근무표의 칸만 든 어김은 이 근무표의 일이 아니다. 한 주 최소는 칸이 없어도(한 번도 안 나와도) 어김이다.
        found.removeIf(violation -> violation.cells().isEmpty() && violation.kind() != ViolationKind.WEEKLY_MIN_DAYS);
        return found;
    }

    /** 같은 모임의 게시된 다른 근무표에서 이 사람이 한 근무(근무표 경계). 그 근무표의 근무 시간대로 언제인지 안다. */
    private List<WorkedShift> outsideOf(UUID memberId) {
        return sheet.neighbours().of(memberId).stream()
                .map(shift -> new WorkedShift(
                        new RosterAssignment(
                                memberId, shift.date(), shift.shift().id(), null, AssignmentOrigin.SOLVER, false),
                        shift.shift(),
                        true))
                .toList();
    }

    /** 다른 근무표에서 이 주(월~일)에 근무한 날 수. */
    private int daysElsewhere(UUID memberId, LocalDate monday) {
        return (int) sheet.neighbours().of(memberId).stream()
                .map(PublishedNeighbours.Shift::date)
                .filter(date -> !date.isBefore(monday) && date.isBefore(monday.plusDays(7)))
                .distinct()
                .count();
    }

    /** 다른 근무표에서 이 달에 한 야간 날 수. */
    private int nightsElsewhere(UUID memberId, YearMonth month) {
        return (int) sheet.neighbours().of(memberId).stream()
                .filter(shift ->
                        shift.shift().night() && YearMonth.from(shift.date()).equals(month))
                .map(PublishedNeighbours.Shift::date)
                .distinct()
                .count();
    }

    private List<ConditionViolation> conditionViolations(RosterMember member, MemberShifts shifts) {
        List<ConditionViolation> found = new ArrayList<>();
        Integer weeklyMax = member.weeklyMaxDays() != null
                ? member.weeklyMaxDays()
                : boxed(rules.hardValue(ConditionType.WEEKLY_MAX_DAYS));
        if (weeklyMax != null) {
            found.addAll(shifts.weeklyMaxDays(weeklyMax));
        }
        rules.hardValue(ConditionType.WEEKLY_MIN_DAYS)
                .ifPresent(min -> found.addAll(shifts.weeklyMinDays(
                        min, sheet.start(), sheet.end(), sheet.neighbours().coveredFor(member.memberId()))));
        rules.hardValue(ConditionType.MAX_CONSECUTIVE_DAYS)
                .ifPresent(limit -> found.addAll(shifts.maxConsecutiveDays(limit)));
        rules.hardValue(ConditionType.MIN_REST_HOURS).ifPresent(hours -> found.addAll(shifts.minRestHours(hours)));
        rules.hardValue(ConditionType.WEEKLY_MAX_HOURS).ifPresent(hours -> found.addAll(shifts.weeklyMaxHours(hours)));
        rules.hardValue(ConditionType.MAX_CONSECUTIVE_NIGHTS)
                .ifPresent(limit -> found.addAll(shifts.maxConsecutiveNights(limit)));
        rules.hardValue(ConditionType.REST_AFTER_NIGHTS)
                .ifPresent(hours -> found.addAll(shifts.restAfterNights(hours)));
        rules.hardValue(ConditionType.MONTHLY_MAX_NIGHTS)
                .ifPresent(limit -> found.addAll(shifts.monthlyMaxNights(limit)));
        if (rules.isHard(ConditionType.NO_NIGHT_OFF_DAY)) {
            found.addAll(shifts.noNightOffDay());
        }
        if (rules.isHard(ConditionType.ONE_SHIFT_PER_DAY)) {
            found.addAll(shifts.oneShiftPerDay());
        }
        if (rules.isHard(ConditionType.NO_CLOSE_THEN_OPEN) && !closingShiftIds.isEmpty()) {
            found.addAll(shifts.noCloseThenOpen(closingShiftIds, openingShiftIds));
        }
        if (rules.hasPositions()) {
            found.addAll(shifts.positionsNotAllowed(member::canDo));
        }
        return found;
    }

    /**
     * 짝 하나. 함께 근무는 첫째가 근무한 칸마다 둘째가 같은 날 같은 근무에 있는지, 따로 근무는 둘이 같은 날 같은 근무에 함께 있는지
     * 본다. 둘 중 하나라도 근무할 멤버가 아니면 묻지 않는다. 짝은 근무 멤버 번호로 옮긴 것이다({@link #hardPairs}).
     */
    private List<ConditionViolation> pairViolations(Pair pair, Map<UUID, List<RosterAssignment>> byMember) {
        if (!members.containsKey(pair.first()) || !members.containsKey(pair.second())) {
            return List.of();
        }
        List<RosterAssignment> second = byMember.getOrDefault(pair.second(), List.of());
        List<ConditionViolation> found = new ArrayList<>();
        for (RosterAssignment cell : byMember.getOrDefault(pair.first(), List.of())) {
            if (!pair.covers(cell.date())) {
                continue;
            }
            List<RosterAssignment> together = second.stream()
                    .filter(other ->
                            other.date().equals(cell.date()) && other.shiftId().equals(cell.shiftId()))
                    .toList();
            List<UUID> both = List.of(pair.first(), pair.second());
            if (pair.kind() == PairKind.TOGETHER && together.isEmpty()) {
                found.add(ConditionViolation.of(ViolationKind.PAIR_TOGETHER, both, List.of(cell), null, null));
            }
            if (pair.kind() == PairKind.APART && !together.isEmpty()) {
                List<RosterAssignment> involved = new ArrayList<>(together);
                involved.addFirst(cell);
                found.add(ConditionViolation.of(ViolationKind.PAIR_APART, both, involved, null, null));
            }
        }
        return found;
    }

    private List<Pair> hardPairs() {
        return hardPairs;
    }

    private List<MemberTally> tallies(List<RosterAssignment> cells) {
        Map<UUID, List<RosterAssignment>> byMember = byMember(cells);
        return members.values().stream()
                .map(member -> tally(member.memberId(), byMember.getOrDefault(member.memberId(), List.of())))
                .toList();
    }

    /** 한 사람의 합계 — 내 근무 요약의 신청 반영이 쓴다. */
    public MemberTally tallyOf(UUID memberId) {
        return tally(memberId, byMember(sheet.assignments()).getOrDefault(memberId, List.of()));
    }

    private MemberTally tally(UUID memberId, List<RosterAssignment> cells) {
        int minutes = 0;
        int weekend = 0;
        int night = 0;
        int holiday = 0;
        for (RosterAssignment cell : cells) {
            ShiftType shift = rules.shift(cell.shiftId());
            minutes += shift.workedMinutes();
            DayOfWeek day = cell.date().getDayOfWeek();
            weekend += day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY ? 1 : 0;
            night += shift.night() ? 1 : 0;
            holiday += sheet.holidays().contains(cell.date()) ? 1 : 0;
        }
        int days = (int) cells.stream().map(RosterAssignment::date).distinct().count();
        MemberRequest request = requests.of(memberId).orElse(MemberRequest.empty(memberId));
        int total = request.count(RequestKind.OFF_WISH) + request.count(RequestKind.SHIFT_WISH);
        List<UnmetRequest> unmet = unmetOf(request, cells);
        return new MemberTally(
                memberId, cells.size(), days, minutes, weekend, night, holiday, total - unmet.size(), total, unmet);
    }

    /**
     * 들어주지 못한 휴무 희망(그날 근무가 있다)과 원해요(그날 그 근무가 없다), 날짜 차례. 그날의 사정으로 같은 신청을 낸 근무할 멤버 수와 필요
     * 인원을 함께 센다 — 다른 사람이 누구인지는 싣지 않는다.
     */
    private List<UnmetRequest> unmetOf(MemberRequest request, List<RosterAssignment> cells) {
        List<UUID> working = List.copyOf(members.keySet());
        List<UnmetRequest> unmet = new ArrayList<>();
        request.days().stream().sorted(Comparator.comparing(RequestDay::date)).forEach(day -> {
            List<RosterAssignment> onDate = cells.stream()
                    .filter(cell -> cell.date().equals(day.date()))
                    .sorted(Comparator.comparing((RosterAssignment cell) ->
                            rules.shift(cell.shiftId()).start()))
                    .toList();
            if (day.kind() == RequestKind.OFF_WISH && !onDate.isEmpty()) {
                RosterAssignment worked = onDate.getFirst();
                unmet.add(new UnmetRequest(
                        day.date(),
                        RequestKind.OFF_WISH,
                        worked.shiftId(),
                        worked.positionId(),
                        requests.countOn(day.date(), RequestKind.OFF_WISH, null, working),
                        demand.required(day.date(), worked.shiftId(), worked.positionId())));
            }
            if (day.kind() == RequestKind.SHIFT_WISH
                    && onDate.stream().noneMatch(cell -> cell.shiftId().equals(day.shiftId()))) {
                int required = demand.slots().stream()
                        .filter(slot -> slot.shiftId().equals(day.shiftId()))
                        .mapToInt(slot -> demand.required(day.date(), slot))
                        .sum();
                unmet.add(new UnmetRequest(
                        day.date(),
                        RequestKind.SHIFT_WISH,
                        day.shiftId(),
                        null,
                        requests.countOn(day.date(), RequestKind.SHIFT_WISH, day.shiftId(), working),
                        required));
            }
        });
        return unmet;
    }

    // ---- 2. 칸 후보 ----

    /**
     * 칸 하나에 넣을 수 있는 사람을 넷으로 가른다. 가르는 기준은 "넣으면 그 사람에게 <b>새로</b> 생기는 어김"이다 — 이미 있던 어김은
     * 이 칸 때문이 아니다.
     *
     * @throws InvalidRosterException 기간 밖의 날이다
     */
    public CellCandidates candidates(LocalDate date, String shiftId, String positionId) {
        if (date.isBefore(sheet.start()) || date.isAfter(sheet.end())) {
            throw new InvalidRosterException(Reason.DATE_OUTSIDE_PERIOD, "date is outside the roster period");
        }
        if (shiftId == null
                || rules.shifts().stream().noneMatch(shift -> shift.id().equals(shiftId))) {
            throw new InvalidRosterException(Reason.UNKNOWN_SHIFT, "unknown shift");
        }
        boolean positionOk = rules.hasPositions()
                ? positionId != null && rules.position(positionId).isPresent()
                : positionId == null;
        if (!positionOk) {
            throw new InvalidRosterException(Reason.UNKNOWN_POSITION, "unknown position");
        }
        List<RosterAssignment> cells = sheet.assignments();
        int assigned = (int) cells.stream()
                .filter(cell -> sameSlot(cell, date, shiftId, positionId))
                .count();
        Map<UUID, Long> shiftCounts =
                cells.stream().collect(Collectors.groupingBy(RosterAssignment::memberId, Collectors.counting()));

        List<Candidate> found = new ArrayList<>();
        for (RosterMember member : members.values()) {
            boolean inShift = cells.stream()
                    .anyMatch(cell -> cell.memberId().equals(member.memberId())
                            && cell.date().equals(date)
                            && cell.shiftId().equals(shiftId));
            if (inShift) {
                continue;
            }
            int count = shiftCounts.getOrDefault(member.memberId(), 0L).intValue();
            found.add(classify(
                    member, count, cells, RosterAssignment.manual(member.memberId(), date, shiftId, positionId)));
        }
        found.sort(Comparator.comparing(Candidate::kind).thenComparingInt(Candidate::shifts));
        return new CellCandidates(
                date, shiftId, positionId, demand.required(date, shiftId, positionId), assigned, found, accounts);
    }

    private Candidate classify(RosterMember member, int count, List<RosterAssignment> cells, RosterAssignment target) {
        if (!member.canDo(target.positionId())) {
            return new Candidate(
                    member.memberId(),
                    CandidateKind.CANNOT,
                    count,
                    List.of(),
                    null,
                    ViolationKind.POSITION_NOT_ALLOWED,
                    false);
        }
        if (requests.has(member.memberId(), target.date(), RequestKind.UNAVAILABLE)) {
            // 정말 못 나오는 날이라 넣지 않는다 — 대신 그 사람에게 물어볼 수 있다(화면 5절).
            // 임시 멤버는 물어볼 사람이 없다 — 모임장이 대신 입력한 "안 돼요"다.
            return new Candidate(
                    member.memberId(),
                    CandidateKind.CANNOT,
                    count,
                    List.of(),
                    null,
                    ViolationKind.UNAVAILABLE,
                    !member.guest());
        }
        Set<ConditionViolation.Key> before = keys(violationsOf(member.memberId(), cells));
        List<ViolationKind> breaks = new ArrayList<>(newKinds(member.memberId(), with(cells, target), before));
        boolean worksThatDay = cells.stream()
                .anyMatch(cell ->
                        cell.memberId().equals(member.memberId()) && cell.date().equals(target.date()));
        if (!worksThatDay && requests.has(member.memberId(), target.date(), RequestKind.OFF_WISH)) {
            breaks.add(ViolationKind.OFF_WISH);
            breaks.sort(Comparator.naturalOrder());
        }
        if (breaks.isEmpty()) {
            return new Candidate(member.memberId(), CandidateKind.CAN_ADD, count, List.of(), null);
        }
        for (RosterAssignment current : cells) {
            if (!current.memberId().equals(member.memberId()) || !current.date().equals(target.date())) {
                continue;
            }
            List<RosterAssignment> moved = with(without(cells, current), target);
            if (!newKinds(member.memberId(), moved, before).isEmpty()) {
                continue;
            }
            SwapMove swap = swapIfFillable(member.memberId(), current, moved);
            if (swap != null) {
                return new Candidate(member.memberId(), CandidateKind.SWAP, count, List.of(), swap);
            }
        }
        return new Candidate(member.memberId(), CandidateKind.IGNORE_CONDITIONS, count, breaks, null);
    }

    /** 옮겨서 빈 칸이 모자라게 되면 바로 채울 사람이 있을 때만 맞바꾸기가 된다. 모자라지 않으면 채울 사람 없이 된다. */
    private SwapMove swapIfFillable(UUID mover, RosterAssignment freed, List<RosterAssignment> moved) {
        int required = demand.required(freed.date(), freed.shiftId(), freed.positionId());
        long left = moved.stream()
                .filter(cell -> sameSlot(cell, freed.date(), freed.shiftId(), freed.positionId()))
                .count();
        if (left >= required) {
            return new SwapMove(freed.shiftId(), freed.positionId(), List.of());
        }
        List<UUID> fillers = new ArrayList<>();
        for (RosterMember other : members.values()) {
            if (other.memberId().equals(mover) || !other.canDo(freed.positionId())) {
                continue;
            }
            boolean busy = moved.stream()
                    .anyMatch(cell -> cell.memberId().equals(other.memberId())
                            && cell.date().equals(freed.date()));
            if (busy) {
                continue;
            }
            RosterAssignment fill =
                    RosterAssignment.manual(other.memberId(), freed.date(), freed.shiftId(), freed.positionId());
            Set<ConditionViolation.Key> before = keys(violationsOf(other.memberId(), moved));
            if (newKinds(other.memberId(), with(moved, fill), before).isEmpty()) {
                fillers.add(other.memberId());
            }
        }
        return fillers.isEmpty() ? null : new SwapMove(freed.shiftId(), freed.positionId(), fillers);
    }

    private List<ViolationKind> newKinds(
            UUID memberId, List<RosterAssignment> cells, Set<ConditionViolation.Key> before) {
        return violationsOf(memberId, cells).stream()
                .filter(violation -> !before.contains(violation.key()))
                .map(ConditionViolation::kind)
                .distinct()
                .sorted()
                .toList();
    }

    // ---- 근무 바꾸기 ----

    /**
     * 바꾼 뒤 모양(근무 바꾸기 서버 설계 3절) — {@code published}(게시된 칸)에 {@code change}를 얹은 모양으로 <b>바뀐 사람들만</b> 반드시 지킬
     * 조건을 다시 센다. 근무표 경계(같은 모임의 게시된 앞뒤 근무표)와 짝을 다듬기 경고와 같은 함수로 센다. 할 수 없는 포지션에 든 칸도 어김이다.
     * 바꾸기 전에도 있던 어김은 이 바꿈 때문이 아니라 빼고, 새로 생기는 것만 돌려준다 — 첫 날 차례.
     *
     * <p>근무할 멤버(떠나지 않은)가 아닌 사람의 칸은 세지 않는다 — 바꾸기는 지금 근무할 멤버끼리만 하므로 부르는 쪽이 먼저 막는다.
     */
    public List<ConditionViolation> evaluateChange(List<RosterAssignment> published, CellChange change) {
        List<RosterAssignment> after = change.applyTo(published);
        Set<ConditionViolation.Key> seen = new HashSet<>();
        List<ConditionViolation> found = new ArrayList<>();
        for (UUID memberId : change.members()) {
            if (!members.containsKey(memberId)) {
                continue;
            }
            Set<ConditionViolation.Key> before = keys(violationsOf(memberId, published));
            for (ConditionViolation violation : violationsOf(memberId, after)) {
                if (!before.contains(violation.key()) && seen.add(violation.key())) {
                    found.add(violation);
                }
            }
        }
        found.sort(Comparator.comparing(ConditionViolation::firstDate).thenComparing(ConditionViolation::kind));
        return found;
    }

    /**
     * 회원으로 전환한 뒤 새로 생기는 어김(임시 멤버 서버 3) — 이 규칙(전환한 뒤: 대상 회원의 게시된 앞뒤 근무표를 이어 센다)으로 센 이 사람의
     * 어김 중 {@code before}(임시 멤버일 때: 이웃이 없다)에 없던 것. 칸은 같고 이웃만 늘어난다. 허용된(waived) 칸이 든 어김은 빼지 않고
     * 그대로 싣는다 — 세는 쪽이 고른다. 첫 날 차례.
     */
    public List<ConditionViolation> addedSince(RosterRules before, UUID memberId) {
        if (!members.containsKey(memberId)) {
            return List.of();
        }
        Set<ConditionViolation.Key> was = before.members.containsKey(memberId)
                ? keys(before.violationsOf(memberId, before.sheet.assignments()))
                : Set.of();
        List<ConditionViolation> found = new ArrayList<>(violationsOf(memberId, sheet.assignments()).stream()
                .filter(violation -> !was.contains(violation.key()))
                .toList());
        found.sort(Comparator.comparing(ConditionViolation::firstDate).thenComparing(ConditionViolation::kind));
        return found;
    }

    /**
     * {@code cells}에서 이 사람의 그날 근무 — 이 근무표의 근무 날 수, 그날이 든 연속 근무 일수, 그 주 근무 날 수. 연속과 주는 같은 모임의
     * 게시된 앞뒤 근무표의 근무도 센다(근무표 경계).
     */
    public ShiftLoad loadOf(List<RosterAssignment> cells, UUID memberId, LocalDate date) {
        Set<LocalDate> here = cells.stream()
                .filter(cell -> cell.memberId().equals(memberId))
                .map(RosterAssignment::date)
                .collect(Collectors.toSet());
        Set<LocalDate> worked = new HashSet<>(here);
        sheet.neighbours().of(memberId).forEach(shift -> worked.add(shift.date()));
        int consecutive = 0;
        if (worked.contains(date)) {
            LocalDate first = date;
            while (worked.contains(first.minusDays(1))) {
                first = first.minusDays(1);
            }
            LocalDate last = date;
            while (worked.contains(last.plusDays(1))) {
                last = last.plusDays(1);
            }
            consecutive = (int) java.time.temporal.ChronoUnit.DAYS.between(first, last) + 1;
        }
        LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        int week = (int) worked.stream()
                .filter(day -> !day.isBefore(monday) && day.isBefore(monday.plusDays(7)))
                .count();
        return new ShiftLoad(here.size(), consecutive, week);
    }

    /** 그날 그 사람이 "안 돼요"를 냈나 — 근무 바꾸기의 후보와 요청이 본다. */
    public boolean unavailable(UUID memberId, LocalDate date) {
        return requests.has(memberId, date, RequestKind.UNAVAILABLE);
    }

    // ---- 3. 사전 점검 ----

    public RosterPrecheck precheck() {
        int perDay = rules.isHard(ConditionType.ONE_SHIFT_PER_DAY)
                ? 1
                : rules.shifts().size();
        List<RosterPrecheck.WeekLoad> weeks = new ArrayList<>();
        for (List<LocalDate> week : weeks()) {
            int required = week.stream().mapToInt(demand::requiredOn).sum();
            int capacity = members.values().stream()
                    .filter(this::canWorkSomewhere)
                    .mapToInt(member -> weekCapacityOf(member, week) * perDay)
                    .sum();
            weeks.add(new RosterPrecheck.WeekLoad(
                    week.getFirst().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
                    week.getFirst(),
                    week.getLast(),
                    required,
                    capacity));
        }
        List<RosterPrecheck.PositionLoad> positions = rules.positions().stream()
                .map(position -> positionLoad(position.id(), perDay))
                .toList();
        return new RosterPrecheck(weeks, positions, nightLoads(), dayShortages());
    }

    /**
     * 신청 때문에 생긴 부족(화면 4-1 ②) — 날마다 칸마다 필요 인원과 "안 돼요"가 아니고 그 포지션을 할 수 있는 근무할 멤버 수. 칸 하나씩만
     * 본다(필요조건) — 하루 한 근무 때문에 여러 칸이 한 사람을 나눠 갖는 부족은 계산해 봐야 안다.
     */
    private List<RosterPrecheck.DayShortage> dayShortages() {
        List<RosterPrecheck.DayShortage> found = new ArrayList<>();
        for (LocalDate date : period()) {
            for (Slot slot : demand.slots()) {
                int needed = demand.required(date, slot);
                if (needed == 0) {
                    continue;
                }
                int available = (int) members.values().stream()
                        .filter(member -> member.canDo(slot.positionId()))
                        .filter(member -> !requests.has(member.memberId(), date, RequestKind.UNAVAILABLE))
                        .count();
                if (needed > available) {
                    found.add(
                            new RosterPrecheck.DayShortage(date, slot.shiftId(), slot.positionId(), needed, available));
                }
            }
        }
        return found;
    }

    private RosterPrecheck.PositionLoad positionLoad(String positionId, int perDay) {
        List<RosterMember> capable = members.values().stream()
                .filter(member -> member.canDo(positionId))
                .toList();
        LocalDate peakDate = sheet.start();
        int peak = -1;
        for (LocalDate date : period()) {
            int need = requiredForPosition(date, positionId);
            if (need > peak) {
                peak = need;
                peakDate = date;
            }
        }
        LocalDate worstWeek = sheet.start();
        int worstRequired = 0;
        int worstCapacity = 0;
        int worstGap = Integer.MIN_VALUE;
        for (List<LocalDate> week : weeks()) {
            int required = week.stream()
                    .mapToInt(date -> requiredForPosition(date, positionId))
                    .sum();
            int capacity = capable.stream()
                    .mapToInt(member -> weekCapacityOf(member, week) * perDay)
                    .sum();
            if (required - capacity > worstGap) {
                worstGap = required - capacity;
                worstWeek = week.getFirst().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                worstRequired = required;
                worstCapacity = capacity;
            }
        }
        return new RosterPrecheck.PositionLoad(
                positionId,
                capable.size(),
                peakDate,
                Math.max(peak, 0),
                capable.size() * perDay,
                worstWeek,
                worstRequired,
                worstCapacity);
    }

    private List<RosterPrecheck.NightLoad> nightLoads() {
        List<Slot> nightSlots = demand.slots().stream()
                .filter(slot -> rules.shift(slot.shiftId()).night())
                .toList();
        if (nightSlots.isEmpty()) {
            return List.of();
        }
        Map<YearMonth, List<LocalDate>> months = period().stream()
                .collect(Collectors.groupingBy(YearMonth::from, LinkedHashMap::new, Collectors.toList()));
        List<RosterPrecheck.NightLoad> loads = new ArrayList<>();
        months.forEach((month, dates) -> {
            int needed = 0;
            Set<String> neededPositions = new HashSet<>();
            for (LocalDate date : dates) {
                for (Slot slot : nightSlots) {
                    int count = demand.required(date, slot);
                    needed += count;
                    if (count > 0) {
                        neededPositions.add(Objects.toString(slot.positionId(), ""));
                    }
                }
            }
            List<RosterMember> nightCapable = members.values().stream()
                    .filter(member -> neededPositions.stream()
                            .anyMatch(position -> member.canDo(position.isEmpty() ? null : position)))
                    .toList();
            int monthlyMax = rules.hardValue(ConditionType.MONTHLY_MAX_NIGHTS).orElse(dates.size());
            int perMember = Math.min(monthlyMax, dates.size());
            // 근무표 경계: 같은 달 다른 근무표에서 이미 한 야간만큼 이번 달 몫이 준다.
            int capacity = nightCapable.stream()
                    .mapToInt(member ->
                            Math.max(0, Math.min(monthlyMax - nightsElsewhere(member.memberId(), month), dates.size())))
                    .sum();
            loads.add(new RosterPrecheck.NightLoad(
                    month, dates.getFirst(), dates.getLast(), needed, nightCapable.size(), perMember, capacity));
        });
        return loads;
    }

    private int requiredForPosition(LocalDate date, String positionId) {
        return demand.slots().stream()
                .filter(slot -> positionId.equals(slot.positionId()))
                .mapToInt(slot -> demand.required(date, slot))
                .sum();
    }

    /** 이 주(기간 안의 날)에 이 사람이 할 수 있는 날 수 — 한 주 최대에서 같은 주 다른 근무표에서 한 날을 뺀다(근무표 경계). */
    private int weekCapacityOf(RosterMember member, List<LocalDate> week) {
        LocalDate monday = week.getFirst().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return Math.max(0, Math.min(weeklyMaxOf(member) - daysElsewhere(member.memberId(), monday), week.size()));
    }

    /** 이 사람의 한 주 최대 근무 일수 — 개인 값, 없으면 반드시 지킬 조건의 값, 그것도 없으면 7일. */
    private int weeklyMaxOf(RosterMember member) {
        if (member.weeklyMaxDays() != null) {
            return member.weeklyMaxDays();
        }
        return rules.hardValue(ConditionType.WEEKLY_MAX_DAYS).orElse(7);
    }

    private boolean canWorkSomewhere(RosterMember member) {
        return !rules.hasPositions() || !member.positionIds().isEmpty();
    }

    // ---- 공통 ----

    private List<LocalDate> period() {
        return sheet.start().datesUntil(sheet.end().plusDays(1)).toList();
    }

    /** 기간을 월요일 시작 주로 자른 것 — 첫 주·마지막 주는 기간 안의 날만. */
    private List<List<LocalDate>> weeks() {
        Map<LocalDate, List<LocalDate>> weeks = period().stream()
                .collect(Collectors.groupingBy(
                        date -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
                        LinkedHashMap::new,
                        Collectors.toList()));
        return List.copyOf(weeks.values());
    }

    /** 근무 시간대 중 가장 일찍 시작하는(오픈) / 가장 늦게 끝나는(마감) 것들. 야간은 넣지 않는다. */
    private static Set<String> edgeShifts(List<ShiftType> shifts, boolean opening) {
        if (shifts.isEmpty()) {
            return Set.of();
        }
        Comparator<ShiftType> order = opening
                ? Comparator.comparing(ShiftType::start)
                : Comparator.comparingInt(shift -> shift.start().toSecondOfDay() / 60 + shift.lengthMinutes());
        ShiftType edge = opening
                ? shifts.stream().min(order).orElseThrow()
                : shifts.stream().max(order).orElseThrow();
        return shifts.stream()
                .filter(shift -> order.compare(shift, edge) == 0)
                .map(ShiftType::id)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static Map<UUID, List<RosterAssignment>> byMember(List<RosterAssignment> cells) {
        return cells.stream().collect(Collectors.groupingBy(RosterAssignment::memberId));
    }

    private static Set<ConditionViolation.Key> keys(List<ConditionViolation> violations) {
        return violations.stream().map(ConditionViolation::key).collect(Collectors.toSet());
    }

    private static List<RosterAssignment> with(List<RosterAssignment> cells, RosterAssignment added) {
        List<RosterAssignment> next = new ArrayList<>(cells);
        next.add(added);
        return next;
    }

    private static List<RosterAssignment> without(List<RosterAssignment> cells, RosterAssignment removed) {
        List<RosterAssignment> next = new ArrayList<>(cells);
        next.remove(removed);
        return next;
    }

    private static boolean sameSlot(RosterAssignment cell, LocalDate date, String shiftId, String positionId) {
        return cell.date().equals(date)
                && cell.shiftId().equals(shiftId)
                && Objects.equals(cell.positionId(), positionId);
    }

    private static String slotKey(LocalDate date, String shiftId, String positionId) {
        return date + "/" + shiftId + "/" + positionId;
    }

    private static Integer boxed(OptionalInt value) {
        return value.isPresent() ? value.getAsInt() : null;
    }
}
