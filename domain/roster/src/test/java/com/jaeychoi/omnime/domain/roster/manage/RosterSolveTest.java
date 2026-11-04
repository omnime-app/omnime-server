package com.jaeychoi.omnime.domain.roster.manage;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.solve.ConflictGroup;
import com.jaeychoi.omnime.domain.roster.solve.RosterCandidate;
import com.jaeychoi.omnime.domain.roster.solve.RosterDraftHasEditsException;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRun;
import com.jaeychoi.omnime.domain.roster.solve.RunRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.RunStatus;
import com.jaeychoi.omnime.domain.roster.solve.SolveKind;
import com.jaeychoi.omnime.domain.roster.solve.SolveOutcome;
import com.jaeychoi.omnime.domain.roster.solve.SolveRelax;
import com.jaeychoi.omnime.domain.roster.solve.SolverAnswer;
import com.jaeychoi.omnime.domain.roster.solve.SolverMode;
import com.jaeychoi.omnime.domain.roster.solve.SolverStatus;
import com.jaeychoi.omnime.domain.roster.solve.StartRosterSolve.Command;
import com.jaeychoi.omnime.domain.roster.solve.ViewRosterSolve;
import com.jaeychoi.omnime.domain.roster.view.RosterCardState;

/**
 * 계산(대안 다섯·빈 칸만 채우기·WHAT_IF)의 길 — 싣기·집기·적기·고르기. 풀이기는 대역이다(조건은 진짜 풀이기의 시험이 본다). 근무표는 "오픈만"
 * 규칙(오픈 바리스타 하루 1명)에 바리스타 민지·서연, 직접 배정으로 다듬기에 들어간 12월 근무표다.
 */
class RosterSolveTest {

    private final RosterWorld world = new RosterWorld();
    private final UUID minji = world.people.get(0);
    private final UUID seoyeon = world.people.get(1);

    @Test
    void fiveAlternativesMoveTheRosterToChoosingAndTellTheOwner() {
        Roster roster = editing();

        RosterSolveRun queued = world.startSolve.start(world.owner, roster.id(), full());
        assertThat(queued.status()).isEqualTo(RunStatus.QUEUED);
        assertThat(world.cards.of(world.owner, world.teamId).cards())
                .singleElement()
                .satisfies(card -> assertThat(card.state()).isEqualTo(RosterCardState.SOLVING));

        world.drainSolves();

        ViewRosterSolve.RunView view = world.viewSolve.run(world.owner, roster.id(), queued.id());
        assertThat(view.run().status()).isEqualTo(RunStatus.DONE);
        assertThat(view.run().outcome()).isEqualTo(SolveOutcome.FOUND);
        assertThat(view.candidates()).hasSize(5);
        // 대역은 근무 조건을 보지 않는다 — 어긴 칸 0은 진짜 풀이기의 시험(CpSatRosterSolverTest)이 본다.
        assertThat(view.candidates())
                .allSatisfy(candidate -> assertThat(candidate.cells()).hasSize(31));
        assertThat(view.candidates().stream().map(RosterCandidate::cells).distinct())
                .hasSize(5);
        assertThat(world.view.get(world.owner, roster.id()).roster().status()).isEqualTo(RosterStatus.CHOOSING);
        assertThat(world.solveNotices).containsExactly("FOUND:5");
        assertThat(world.cards.of(world.owner, world.teamId).cards())
                .singleElement()
                .satisfies(card -> {
                    assertThat(card.state()).isEqualTo(RosterCardState.CHOOSING);
                    assertThat(card.candidateCount()).isEqualTo(5);
                });

        ViewRosterSolve.CandidateView second = world.viewSolve.candidate(
                world.owner, roster.id(), view.candidates().get(1).id());
        assertThat(second.members()).hasSize(2);
        assertThat(second.differsFrom()).as("1번과 다른 칸").isNotEmpty();
    }

