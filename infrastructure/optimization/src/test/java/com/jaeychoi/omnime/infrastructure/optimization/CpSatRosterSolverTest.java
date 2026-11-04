package com.jaeychoi.omnime.infrastructure.optimization;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.PublishedNeighbours;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.check.RosterRules;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCell;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCharacter;
import com.jaeychoi.omnime.domain.roster.solve.ConflictGroup;
import com.jaeychoi.omnime.domain.roster.solve.SolveProblem;
import com.jaeychoi.omnime.domain.roster.solve.SolveProblems;
import com.jaeychoi.omnime.domain.roster.solve.SolverAnswer;
import com.jaeychoi.omnime.domain.roster.solve.SolverCall;
import com.jaeychoi.omnime.domain.roster.solve.SolverMode;
import com.jaeychoi.omnime.domain.roster.solve.SolverStatus;

/**
 * 풀이기와 규칙 검사가 짝인지 본다(설계 1절 "조건 하나 = 검사 함수 하나 + 풀이기 제약 하나, 짝으로 시험") — 풀이기가 낸 근무표를
 * {@link RosterRules}로 다시 검사하면 반드시 지킬 조건의 어김도 부족한 칸도 없어야 한다.
 */
class CpSatRosterSolverTest {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final Duration LIMIT = Duration.ofSeconds(3);

    private final CpSatRosterSolver solver = new CpSatRosterSolver();

    @Test
    void everyCharacterKeepsEveryHardConditionOfTheRules() {
        List<RosterMember> members = cafeMembers(9);
        RosterSheet sheet = sheet(
                RosterFixtures.cafe(), members, DEC_1.plusDays(13), SubmittedRequests.NONE, PublishedNeighbours.NONE);
        SolveProblem problem = SolveProblems.of(sheet, List.of(), false);

        for (CandidateCharacter character : CandidateCharacter.values()) {
            SolverAnswer answer =
                    solver.solve(SolverCall.of(problem, SolverMode.OPTIMIZE, character.weights(), 7, LIMIT));

            assertThat(answer.status().found()).as(character.name()).isTrue();
            RosterCheck check = new RosterRules(sheet.withAssignments(cells(answer))).check();
            assertThat(check.shortages()).as(character.name()).isEmpty();
            assertThat(check.violations()).as(character.name()).isEmpty();
        }
    }

    @Test
    void anUnavailableDayIsNeverAssignedAndWishesAreHeard() {
        List<RosterMember> members = cafeMembers(9);
        UUID minji = members.getFirst().memberId();
        SubmittedRequests requests = SubmittedRequests.of(List.of(new MemberRequest(
                minji,
                List.of(
                        new RequestDay(DEC_1, RequestKind.UNAVAILABLE, null),
                        new RequestDay(DEC_1.plusDays(1), RequestKind.OFF_WISH, null),
                        new RequestDay(DEC_1.plusDays(2), RequestKind.SHIFT_WISH, RosterFixtures.CLOSE)),
                null,
                null,
                null)));
        RosterSheet sheet =
                sheet(RosterFixtures.cafe(), members, DEC_1.plusDays(6), requests, PublishedNeighbours.NONE);

        SolverAnswer answer = solver.solve(SolverCall.of(
                SolveProblems.of(sheet, List.of(), false),
                SolverMode.OPTIMIZE,
                CandidateCharacter.MOST_REQUESTS.weights(),
                1,
                LIMIT));

        assertThat(answer.cells())
                .noneMatch(cell -> cell.memberId().equals(minji) && cell.date().equals(DEC_1));
        assertThat(answer.cells())
                .noneMatch(cell -> cell.memberId().equals(minji) && cell.date().equals(DEC_1.plusDays(1)));
        assertThat(answer.cells())
                .anyMatch(cell -> cell.memberId().equals(minji)
                        && cell.date().equals(DEC_1.plusDays(2))
                        && cell.shiftId().equals(RosterFixtures.CLOSE));
    }

    /** 근무표 경계 — 앞 근무표에서 5일 내리 일한 사람은 첫날 쉬고, 그 앞 날 나이트를 한 사람은 첫날 오픈에 들지 않는다. */
    @Test
    void publishedNeighboursAreFixedHistory() {
        List<RosterMember> members = cafeMembers(9);
        UUID tired = members.get(0).memberId();
        UUID night = members.get(1).memberId();
        ShiftType open = RosterFixtures.shifts().get(0);
        ShiftType nightShift = RosterFixtures.shifts().get(2);
        UUID other = UUID.randomUUID();
        List<PublishedNeighbours.Shift> before = new ArrayList<>();
        IntStream.rangeClosed(1, 5)
                .forEach(back -> before.add(new PublishedNeighbours.Shift(other, tired, DEC_1.minusDays(back), open)));
        before.add(new PublishedNeighbours.Shift(other, night, DEC_1.minusDays(1), nightShift));
        RosterSheet sheet = sheet(
                RosterFixtures.cafe(),
                members,
                DEC_1.plusDays(6),
                SubmittedRequests.NONE,
                new PublishedNeighbours(before, java.util.Map.of()));

        SolverAnswer answer = solver.solve(SolverCall.of(
                SolveProblems.of(sheet, List.of(), false),
                SolverMode.OPTIMIZE,
                CandidateCharacter.BALANCED.weights(),
                3,
                LIMIT));

        assertThat(answer.status().found()).isTrue();
        assertThat(answer.cells())
                .noneMatch(cell -> cell.memberId().equals(tired) && cell.date().equals(DEC_1));
        assertThat(answer.cells())
                .noneMatch(cell -> cell.memberId().equals(night)
                        && cell.date().equals(DEC_1)
                        && cell.shiftId().equals(RosterFixtures.OPEN));
        RosterCheck check = new RosterRules(sheet.withAssignments(cells(answer))).check();
        assertThat(check.violations()).isEmpty();
    }

