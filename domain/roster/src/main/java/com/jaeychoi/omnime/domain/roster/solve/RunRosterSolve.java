package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.check.RosterRules;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 계산 한 번을 돌린다 — 워커가 대기열에서 꺼낸 id 하나(설계 5절 "잡 흐름" ④).
 *
 * <ol>
 *   <li><b>집기</b> — QUEUED일 때만 RUNNING으로 바꾸고 임차를 적는다. 같은 id가 두 번 실려도 하나만 이긴다.
 *   <li><b>풀기</b> — 대안 다섯은 성격마다 차례로(스레드 하나), 두 성격이 같은 답이면 다음 seed와 "앞 답과 달라야 한다"로 다시. 첫 성격이
 *       답 없음을 증명하면 부딪힌 조건을 줄여 내고, 시간 안에 못 찾으면 어김을 가장 적게 한 근무표 하나를 낸다. 같은 지문·seed의 끝난
 *       계산이 있으면 풀지 않고 옮긴다. 게시된 근무표의 지난날(근무표 시간대의 오늘보다 앞선 날)은 풀지 않는다 — 다듬기의 그날 칸을 고정된
 *       과거로 넘겨 경계 조건만 이어 세고, 대안에는 그 칸을 그대로 붙인다.
 *   <li><b>도는 동안</b> — 풀이기가 짧은 간격으로 묻는다: 임차를 늘리고, 그사이 취소·덮어쓰기됐으면 멈춘다.
 *   <li><b>적기</b> — 근무표를 잠그고 "아직 RUNNING이고 이 근무표의 마지막 계산인가"를 본 뒤에만 대안과 결과를 쓴다(늦게 끝난 옛 계산이 새
 *       결과를 덮지 않게). 대안 다섯을 찾으면 근무표는 대안 고르기(CHOOSING)로 간다. 모임장에게 알린다(커밋 뒤).
 * </ol>
 *
 * <p><b>무엇이 터져도 계산은 끝난 상태로 남는다</b>({@code Throwable}을 잡는다, {@code VirtualMachineError}만 다시 던진다) — 화면이 "만들고
 * 있어요"에 멈추지 않게.
 */
@Slf4j
@RequiredArgsConstructor
public class RunRosterSolve {

    /**
     * 풀이기를 쓸 수 없거나 계산이 터졌을 때 화면이 보일 말(설계 "준비 확인"). "만들 수 없어요"는 쓰지 않는다 — 증명된 때(PROVEN_IMPOSSIBLE)만의
     * 말이다(화면 4-1 문구 원칙).
     */
    public static final String UNAVAILABLE = "지금은 근무표를 만들지 못했어요. 잠시 후 다시 계산해 주세요.";

    /** 임차를 늘리는 간격. 풀이기는 더 자주 묻지만 DB에는 이만큼에 한 번 간다. */
    private static final Duration LEASE_BEAT = Duration.ofSeconds(2);

    private final Rosters rosters;
    private final RosterSolveRuns runs;
    private final RosterSolver solver;
    private final CheckRoster check;
    private final RosterSolveEvents events;
    private final RosterSolveSettings settings;
    private final Clock clock;

    public void run(UUID runId) {
        Instant now = clock.instant();
        Optional<RosterSolveRun> claimed = runs.claim(runId, now.plus(settings.lease()), now);
        if (claimed.isEmpty()) {
            return;
        }
        RosterSolveRun run = claimed.get();
        try {
            if (run.attempts() > settings.maxAttempts()) {
                runs.fail(runId, UNAVAILABLE, clock.instant());
                return;
            }
            if (!solver.available()) {
                runs.fail(runId, UNAVAILABLE, clock.instant());
                return;
            }
            Optional<RosterSnapshot> snapshot = rosters.snapshot(run.rosterId());
            if (snapshot.isEmpty()) {
                runs.cancel(runId, clock.instant());
                return;
            }
            LeaseControl control = new LeaseControl(runId);
            Result result = solve(run, snapshot.get(), control);
            if (result == null || control.stopped) {
                return;
            }
            complete(run, result);
        } catch (SolverUnavailableException unavailable) {
            log.error("roster solve run {} failed, solver unavailable: {}", runId, unavailable.toString());
            runs.fail(runId, UNAVAILABLE, clock.instant());
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable failure) {
            log.error("roster solve run {} failed: {}", runId, failure.toString(), failure);
            runs.fail(runId, UNAVAILABLE, clock.instant());
        }
    }

