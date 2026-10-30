package com.jaeychoi.omnime.domain.roster.solve;

/**
 * 대안의 성격(화면 4절) — 같은 모델에 되도록(점수)의 가중치만 다르다. 반드시 지킬 조건은 다섯 모두 지킨다.
 *
 * @param requests 신청(휴무 희망·원해요·원하는 근무 수)을 못 들어준 만큼
 * @param counts 근무 수 차이(가장 많은 사람 − 가장 적은 사람)
 * @param weekends 주말·공휴일 근무 차이
 * @param runs 연속 근무가 길어지는 만큼
 */
public enum CandidateCharacter {
    BALANCED(10, 6, 6, 3),
    MOST_REQUESTS(40, 2, 2, 1),
    EVEN_COUNTS(4, 40, 3, 1),
    EVEN_WEEKENDS(4, 3, 40, 1),
    SHORT_RUNS(4, 3, 3, 40);

    private final SolveWeights weights;

    CandidateCharacter(int requests, int counts, int weekends, int runs) {
        this.weights = new SolveWeights(requests, counts, weekends, runs);
    }

    public SolveWeights weights() {
        return weights;
    }
}
