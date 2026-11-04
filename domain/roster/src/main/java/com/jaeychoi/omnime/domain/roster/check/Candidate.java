package com.jaeychoi.omnime.domain.roster.check;

import java.util.List;
import java.util.UUID;

/**
 * 부족한 칸에 넣을 수 있는 사람 하나.
 *
 * @param shifts 지금 이번 근무표의 근무 수(같은 분류 안에서 적은 사람부터)
 * @param breaks 넣으면 어기는 조건(조건 무시하고 추가)
 * @param swap 맞바꾸기면 어느 근무에서 옮겨 오는지
 * @param reason 넣을 수 없으면 그 까닭 — 그날 "안 돼요"({@link ViolationKind#UNAVAILABLE}) 또는 그 포지션을 할 수 없음({@link
 *     ViolationKind#POSITION_NOT_ALLOWED})
 * @param askable 물어볼 수 있다 — "안 돼요"를 냈지만 그 포지션은 할 수 있는 사람
 */
public record Candidate(
        UUID memberId,
        CandidateKind kind,
        int shifts,
        List<ViolationKind> breaks,
        SwapMove swap,
        ViolationKind reason,
        boolean askable) {

    public Candidate {
        breaks = List.copyOf(breaks);
    }

    /** 넣을 수 있는 사람(까닭 없음). */
    public Candidate(UUID memberId, CandidateKind kind, int shifts, List<ViolationKind> breaks, SwapMove swap) {
        this(memberId, kind, shifts, breaks, swap, null, false);
    }
}