    @Test
    void choosingFillsTheDraftAndAsksBeforeDroppingManualCells() {
        Roster roster = editing();
        world.assign.replaceDays(world.owner, roster.id(), List.of(paint(minji, RosterWorld.DEC_1)));
        world.startSolve.start(world.owner, roster.id(), new Command(SolveKind.FULL, false, null, null, null, null));
        world.drainSolves();
        RosterCandidate other = world
                .solveRuns
                .candidates(world.solveRuns
                        .latest(roster.id(), java.util.Set.of(SolveKind.FULL, SolveKind.FILL))
                        .orElseThrow()
                        .id())
                .stream()
                .filter(candidate -> candidate.cells().stream()
                        .noneMatch(cell -> world.isAccount(cell.memberId(), minji)
                                && cell.date().equals(RosterWorld.DEC_1)))
                .findFirst()
                .orElseThrow();

        assertThatThrownBy(() -> world.choose.choose(world.owner, roster.id(), other.id(), false))
                .isInstanceOfSatisfying(RosterDraftHasEditsException.class, e -> assertThat(e.manualCells())
                        .isEqualTo(1));

        RosterSnapshot chosen = world.choose.choose(world.owner, roster.id(), other.id(), true);
        assertThat(chosen.roster().status()).isEqualTo(RosterStatus.EDITING);
        assertThat(chosen.assignments()).hasSize(31).allMatch(cell -> cell.origin() == AssignmentOrigin.SOLVER);
        assertThat(world.solveRuns.candidate(other.id()).orElseThrow().chosenAt())
                .isNotNull();
    }

    /** 직접 고친 칸 남기기(기본) — 대안이 그 칸을 그대로 담아 고를 때 묻지 않고, 그 칸은 MANUAL로 남는다. */
    @Test
    void keptManualCellsSurviveChoosingWithoutAsking() {
        Roster roster = editing();
        world.assign.replaceDays(world.owner, roster.id(), List.of(paint(minji, RosterWorld.DEC_1)));
        world.startSolve.start(world.owner, roster.id(), full());
        world.drainSolves();
        RosterCandidate first = world.solveRuns
                .candidates(world.solveRuns
                        .latest(roster.id(), java.util.Set.of(SolveKind.FULL, SolveKind.FILL))
                        .orElseThrow()
                        .id())
                .getFirst();

        RosterSnapshot chosen = world.choose.choose(world.owner, roster.id(), first.id(), false);

        assertThat(chosen.assignments())
                .filteredOn(cell -> cell.date().equals(RosterWorld.DEC_1))
                .singleElement()
                .satisfies(cell -> {
                    assertThat(world.accountOf(cell.memberId())).isEqualTo(minji);
                    assertThat(cell.origin()).isEqualTo(AssignmentOrigin.MANUAL);
                });
    }

    @Test
    void aNewRunCancelsTheActiveOneAndALateResultIsDropped() {
        Roster roster = editing();
        RosterSolveRun first = world.startSolve.start(world.owner, roster.id(), full());
        RosterSolveRun second = world.startSolve.start(world.owner, roster.id(), full());

        assertThat(world.solveRuns.find(first.id()).orElseThrow().status()).isEqualTo(RunStatus.CANCELLED);
        world.drainSolves();
        assertThat(world.solveRuns.find(first.id()).orElseThrow().status())
                .as("취소된 계산은 집지 않는다")
                .isEqualTo(RunStatus.CANCELLED);
        assertThat(world.solveRuns.candidates(first.id())).isEmpty();
        assertThat(world.solveRuns.find(second.id()).orElseThrow().status()).isEqualTo(RunStatus.DONE);

        // 도는 중에 새 계산이 들어오면 풀이기가 멈추고 결과를 쓰지 않는다.
        RosterSolveRun third = world.startSolve.start(
                world.owner, roster.id(), new Command(SolveKind.FULL, null, null, null, 2, null));
        world.solver.answer = call -> {
            world.startSolve.start(world.owner, roster.id(), full());
            world.solver.answer = null;
            return null;
        };
        world.runSolve.run(world.queued.removeFirst());
        assertThat(world.solveRuns.find(third.id()).orElseThrow().status()).isEqualTo(RunStatus.CANCELLED);
        assertThat(world.solveRuns.candidates(third.id())).isEmpty();
    }

