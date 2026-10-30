package com.jaeychoi.omnime.infrastructure.optimization;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import com.google.ortools.Loader;
import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverSolutionCallback;
import com.google.ortools.sat.CpSolverStatus;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;
import com.google.ortools.sat.Literal;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCell;
import com.jaeychoi.omnime.domain.roster.solve.ConflictGroup;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolver;
import com.jaeychoi.omnime.domain.roster.solve.SolverAnswer;
import com.jaeychoi.omnime.domain.roster.solve.SolverCall;
import com.jaeychoi.omnime.domain.roster.solve.SolverMode;
import com.jaeychoi.omnime.domain.roster.solve.SolverStatus;
import com.jaeychoi.omnime.domain.roster.solve.SolverUnavailableException;

import lombok.extern.slf4j.Slf4j;

/**
 * 근무표 풀이기 — OR-Tools CP-SAT(설계 5절, S1). 업체 이름은 이 모듈 밖으로 나가지 않는다.
 *
 * <p><b>한 번의 풀이는 스레드 하나다.</b> 풀이기는 CPU를 다 쓰고 앱 VM은 작다 — 동시에 몇 개를 돌릴지는 워커의 자리 수가 정한다. 시간 상한은
 * 벽시계로 끊는다(상한에 걸리면 그때까지의 가장 좋은 답). seed를 고정해 같은 문제는 시간 안에 끝나는 한 같은 답을 낸다.
 *
 * <p><b>네이티브 라이브러리는 처음 쓸 때 한 번 불러온다.</b> 실패하면(네이티브 누락·아키텍처 불일치) 그 뒤로 {@link #available()}이 거짓이고
 * 부르면 {@link SolverUnavailableException}이다 — 앱은 그대로 뜨고 계산 요청만 실패한다(설계 "준비 확인").
 *
 * <p><b>답이 없으면 묶음을 줄인다</b>({@link SolverMode#EXPLAIN}). 반드시 조건을 묶음마다 가정 변수로 걸어 풀고, 풀이기가 돌려준 "이것만으로도
 * 답이 없는" 가정들에서 하나씩 빼 보며 빼도 답이 없으면 버린다 — 가장 작은 묶음에 가깝게 줄인다.
 */
@Slf4j
final class CpSatRosterSolver implements RosterSolver {

    /** 멈추라는 말을 확인하는 간격. 이것이 곧 임차(lease)를 늘리는 간격의 바닥이다. */
    private static final Duration CONTROL_INTERVAL = Duration.ofMillis(200);

    /** 묶음 줄이기에서 한 번 풀어 보는 시간. */
    private static final Duration SHRINK_STEP = Duration.ofSeconds(2);

    private enum State {
        UNKNOWN,
        READY,
        FAILED
    }

    private volatile State state = State.UNKNOWN;
    private volatile Throwable loadFailure;

    @Override
    public boolean available() {
        return state != State.FAILED;
    }

    /** 네이티브 라이브러리를 불러오고 아주 작은 모델을 한 번 푼다 — 준비 확인(readiness)이 부른다. */
    void warmUp() {
        load();
        CpModel model = new CpModel();
        BoolVar a = model.newBoolVar("a");
        BoolVar b = model.newBoolVar("b");
        model.addEquality(LinearExpr.sum(new BoolVar[] {a, b}), 1);
        CpSolver solver = solverWith(Duration.ofSeconds(5), 0);
        CpSolverStatus status = solver.solve(model);
        if (status != CpSolverStatus.OPTIMAL && status != CpSolverStatus.FEASIBLE) {
            throw new IllegalStateException("warm-up model was not solved: " + status);
        }
    }

    private void load() {
        if (state == State.READY) {
            return;
        }
        synchronized (this) {
            if (state == State.READY) {
                return;
            }
            if (state == State.FAILED) {
                throw new SolverUnavailableException("roster solver failed to load", loadFailure);
            }
            try {
                Loader.loadNativeLibraries();
                state = State.READY;
            } catch (Throwable failure) {
                if (failure instanceof VirtualMachineError fatal) {
                    throw fatal;
                }
                loadFailure = failure;
                state = State.FAILED;
                throw new SolverUnavailableException("roster solver failed to load", failure);
            }
        }
    }