    /**
     * 게시된 근무표의 지난날 — 다듬기의 그날 칸은 고정된 과거로 이어 세고(5일 내리 일한 사람은 오늘 쉰다), 그날 비어 있는 칸은 풀지 않는다
     * (바꿀 수 없는 날의 부족 때문에 답이 없어지지 않는다).
     */
    @Test
    void pastDaysOfThisRosterAreFixedHistoryAndNotSolved() {
        List<RosterMember> members = cafeMembers(9);
        UUID tired = members.get(0).memberId();
        LocalDate today = DEC_1.plusDays(5);
        List<RosterAssignment> past = IntStream.range(0, 5)
                .mapToObj(day -> RosterAssignment.manual(
                        tired, DEC_1.plusDays(day), RosterFixtures.OPEN, RosterFixtures.BARISTA))
                .toList();
        RosterSheet sheet = sheet(
                        RosterFixtures.cafe(),
                        members,
                        DEC_1.plusDays(12),
                        SubmittedRequests.NONE,
                        PublishedNeighbours.NONE)
                .withAssignments(past);

        SolveProblem problem = SolveProblems.of(sheet, List.of(), false, today);
        SolverAnswer answer = solver.solve(
                SolverCall.of(problem, SolverMode.OPTIMIZE, CandidateCharacter.BALANCED.weights(), 3, LIMIT));

        assertThat(problem.start()).isEqualTo(today);
        assertThat(answer.status().found()).isTrue();
        assertThat(answer.cells()).allSatisfy(cell -> assertThat(cell.date()).isAfterOrEqualTo(today));
        assertThat(answer.cells())
                .noneMatch(cell -> cell.memberId().equals(tired) && cell.date().equals(today));
        List<RosterAssignment> whole = new ArrayList<>(past);
        whole.addAll(cells(answer));
        RosterCheck check = new RosterRules(sheet.withAssignments(whole)).check();
        assertThat(check.violations()).isEmpty();
        assertThat(check.shortages()).as("모자란 칸은 바꿀 수 없는 지난날에만 있다").isNotEmpty().allSatisfy(shortage -> assertThat(
                        shortage.date())
                .isBefore(today));
    }

    @Test
    void hardPairsAndFixedCellsHold() {
        List<RosterMember> members = cafeMembers(9);
        UUID trainee = members.get(0).memberId();
        UUID mentor = members.get(1).memberId();
        UUID a = members.get(2).memberId();
        UUID b = members.get(3).memberId();
        RuleBook rules = RosterFixtures.cafe(
                ConditionType.defaults(),
                List.of(
                        new Pair(PairKind.TOGETHER, trainee, mentor, null, null, true),
                        new Pair(PairKind.APART, a, b, null, null, true)));
        RosterSheet sheet = sheet(rules, members, DEC_1.plusDays(6), SubmittedRequests.NONE, PublishedNeighbours.NONE);
        CandidateCell pinned = new CandidateCell(
                members.get(4).memberId(), DEC_1.plusDays(3), RosterFixtures.NIGHT, RosterFixtures.BARISTA);

        SolverAnswer answer = solver.solve(SolverCall.of(
                SolveProblems.of(sheet, List.of(pinned), false),
                SolverMode.OPTIMIZE,
                CandidateCharacter.BALANCED.weights(),
                5,
                LIMIT));

        assertThat(answer.status().found()).isTrue();
        assertThat(answer.cells()).contains(pinned);
        RosterCheck check = new RosterRules(sheet.withAssignments(cells(answer))).check();
        assertThat(check.violations()).isEmpty();
        assertThat(check.shortages()).isEmpty();
    }