    private Result solve(RosterSolveRun run, RosterSnapshot snapshot, LeaseControl control) {
        long started = System.nanoTime();
        RosterSnapshot source = snapshot;
        if (run.options().relax() != null) {
            SolveRelax relax = run.options().relax();
            source = StartRosterSolve.withRules(
                    snapshot, SolveProblems.relaxed(snapshot.roster().rules(), relax.conditionType(), relax.value()));
        }
        RosterSheet sheet = check.sheetOf(source);
        // 대안의 숫자(어긴 칸)는 근무표의 규칙 그대로 센다 — 푼 조건(relax)으로 만든 대안을 고르면 다듬기에서 그 어김이 경고로 보인다.
        RosterSheet scoring = source == snapshot ? sheet : check.sheetOf(snapshot);
        // 게시된 근무표의 지난날은 다듬기 그대로 고정한다 — 풀지 않고, 대안에 그대로 붙는다(사용자 10-30 "지난날은 수정되면 안 된다").
        LocalDate from = snapshot.roster().firstChangeableDay(clock.instant());
        Past past = new Past(SolveProblems.pastCells(sheet, from));
        List<CandidateCell> fixed = fixedCells(run, sheet);
        SolveProblem problem = SolveProblems.of(sheet, fixed, run.options().allowShortCells(), from);
        String hash = SolveProblem.sha256(problem.fingerprint() + "|" + run.kind() + "|" + run.options());
        Optional<RosterSolveRun> previous =
                runs.reusable(run.rosterId(), run.kind(), hash, run.options().seedOffset(), run.id());
        if (previous.isPresent()) {
            return reuse(previous.get(), hash, started);
        }
        Duration limit = Duration.ofSeconds(run.options().timeLimitSeconds());
        return switch (run.kind()) {
            case FULL -> full(run, sheet, scoring, problem, past, hash, limit, control, started);
            case FILL -> fill(run, sheet, problem, past, hash, limit, control, started);
            case WHAT_IF -> whatIf(problem, hash, control, started);
        };
    }

    /** 다시 짜기의 직접 고친 칸, 빈 칸만 채우기의 정한 칸(허용되지 않은 어김이 든 칸은 다시 계산한다). */
    private static List<CandidateCell> fixedCells(RosterSolveRun run, RosterSheet sheet) {
        List<RosterAssignment> draft = sheet.assignments();
        if (run.kind() == SolveKind.FILL) {
            RosterCheck warnings = new RosterRules(sheet).check();
            java.util.Set<RosterAssignment> violating = new java.util.HashSet<>();
            for (ConditionViolation violation : warnings.violations()) {
                if (!violation.waived()) {
                    violating.addAll(violation.cells());
                }
            }
            return draft.stream()
                    .filter(cell -> !violating.contains(cell))
                    .map(CandidateCell::of)
                    .toList();
        }
        if (!run.options().keepManual()) {
            return List.of();
        }
        return draft.stream()
                .filter(cell -> cell.origin() == AssignmentOrigin.MANUAL)
                .map(CandidateCell::of)
                .toList();
    }