    @Override
    public SolverAnswer solve(SolverCall call) {
        load();
        long started = System.nanoTime();
        if (call.mode() == SolverMode.EXPLAIN) {
            return explain(call, started);
        }
        RosterModel built = new RosterModel(call.problem(), call.mode(), call.weights());
        differFrom(built, call.differFrom());
        hint(built, call.hint());
        Run run = run(built.model, call, call.timeLimit(), started);
        List<CandidateCell> cells = run.status.found() ? read(built, run.solver) : List.of();
        int violations = 0;
        if (call.mode() == SolverMode.RELAXED && run.status.found()) {
            violations = (int) Math.max(0, Math.round(run.solver.objectiveValue()) / RosterModel.VIOLATION_WEIGHT);
        }
        return new SolverAnswer(
                run.status, cells, List.of(), violations, run.firstSolutionMillis, elapsedMillis(started));
    }

    /** 반드시 조건을 묶음마다 가정으로 걸고 풀어, 함께 지킬 수 없는 묶음을 줄여 낸다. */
    private SolverAnswer explain(SolverCall call, long started) {
        RosterModel built = new RosterModel(call.problem(), SolverMode.EXPLAIN, null);
        Map<Integer, ConflictGroup> byIndex = new HashMap<>();
        built.assumptions.forEach((group, literal) -> byIndex.put(literal.getIndex(), group));
        List<ConflictGroup> core = new ArrayList<>(built.assumptions.keySet());
        long deadline = started + call.timeLimit().toNanos();

        built.model.clearAssumptions();
        built.model.addAssumptions(literals(built, core));
        Run first = run(built.model, call, call.timeLimit(), started);
        if (first.status != SolverStatus.INFEASIBLE) {
            return new SolverAnswer(first.status, List.of(), List.of(), 0, -1, elapsedMillis(started));
        }
        core = groupsOf(first.solver.sufficientAssumptionsForInfeasibility(), byIndex, core);
        for (ConflictGroup candidate : List.copyOf(core)) {
            if (System.nanoTime() >= deadline || call.control().stopRequested()) {
                break;
            }
            List<ConflictGroup> without = new ArrayList<>(core);
            without.remove(candidate);
            if (without.isEmpty()) {
                break;
            }
            built.model.clearAssumptions();
            built.model.addAssumptions(literals(built, without));
            Run tried = run(built.model, call, remaining(deadline, SHRINK_STEP), started);
            if (tried.status == SolverStatus.INFEASIBLE) {
                core = groupsOf(tried.solver.sufficientAssumptionsForInfeasibility(), byIndex, without);
            }
        }
        return new SolverAnswer(SolverStatus.INFEASIBLE, List.of(), core, 0, -1, elapsedMillis(started));
    }

    private static Literal[] literals(RosterModel built, List<ConflictGroup> groups) {
        return groups.stream().map(built.assumptions::get).toArray(Literal[]::new);
    }

    /** 풀이기가 돌려준 가정 번호를 묶음으로. 비었으면(풀이기가 못 줄였으면) 주었던 것 그대로. */
    private static List<ConflictGroup> groupsOf(
            List<Integer> indices, Map<Integer, ConflictGroup> byIndex, List<ConflictGroup> given) {
        Set<ConflictGroup> found = new LinkedHashSet<>();
        for (Integer index : indices) {
            ConflictGroup group = byIndex.get(index >= 0 ? index : -index - 1);
            if (group != null) {
                found.add(group);
            }
        }
        if (found.isEmpty()) {
            return given;
        }
        List<ConflictGroup> ordered = new ArrayList<>();
        given.stream().filter(found::contains).forEach(ordered::add);
        return ordered;
    }

