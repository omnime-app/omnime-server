package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Duration;
import java.util.List;

/**
 * 풀이기 한 번 부르기.
 *
 * @param weights {@link SolverMode#OPTIMIZE}·{@link SolverMode#RELAXED}의 되도록 가중치. 다른 때는 보지 않는다
 * @param seed 같은 문제·같은 seed면 같은 답(설계 5절)
 * @param timeLimit 이 한 번의 시간 상한
 * @param differFrom 이 답들과 칸 하나라도 달라야 한다 — 두 성격이 같은 답을 내면 다음 seed로 다시 풀 때 쓴다
 * @param hint 출발점으로 삼을 칸(앞 성격의 답). 비어도 된다
 */
public record SolverCall(
        SolveProblem problem,
        SolverMode mode,
        SolveWeights weights,
        long seed,
        Duration timeLimit,
        List<List<CandidateCell>> differFrom,
        List<CandidateCell> hint,
        SolveControl control) {

    public SolverCall {
        differFrom = differFrom == null
                ? List.of()
                : differFrom.stream().map(List::copyOf).toList();
        hint = hint == null ? List.of() : List.copyOf(hint);
        control = control == null ? SolveControl.NEVER : control;
    }

    public static SolverCall of(
            SolveProblem problem, SolverMode mode, SolveWeights weights, long seed, Duration limit) {
        return new SolverCall(problem, mode, weights, seed, limit, List.of(), List.of(), SolveControl.NEVER);
    }
}
