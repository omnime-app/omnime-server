package com.jaeychoi.omnime.domain.roster.solve;

import java.util.List;

/**
 * 풀이기의 답.
 *
 * @param cells 찾은 근무표의 칸. 찾지 못했으면 비어 있다
 * @param conflict {@link SolverMode#EXPLAIN}에서 함께 지킬 수 없는 묶음(줄인 것). 다른 때는 비어 있다
 * @param violations {@link SolverMode#RELAXED}에서 어긴 조건 수(부족한 인원 포함). 다른 때는 0
 * @param firstSolutionMillis 첫 답까지 걸린 시간. 답이 없으면 -1
 * @param elapsedMillis 이 한 번에 걸린 시간
 */
public record SolverAnswer(
        SolverStatus status,
        List<CandidateCell> cells,
        List<ConflictGroup> conflict,
        int violations,
        long firstSolutionMillis,
        long elapsedMillis) {

    public SolverAnswer {
        cells = List.copyOf(cells);
        conflict = List.copyOf(conflict);
    }
}
