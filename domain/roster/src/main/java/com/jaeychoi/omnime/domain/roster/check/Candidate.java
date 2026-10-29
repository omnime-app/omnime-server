package com.jaeychoi.omnime.domain.roster.check;

import java.util.List;
import java.util.UUID;

/**
 * 부족한 칸에 넣을 수 있는 사람 하나.
 *
 * @param shifts 지금 이번 근무표의 근무 수(같은 분류 안에서 적은 사람부터)
 * @param breaks 넣으면 어기는 조건(조건 무시하고 추가)
 * @param swap 맞바꾸기면 어느 근무에서 옮겨 오는지
 */
public record Candidate(UUID userId, CandidateKind kind, int shifts, List<ViolationKind> breaks, SwapMove swap) {

    public Candidate {
        breaks = List.copyOf(breaks);
    }
}
