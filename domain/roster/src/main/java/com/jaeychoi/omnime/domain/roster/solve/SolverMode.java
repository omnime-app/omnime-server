package com.jaeychoi.omnime.domain.roster.solve;

/** 풀이기에게 무엇을 묻나. */
public enum SolverMode {
    /** 반드시 지킬 조건을 모두 지키며 되도록(점수)을 가중치대로 가장 좋게. */
    OPTIMIZE,
    /** 조건을 어겨도 되지만 어긴 수를 가장 적게(화면 4-1 ④ "조건에 가장 부합한 근무표"). "안 돼요"·포지션·고정 칸은 그대로 지킨다. */
    RELAXED,
    /** 되는지만(점수 없이) — WHAT_IF. */
    FEASIBILITY,
    /** 답이 없을 때 함께 지킬 수 없는 조건 묶음(가장 작게 줄인 것)을 찾는다(③). */
    EXPLAIN
}
