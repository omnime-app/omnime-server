package com.jaeychoi.omnime.domain.roster.solve;

/** 풀이기가 시간 안에 알아낸 것. */
public enum SolverStatus {
    /** 가장 좋은 답임을 증명했다. */
    OPTIMAL,
    /** 답은 있지만 가장 좋은지는 모른다(시간이 다 됐다). */
    FEASIBLE,
    /** 답이 없음을 증명했다. */
    INFEASIBLE,
    /** 시간 안에 답도 증명도 얻지 못했다. */
    UNKNOWN,
    /** 멈추라는 말(취소·덮어쓰기)을 듣고 멈췄다. */
    STOPPED;

    public boolean found() {
        return this == OPTIMAL || this == FEASIBLE;
    }
}