    /** 나이트를 할 수 있는 사람이 둘뿐이면 한 달 최대 야간·연속 야간과 부딪힌다 — 답이 없음을 증명하고 부딪힌 묶음을 줄여 낸다. */
    @Test
    void anImpossibleRosterIsProvenAndTheConflictIsSmall() {
        List<RosterMember> members = new ArrayList<>();
        members.add(member(List.of(RosterFixtures.BARISTA)));
        members.add(member(List.of(RosterFixtures.BARISTA)));
        RuleBook rules = RuleBook.of(
                RosterFixtures.positions(),
                RosterFixtures.shifts(),
                List.of(new Demand(RosterFixtures.NIGHT, RosterFixtures.BARISTA, 1, 1)),
                HolidayMode.WEEKEND,
                List.of(
                        new Condition(ConditionType.MONTHLY_MAX_NIGHTS, 14, true),
                        new Condition(ConditionType.MAX_CONSECUTIVE_NIGHTS, 3, true),
                        new Condition(ConditionType.REST_AFTER_NIGHTS, 48, true),
                        new Condition(ConditionType.ONE_SHIFT_PER_DAY, null, true),
                        new Condition(ConditionType.MIN_REST_HOURS, 11, true)),
                List.of());
        RosterSheet sheet = sheet(rules, members, DEC_1.plusDays(30), SubmittedRequests.NONE, PublishedNeighbours.NONE);
        SolveProblem problem = SolveProblems.of(sheet, List.of(), false);

        SolverAnswer optimize = solver.solve(
                SolverCall.of(problem, SolverMode.OPTIMIZE, CandidateCharacter.BALANCED.weights(), 1, LIMIT));
        assertThat(optimize.status()).isEqualTo(SolverStatus.INFEASIBLE);

        SolverAnswer explain = solver.solve(SolverCall.of(problem, SolverMode.EXPLAIN, null, 1, LIMIT));
        assertThat(explain.conflict()).contains(ConflictGroup.demand(RosterFixtures.NIGHT));
        assertThat(explain.conflict()).doesNotContain(ConflictGroup.condition(ConditionType.ONE_SHIFT_PER_DAY));
        assertThat(explain.conflict().size()).isLessThanOrEqualTo(4);

        SolverAnswer relaxed = solver.solve(
                SolverCall.of(problem, SolverMode.RELAXED, CandidateCharacter.BALANCED.weights(), 1, LIMIT));
        assertThat(relaxed.status().found()).isTrue();
        assertThat(relaxed.violations()).isPositive();
    }

    @Test
    void differFromForcesAnotherAnswer() {
        List<RosterMember> members = cafeMembers(9);
        RosterSheet sheet = sheet(
                RosterFixtures.cafe(), members, DEC_1.plusDays(6), SubmittedRequests.NONE, PublishedNeighbours.NONE);
        SolveProblem problem = SolveProblems.of(sheet, List.of(), false);
        SolverAnswer first = solver.solve(
                SolverCall.of(problem, SolverMode.OPTIMIZE, CandidateCharacter.BALANCED.weights(), 1, LIMIT));

        SolverAnswer second = solver.solve(new SolverCall(
                problem,
                SolverMode.OPTIMIZE,
                CandidateCharacter.BALANCED.weights(),
                2,
                LIMIT,
                List.of(first.cells()),
                first.cells(),
                null));

        assertThat(second.status().found()).isTrue();
        assertThat(Set.copyOf(second.cells())).isNotEqualTo(Set.copyOf(first.cells()));
    }

    @Test
    void aStopRequestStopsTheSearch() {
        List<RosterMember> members = cafeMembers(20);
        RosterSheet sheet = sheet(
                RosterFixtures.cafe(), members, DEC_1.plusDays(30), SubmittedRequests.NONE, PublishedNeighbours.NONE);
        SolveProblem big = SolveProblems.of(sheet, List.of(), false);
        solver.warmUp();
        long started = System.nanoTime();

        SolverAnswer answer = solver.solve(new SolverCall(
                big,
                SolverMode.OPTIMIZE,
                CandidateCharacter.BALANCED.weights(),
                1,
                Duration.ofSeconds(30),
                List.of(),
                List.of(),
                () -> System.nanoTime() - started > Duration.ofMillis(500).toNanos()));

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
        assertThat(answer.status()).isIn(SolverStatus.STOPPED, SolverStatus.OPTIMAL);
    }

    // ---- 본보기 ----

    static RosterSheet sheet(
            RuleBook rules,
            List<RosterMember> members,
            LocalDate end,
            SubmittedRequests requests,
            PublishedNeighbours neighbours) {
        return new RosterSheet(DEC_1, end, rules, members, List.of(), List.of(), Set.of(), neighbours, requests);
    }

    /** 바리스타·캐셔를 섞은 멤버들 — 셋 중 하나는 둘 다, 나머지는 하나씩. */
    static List<RosterMember> cafeMembers(int count) {
        List<RosterMember> members = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            List<String> positions =
                    switch (i % 3) {
                        case 0 -> List.of(RosterFixtures.BARISTA, RosterFixtures.CASHIER);
                        case 1 -> List.of(RosterFixtures.BARISTA);
                        default -> List.of(RosterFixtures.CASHIER);
                    };
            members.add(member(positions));
        }
        return members;
    }

    static RosterMember member(List<String> positions) {
        return RosterMember.newAccount(UUID.randomUUID(), positions, null, MemberJoin.START);
    }

    static List<RosterAssignment> cells(SolverAnswer answer) {
        return answer.cells().stream()
                .map(cell -> cell.toAssignment(AssignmentOrigin.SOLVER))
                .toList();
    }

    static LocalTime at(int hour) {
        return LocalTime.of(hour, 0);
    }
}