    @Test
    void theServerChecksTheStateTheOwnerAndTheRequest() {
        Roster draft = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        assertThatThrownBy(() -> world.startSolve.start(world.owner, draft.id(), full()))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.NOT_SOLVABLE));
        Roster roster = editing();
        assertThatThrownBy(() -> world.startSolve.start(minji, roster.id(), full()))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        assertThatThrownBy(() -> world.startSolve.start(
                        world.owner, roster.id(), new Command(SolveKind.FULL, null, null, null, null, 61)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterException.Reason.INVALID_SOLVE_REQUEST));
        assertThatThrownBy(() -> world.startSolve.start(
                        world.owner, roster.id(), new Command(SolveKind.WHAT_IF, null, null, null, null, null)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterException.Reason.INVALID_SOLVE_REQUEST));
        assertThatThrownBy(() -> world.startSolve.start(
                        world.owner,
                        roster.id(),
                        new Command(
                                SolveKind.WHAT_IF,
                                null,
                                null,
                                new SolveRelax(ConditionType.EVEN_COUNTS, null),
                                null,
                                null)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterException.Reason.INVALID_RELAX));
        assertThat(world.startSolve
                        .start(world.owner, roster.id(), new Command(SolveKind.FULL, null, null, null, 1, 60))
                        .options()
                        .timeLimitSeconds())
                .isEqualTo(60);
    }

    @Test
    void anImpossibleRosterNamesTheConflictAndWhatIfAnswersFeasibility() {
        Roster roster = editing();
        world.solver.answer = call -> switch (call.mode()) {
            case OPTIMIZE -> new SolverAnswer(SolverStatus.INFEASIBLE, List.of(), List.of(), 0, -1, 1);
            case EXPLAIN -> new SolverAnswer(
                    SolverStatus.INFEASIBLE,
                    List.of(),
                    List.of(ConflictGroup.demand(OPEN), ConflictGroup.condition(ConditionType.MAX_CONSECUTIVE_DAYS)),
                    0,
                    -1,
                    1);
            case FEASIBILITY -> new SolverAnswer(SolverStatus.FEASIBLE, List.of(), List.of(), 0, 1, 1);
            default -> null;
        };
        RosterSolveRun run = world.startSolve.start(world.owner, roster.id(), full());
        world.drainSolves();

        RosterSolveRun done = world.solveRuns.find(run.id()).orElseThrow();
        assertThat(done.outcome()).isEqualTo(SolveOutcome.PROVEN_IMPOSSIBLE);
        assertThat(done.conflict().summary()).isEqualTo("아래 조건을 모두 지키면 12월 오픈을 모두 채울 수 없어요.");
        assertThat(done.conflict().conditions())
                .extracting(condition -> condition.label())
                .containsExactly("오픈 가능한 멤버 2명", "최대 연속 근무일수 5일");
        assertThat(done.conflict().conditions().get(0).relaxable()).isFalse();
        assertThat(done.conflict().conditions().get(1).relaxable()).isTrue();
        assertThat(done.conflict().conditions().get(1).suggestedValue())
                .as("서버가 풀어 볼 값을 고른다")
                .isEqualTo(6);
        assertThat(world.solveNotices).containsExactly("PROVEN_IMPOSSIBLE:0");
        assertThat(world.view.get(world.owner, roster.id()).roster().status()).isEqualTo(RosterStatus.EDITING);

        RosterSolveRun whatIf = world.startSolve.start(
                world.owner,
                roster.id(),
                new Command(
                        SolveKind.WHAT_IF,
                        null,
                        null,
                        new SolveRelax(ConditionType.MAX_CONSECUTIVE_DAYS, 7),
                        null,
                        null));
        world.drainSolves();
        RosterSolveRun answered = world.solveRuns.find(whatIf.id()).orElseThrow();
        assertThat(answered.feasible()).isTrue();
        assertThat(world.solveRuns.candidates(whatIf.id())).isEmpty();
        assertThat(world.solveRuns.find(run.id()).orElseThrow().status())
                .as("WHAT_IF는 다른 계산을 덮지 않는다")
                .isEqualTo(RunStatus.DONE);
        assertThat(world.solveNotices).as("WHAT_IF는 알리지 않는다").hasSize(1);

        // "만들 수 있어요" 뒤 같은 relax로 대안 다섯 — 그 계산에만 쓰고 근무표 규칙은 그대로다.
        world.solver.answer = null;
        RosterSolveRun relaxed = world.startSolve.start(
                world.owner,
                roster.id(),
                new Command(
                        SolveKind.FULL, null, null, new SolveRelax(ConditionType.MAX_CONSECUTIVE_DAYS, 6), null, null));
        world.drainSolves();
        assertThat(world.solveRuns.find(relaxed.id()).orElseThrow().options().relax())
                .isEqualTo(new SolveRelax(ConditionType.MAX_CONSECUTIVE_DAYS, 6));
        assertThat(world.solveRuns.find(relaxed.id()).orElseThrow().outcome()).isEqualTo(SolveOutcome.FOUND);
        assertThat(world.view
                        .get(world.owner, roster.id())
                        .roster()
                        .rules()
                        .hardValue(ConditionType.MAX_CONSECUTIVE_DAYS))
                .hasValue(5);
        assertThatThrownBy(() -> world.startSolve.start(
                        world.owner,
                        roster.id(),
                        new Command(
                                SolveKind.FILL,
                                null,
                                null,
                                new SolveRelax(ConditionType.MAX_CONSECUTIVE_DAYS, 6),
                                null,
                                null)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterException.Reason.INVALID_SOLVE_REQUEST));
    }

    /** 설명이 시간 안에 답 없음을 증명하지 못하면 "만들 수 없어요"라 하지 않는다 — 찾지 못한 것으로, 조건에 가장 부합한 근무표와 함께. */
    @Test
    void anUnfinishedExplanationIsNotReportedAsProvenImpossible() {
        Roster roster = editing();
        world.solver.answer = call -> switch (call.mode()) {
            case OPTIMIZE -> new SolverAnswer(SolverStatus.INFEASIBLE, List.of(), List.of(), 0, -1, 1);
            case EXPLAIN -> new SolverAnswer(SolverStatus.UNKNOWN, List.of(), List.of(), 0, -1, 1);
            default -> null;
        };

        RosterSolveRun run = world.startSolve.start(world.owner, roster.id(), full());
        world.drainSolves();

        RosterSolveRun done = world.solveRuns.find(run.id()).orElseThrow();
        assertThat(done.outcome()).isEqualTo(SolveOutcome.TIMED_OUT);
        assertThat(done.conflict()).isNull();
        assertThat(world.solveRuns.candidates(run.id())).singleElement();
        assertThat(world.solveNotices).containsExactly("TIMED_OUT:1");
    }

    @Test
    void aTimeOutOffersTheLeastViolatingRoster() {
        Roster roster = editing();
        world.solver.answer = call -> call.mode() == SolverMode.OPTIMIZE
                ? new SolverAnswer(SolverStatus.UNKNOWN, List.of(), List.of(), 0, -1, 1)
                : null;

        RosterSolveRun run = world.startSolve.start(world.owner, roster.id(), full());
        world.drainSolves();

        RosterSolveRun done = world.solveRuns.find(run.id()).orElseThrow();
        assertThat(done.outcome()).isEqualTo(SolveOutcome.TIMED_OUT);
        assertThat(world.solveRuns.candidates(run.id()))
                .singleElement()
                .satisfies(candidate -> assertThat(candidate.character()).isNull());
        assertThat(world.solveNotices).containsExactly("TIMED_OUT:1");
        assertThat(world.view.get(world.owner, roster.id()).roster().status()).isEqualTo(RosterStatus.EDITING);
    }

    @Test
    void fillAppliesOnTheDraftItWasComputedForAndUndoesOnce() {
        Roster roster = editing();
        world.assign.replaceDays(world.owner, roster.id(), List.of(paint(minji, RosterWorld.DEC_1)));
        RosterSolveRun run = world.startSolve.start(
                world.owner, roster.id(), new Command(SolveKind.FILL, null, null, null, null, null));
        world.drainSolves();
        RosterCandidate filled = world.solveRuns.candidates(run.id()).getFirst();
        ViewRosterSolve.CandidateView preview = world.viewSolve.candidate(world.owner, roster.id(), filled.id());
        assertThat(preview.changes().values().stream()
                        .mapToInt(Integer::intValue)
                        .sum())
                .isEqualTo(30);
        assertThat(world.solveNotices).as("빈 칸만 채우기는 알리지 않는다").isEmpty();

        assertThat(world.choose.applyFill(world.owner, roster.id(), filled.id()).assignments())
                .hasSize(31);
        List<RosterAssignment> after = world.view.get(world.owner, roster.id()).assignments();
        assertThat(after).hasSize(31);
        assertThat(after)
                .filteredOn(cell -> cell.date().equals(RosterWorld.DEC_1))
                .singleElement()
                .satisfies(cell -> assertThat(cell.origin()).isEqualTo(AssignmentOrigin.MANUAL));

        world.choose.undoFill(world.owner, roster.id(), filled.id());
        assertThat(world.view.get(world.owner, roster.id()).assignments()).hasSize(1);
        assertThatThrownBy(() -> world.choose.undoFill(world.owner, roster.id(), filled.id()))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.FILL_NOT_UNDOABLE));

        RosterSolveRun again = world.startSolve.start(
                world.owner, roster.id(), new Command(SolveKind.FILL, null, null, null, null, null));
        world.drainSolves();
        world.assign.replaceDays(world.owner, roster.id(), List.of(paint(seoyeon, RosterWorld.DEC_1.plusDays(1))));
        UUID stale = world.solveRuns.candidates(again.id()).getFirst().id();
        assertThatThrownBy(() -> world.choose.applyFill(world.owner, roster.id(), stale))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.DRAFT_CHANGED));
    }

    @Test
    void theSameInputReusesTheEarlierResultWithoutSolving() {
        Roster roster = editing();
        world.startSolve.start(world.owner, roster.id(), full());
        world.drainSolves();
        int calls = world.solver.calls.get();
        RosterSolveRun again = world.startSolve.start(world.owner, roster.id(), full());
        world.drainSolves();

        assertThat(world.solver.calls.get()).isEqualTo(calls);
        assertThat(world.solveRuns.candidates(again.id())).hasSize(5);

        RosterSolveRun more = world.startSolve.start(
                world.owner, roster.id(), new Command(SolveKind.FULL, null, null, null, 1, null));
        world.drainSolves();
        assertThat(world.solver.calls.get()).as("다른 대안 5개 더 보기는 seed가 달라 다시 푼다").isGreaterThan(calls);
        assertThat(world.solveRuns.candidates(more.id())).hasSize(5);
    }

    /** 게시가 고르지 않은 대안을 지운 계산은 다시 쓰지 않는다 — 같은 입력의 "처음부터 다시 짜기"도 대안 다섯을 낸다. */
    @Test
    void aRunWhoseCandidatesThePublishPrunedIsNotReused() {
        Roster roster = editing();
        RosterSolveRun first = world.startSolve.start(world.owner, roster.id(), full());
        world.drainSolves();
        UUID chosen = world.solveRuns.candidates(first.id()).getFirst().id();
        world.choose.choose(world.owner, roster.id(), chosen, false);
        int open = world.check.warnings(world.owner, roster.id()).openWarnings();
        world.publish.publish(world.owner, roster.id(), "Asia/Seoul", open);
        assertThat(world.solveRuns.candidates(first.id())).as("고른 대안만 남는다").hasSize(1);

        RosterSolveRun again = world.startSolve.start(world.owner, roster.id(), full());
        world.drainSolves();

        RosterSolveRun done = world.solveRuns.find(again.id()).orElseThrow();
        assertThat(done.outcome()).isEqualTo(SolveOutcome.FOUND);
        assertThat(world.solveRuns.candidates(again.id())).hasSize(5);
    }

    /** 게시 뒤의 다시 짜기(대안 다섯)가 도는 동안 모임장 카드는 계산 중이다 — 게시된 오늘 근무는 그대로 싣고, 멤버 카드는 게시됨 그대로다. */
    @Test
    void thePublishedOwnerCardIsSolvingWhileAFullRunIsActive() {
        Roster roster = editing();
        world.assign.replaceDays(world.owner, roster.id(), List.of(paint(minji, RosterWorld.DEC_1)));
        int open = world.check.warnings(world.owner, roster.id()).openWarnings();
        world.publish.publish(world.owner, roster.id(), "Asia/Seoul", open);

        world.startSolve.start(world.owner, roster.id(), new Command(SolveKind.FILL, null, null, null, null, null));
        assertThat(world.cards.of(world.owner, world.teamId).cards())
                .as("빈 칸만 채우기는 카드를 바꾸지 않는다")
                .singleElement()
                .satisfies(card -> assertThat(card.state()).isEqualTo(RosterCardState.PUBLISHED));
        world.drainSolves();

        world.startSolve.start(world.owner, roster.id(), full());
        assertThat(world.cards.of(world.owner, world.teamId).cards())
                .singleElement()
                .satisfies(card -> {
                    assertThat(card.state()).isEqualTo(RosterCardState.SOLVING);
                    assertThat(card.today()).isNotNull();
                });
        assertThat(world.cards.of(minji, world.teamId).cards())
                .singleElement()
                .satisfies(card -> assertThat(card.state()).isEqualTo(RosterCardState.PUBLISHED));

        world.drainSolves();
        assertThat(world.cards.of(world.owner, world.teamId).cards())
                .singleElement()
                .satisfies(card -> assertThat(card.state()).isEqualTo(RosterCardState.PUBLISHED));
    }

    @Test
    void anUnavailableSolverFailsFastAndTheSweepRecoversLostRuns() {
        Roster roster = editing();
        world.solver.available = false;
        RosterSolveRun run = world.startSolve.start(world.owner, roster.id(), full());
        world.drainSolves();
        RosterSolveRun failed = world.solveRuns.find(run.id()).orElseThrow();
        assertThat(failed.status()).isEqualTo(RunStatus.FAILED);
        assertThat(failed.failure()).isEqualTo(RunRosterSolve.UNAVAILABLE);
        world.solver.available = true;

        RosterSolveRun lost = world.startSolve.start(world.owner, roster.id(), full());
        world.queued.clear();
        assertThat(world.sweepSolve.sweep()).isZero();
        world.clock.advance(Duration.ofSeconds(31));
        assertThat(world.sweepSolve.sweep()).isEqualTo(1);
        assertThat(world.queued).containsExactly(lost.id());

        world.queued.clear();
        world.solveRuns.claim(lost.id(), world.clock.instant().plusSeconds(30), world.clock.instant());
        world.clock.advance(Duration.ofSeconds(31));
        assertThat(world.sweepSolve.sweep()).as("임차가 지난 RUNNING은 되살린다").isEqualTo(1);
        world.drainSolves();
        assertThat(world.solveRuns.find(lost.id()).orElseThrow().status()).isEqualTo(RunStatus.DONE);
    }

    // ---- 본보기 ----

    private Roster editing() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        return world.start.start(world.owner, roster.id());
    }

    private static Command full() {
        return new Command(SolveKind.FULL, null, null, null, null, null);
    }

    private static DayChange paint(UUID userId, LocalDate date) {
        return new DayChange(userId, date, List.of(new DayChange.ShiftChoice(OPEN, BARISTA, false)));
    }
}