    /** 앞의 답들과 칸 하나라도 다르게 — 같은 칸을 모두 고르고 다른 칸을 하나도 고르지 않는 것을 막는다. */
    private static void differFrom(RosterModel built, List<List<CandidateCell>> previous) {
        for (List<CandidateCell> answer : previous) {
            Set<CandidateCell> chosen = new HashSet<>(answer);
            LinearExprBuilder sum = LinearExpr.newBuilder();
            long inside = 0;
            for (Map.Entry<CandidateCell, BoolVar> entry : built.cells.entrySet()) {
                if (chosen.contains(entry.getKey())) {
                    sum.add(entry.getValue());
                    inside++;
                } else {
                    sum.addTerm(entry.getValue(), -1);
                }
            }
            built.model.addLessOrEqual(sum, inside - 1);
        }
    }

    private static void hint(RosterModel built, List<CandidateCell> hint) {
        if (hint.isEmpty()) {
            return;
        }
        Set<CandidateCell> chosen = new HashSet<>(hint);
        built.cells.forEach((cell, x) -> built.model.addHint(x, chosen.contains(cell)));
    }

    private static List<CandidateCell> read(RosterModel built, CpSolver solver) {
        List<CandidateCell> cells = new ArrayList<>();
        built.cells.forEach((cell, x) -> {
            if (Boolean.TRUE.equals(solver.booleanValue(x))) {
                cells.add(cell);
            }
        });
        cells.sort(CandidateCell.ORDER);
        return cells;
    }

    /** 한 번 푼다. 그동안 짧은 간격으로 바깥에 멈출지 묻고, 멈추라면 풀이기를 세운다. */
    private Run run(CpModel model, SolverCall call, Duration limit, long started) {
        CpSolver solver = solverWith(limit, call.seed());
        AtomicLong firstSolution = new AtomicLong(-1);
        AtomicBoolean stopped = new AtomicBoolean();
        AtomicBoolean done = new AtomicBoolean();
        Thread watcher = Thread.ofVirtual().name("roster-solver-watch").start(() -> {
            while (!done.get()) {
                try {
                    if (call.control().stopRequested()) {
                        stopped.set(true);
                        solver.stopSearch();
                        return;
                    }
                    Thread.sleep(CONTROL_INTERVAL.toMillis());
                } catch (InterruptedException interrupted) {
                    return;
                } catch (RuntimeException failure) {
                    log.warn("roster solver control check failed: {}", failure.toString());
                }
            }
        });
        CpSolverStatus status;
        try {
            status = solver.solve(model, new CpSolverSolutionCallback() {
                @Override
                public void onSolutionCallback() {
                    firstSolution.compareAndSet(-1, elapsedMillis(started));
                }
            });
        } finally {
            done.set(true);
            watcher.interrupt();
        }
        SolverStatus mapped =
                switch (status) {
                    case OPTIMAL -> SolverStatus.OPTIMAL;
                    case FEASIBLE -> SolverStatus.FEASIBLE;
                    case INFEASIBLE -> SolverStatus.INFEASIBLE;
                    case MODEL_INVALID -> throw new IllegalStateException("roster model is invalid");
                    default -> stopped.get() ? SolverStatus.STOPPED : SolverStatus.UNKNOWN;
                };
        if (stopped.get() && mapped == SolverStatus.FEASIBLE) {
            mapped = SolverStatus.STOPPED;
        }
        return new Run(mapped, solver, firstSolution.get());
    }

    private static CpSolver solverWith(Duration limit, long seed) {
        CpSolver solver = new CpSolver();
        solver.getParameters()
                .setNumWorkers(1)
                .setMaxTimeInSeconds(Math.max(0.05, limit.toMillis() / 1000.0))
                .setRandomSeed((int) (seed & 0x7fffffff))
                .setLogSearchProgress(false);
        return solver;
    }

    private static Duration remaining(long deadline, Duration fallback) {
        long left = deadline - System.nanoTime();
        Duration floor = Duration.ofMillis(50);
        Duration rest = left > 0 ? Duration.ofNanos(left) : floor;
        return rest.compareTo(fallback) < 0 ? (rest.compareTo(floor) < 0 ? floor : rest) : fallback;
    }

    private static long elapsedMillis(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }

    private record Run(SolverStatus status, CpSolver solver, long firstSolutionMillis) {}
}
