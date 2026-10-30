package com.jaeychoi.omnime.domain.roster.solve;

/** 되도록(점수)의 가중치 한 벌. 0이면 그 점수는 보지 않는다. */
public record SolveWeights(int requests, int counts, int weekends, int runs) {

    public SolveWeights {
        if (requests < 0 || counts < 0 || weekends < 0 || runs < 0) {
            throw new IllegalArgumentException("weights are not negative");
        }
    }
}