    private Result full(
            RosterSolveRun run,
            RosterSheet sheet,
            RosterSheet scoring,
            SolveProblem problem,
            Past past,
            String hash,
            Duration limit,
            LeaseControl control,
            long started) {
        RuleBook rules = sheet.rules();
        List<List<CandidateCell>> found = new ArrayList<>();
        List<CandidateCharacter> characters = new ArrayList<>();
        for (CandidateCharacter character : CandidateCharacter.values()) {
            if (control.stopRequested()) {
                return null;
            }
            SolveWeights weights = weightsFor(character, rules);
            long seed = seedOf(run.options().seedOffset(), character.ordinal());
            List<CandidateCell> hint = found.isEmpty() ? List.of() : found.getFirst();
            SolverAnswer answer = solver.solve(
                    new SolverCall(problem, SolverMode.OPTIMIZE, weights, seed, limit, List.of(), hint, control));
            if (answer.status() == SolverStatus.STOPPED) {
                return null;
            }
            if (found.isEmpty()) {
                if (answer.status() == SolverStatus.INFEASIBLE) {
                    return impossible(sheet, scoring, problem, past, hash, limit, run, control, started);
                }
                if (!answer.status().found()) {
                    return timedOut(scoring, problem, past, hash, rules, limit, run, control, started);
                }
            }
            if (!answer.status().found()) {
                continue;
            }
            List<CandidateCell> cells = answer.cells();
            if (found.stream().anyMatch(other -> SolveProblems.same(other, cells))) {
                // 두 성격이 같은 답 — 다음 seed로, 앞 답들과 칸 하나라도 다르게 다시(화면 4절 "그 다음으로 다른 안").
                SolverAnswer again = solver.solve(new SolverCall(
                        problem, SolverMode.OPTIMIZE, weights, seed + 500, limit, found, cells, control));
                if (again.status() == SolverStatus.STOPPED) {
                    return null;
                }
                if (!again.status().found()
                        || found.stream().anyMatch(other -> SolveProblems.same(other, again.cells()))) {
                    continue;
                }
                found.add(again.cells());
            } else {
                found.add(cells);
            }
            characters.add(character);
        }
        List<Produced> produced = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            List<CandidateCell> cells = past.with(found.get(i));
            produced.add(new Produced(characters.get(i), cells, CandidateScoring.scores(scoring, cells)));
        }
        return new Result(SolveOutcome.FOUND, hash, null, null, produced, elapsed(started));
    }

    private Result fill(
            RosterSolveRun run,
            RosterSheet sheet,
            SolveProblem problem,
            Past past,
            String hash,
            Duration limit,
            LeaseControl control,
            long started) {
        List<CandidateCell> hint =
                sheet.assignments().stream().map(CandidateCell::of).toList();
        SolverAnswer answer = solver.solve(new SolverCall(
                problem,
                SolverMode.OPTIMIZE,
                weightsFor(CandidateCharacter.BALANCED, sheet.rules()),
                seedOf(run.options().seedOffset(), 0),
                limit,
                List.of(),
                hint,
                control));
        if (answer.status() == SolverStatus.STOPPED) {
            return null;
        }
        if (answer.status() == SolverStatus.INFEASIBLE) {
            return impossible(sheet, sheet, problem, past, hash, limit, run, control, started);
        }
        if (!answer.status().found()) {
            return timedOut(sheet, problem, past, hash, sheet.rules(), limit, run, control, started);
        }
        List<CandidateCell> cells = past.with(answer.cells());
        return new Result(
                SolveOutcome.FOUND,
                hash,
                null,
                null,
                List.of(new Produced(null, cells, CandidateScoring.scores(sheet, cells))),
                elapsed(started));
    }

    private Result whatIf(SolveProblem problem, String hash, LeaseControl control, long started) {
        SolverAnswer answer = solver.solve(new SolverCall(
                problem, SolverMode.FEASIBILITY, null, 1, settings.whatIfTimeLimit(), List.of(), List.of(), control));
        if (answer.status() == SolverStatus.STOPPED) {
            return null;
        }
        if (answer.status() == SolverStatus.INFEASIBLE) {
            return new Result(SolveOutcome.PROVEN_IMPOSSIBLE, hash, null, false, List.of(), elapsed(started));
        }
        if (answer.status().found()) {
            return new Result(SolveOutcome.FOUND, hash, null, true, List.of(), elapsed(started));
        }
        return new Result(SolveOutcome.TIMED_OUT, hash, null, null, List.of(), elapsed(started));
    }

    /**
     * 답이 없다 — 부딪힌 조건을 줄여 화면 말로(화면 4-1 ③). 설명이 시간 안에 답 없음을 증명하지 못하면(부딪힌 조건을 하나도 내지 못한다)
     * "만들 수 없어요"(PROVEN_IMPOSSIBLE)라 하지 않고 시간 안에 못 찾은 것(TIMED_OUT, "찾지 못했어요")으로 적는다 — 어김을 가장 적게 한
     * 근무표를 함께 낸다(화면 4-1 ④).
     */
    private Result impossible(
            RosterSheet sheet,
            RosterSheet scoring,
            SolveProblem problem,
            Past past,
            String hash,
            Duration limit,
            RosterSolveRun run,
            LeaseControl control,
            long started) {
        SolverAnswer explained = solver.solve(new SolverCall(
                problem, SolverMode.EXPLAIN, null, 1, settings.explainTimeLimit(), List.of(), List.of(), control));
        if (explained.status() == SolverStatus.STOPPED) {
            return null;
        }
        if (explained.status() != SolverStatus.INFEASIBLE) {
            return timedOut(scoring, problem, past, hash, sheet.rules(), limit, run, control, started);
        }
        return new Result(
                SolveOutcome.PROVEN_IMPOSSIBLE,
                hash,
                ConflictLabels.of(explained.conflict(), sheet),
                null,
                List.of(),
                elapsed(started));
    }

    /** 시간 안에 못 찾았다 — 어김을 가장 적게 한 근무표 하나(화면 4-1 ④ "조건에 가장 부합한 근무표"). */
    private Result timedOut(
            RosterSheet sheet,
            SolveProblem problem,
            Past past,
            String hash,
            RuleBook rules,
            Duration limit,
            RosterSolveRun run,
            LeaseControl control,
            long started) {
        SolverAnswer relaxed = solver.solve(new SolverCall(
                problem,
                SolverMode.RELAXED,
                weightsFor(CandidateCharacter.BALANCED, rules),
                seedOf(run.options().seedOffset(), 0),
                limit,
                List.of(),
                List.of(),
                control));
        if (relaxed.status() == SolverStatus.STOPPED) {
            return null;
        }
        List<CandidateCell> cells = past.with(relaxed.cells());
        List<Produced> produced = relaxed.status().found()
                ? List.of(new Produced(null, cells, CandidateScoring.scores(sheet, cells)))
                : List.of();
        return new Result(SolveOutcome.TIMED_OUT, hash, null, null, produced, elapsed(started));
    }

    /** 같은 지문·seed로 끝난 계산의 결과를 옮긴다 — 다시 풀지 않는다. */
    private Result reuse(RosterSolveRun previous, String hash, long started) {
        List<Produced> produced = runs.candidates(previous.id()).stream()
                .map(candidate -> new Produced(candidate.character(), candidate.cells(), candidate.scores()))
                .toList();
        return new Result(
                previous.outcome(), hash, previous.conflict(), previous.feasible(), produced, elapsed(started));
    }

    /** 근무표를 잠그고, 아직 이 계산이 살아 있고 마지막 계산일 때만 쓴다. */
    private void complete(RosterSolveRun run, Result result) {
        Instant now = clock.instant();
        rosters.locked(run.rosterId(), locked -> {
            Optional<RosterSolveRun> current = runs.find(run.id());
            if (current.isEmpty() || current.get().status() != RunStatus.RUNNING) {
                return null;
            }
            if (run.kind() != SolveKind.WHAT_IF
                    && runs.latest(run.rosterId(), Set.of(SolveKind.FULL, SolveKind.FILL))
                            .map(latest -> !latest.id().equals(run.id()))
                            .orElse(true)) {
                runs.cancel(run.id(), now);
                return null;
            }
            List<RosterCandidate> candidates = new ArrayList<>();
            for (int i = 0; i < result.produced().size(); i++) {
                Produced produced = result.produced().get(i);
                candidates.add(RosterCandidate.of(
                        UuidV7.generate(),
                        run.id(),
                        run.rosterId(),
                        i + 1,
                        produced.character(),
                        produced.scores(),
                        produced.cells(),
                        now));
            }
            RosterSolveRun done = current.get()
                    .done(
                            result.outcome(),
                            result.hash(),
                            result.conflict(),
                            List.of(),
                            result.feasible(),
                            result.elapsedMs(),
                            now);
            if (!runs.finish(done)) {
                return null;
            }
            runs.insertCandidates(candidates);
            Roster roster = locked.snapshot().roster();
            if (run.kind() == SolveKind.FULL
                    && result.outcome() == SolveOutcome.FOUND
                    && !candidates.isEmpty()
                    && StartRosterSolve.movesToChoosing(roster.status())) {
                locked.updateStatus(RosterStatus.CHOOSING, now);
                roster = roster.withStatus(RosterStatus.CHOOSING, now);
            }
            if (run.kind() == SolveKind.FULL) {
                events.finished(roster, done, candidates.size());
            }
            return done;
        });
    }

    /**
     * 성격의 가중치 — 모임장이 끈 "고르게"(근무 수·주말)는 그 성격을 앞세운 대안에서만 본다. 그래야 "근무 수가 가장 고름"이 이름대로이면서 다른
     * 대안은 모임장의 선택을 따른다.
     */
    static SolveWeights weightsFor(CandidateCharacter character, RuleBook rules) {
        SolveWeights base = character.weights();
        boolean counts =
                rules.condition(ConditionType.EVEN_COUNTS).isPresent() || character == CandidateCharacter.EVEN_COUNTS;
        boolean weekends = rules.condition(ConditionType.EVEN_WEEKENDS).isPresent()
                || character == CandidateCharacter.EVEN_WEEKENDS;
        return new SolveWeights(
                base.requests(), counts ? base.counts() : 0, weekends ? base.weekends() : 0, base.runs());
    }

    static long seedOf(int offset, int character) {
        return 1_000L * offset + character + 1;
    }

    private static long elapsed(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }

    /** 풀이기가 짧은 간격으로 묻는다 — 임차를 늘리고, 이 계산이 아직 RUNNING인지 본다. */
    private final class LeaseControl implements SolveControl {

        private final UUID runId;
        private volatile long lastBeat = System.nanoTime();
        private volatile boolean stopped;

        private LeaseControl(UUID runId) {
            this.runId = runId;
        }

        @Override
        public boolean stopRequested() {
            if (stopped) {
                return true;
            }
            long nowNanos = System.nanoTime();
            if (nowNanos - lastBeat < LEASE_BEAT.toNanos()) {
                return false;
            }
            lastBeat = nowNanos;
            Instant now = clock.instant();
            if (!runs.extendLease(runId, now.plus(settings.lease()))) {
                stopped = true;
            }
            return stopped;
        }
    }

    private record Produced(CandidateCharacter character, List<CandidateCell> cells, CandidateScores scores) {}

    /** 다듬기의 지난날 칸 — 풀이기의 답(바꿀 수 있는 날만)에 붙여 근무표 전체의 대안으로 만든다. */
    private record Past(List<CandidateCell> cells) {

        List<CandidateCell> with(List<CandidateCell> solved) {
            if (cells.isEmpty()) {
                return solved;
            }
            List<CandidateCell> all = new ArrayList<>(cells);
            all.addAll(solved);
            all.sort(CandidateCell.ORDER);
            return all;
        }
    }

    private record Result(
            SolveOutcome outcome,
            String hash,
            SolveConflict conflict,
            Boolean feasible,
            List<Produced> produced,
            long elapsedMs) {}
}
