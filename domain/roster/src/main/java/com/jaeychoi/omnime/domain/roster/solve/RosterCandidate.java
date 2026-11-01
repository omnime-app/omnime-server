package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;

/**
 * 대안 하나(설계 2절 roster_candidate). 고르기 전까지만 들고, 고르면 다듬기 revision의 칸으로 펼친다. 고르지 않은 대안은 근무표를 게시하면
 * 지운다(S6).
 *
 * @param rank 계산 안의 차례(1부터). 1번이 "다른 대안과 다른 칸" 테두리의 기준이다
 * @param character 성격. 빈 칸만 채우기·조건에 가장 부합한 근무표는 비어 있다
 * @param cells 지금 근무할 멤버의 칸 전부(빈 칸만 채우기는 고정한 칸까지)
 * @param previous 빈 칸만 채우기를 적용하기 전 다듬기의 칸 — 되돌리기가 쓴다. 적용 전에는 비어 있다
 * @param appliedVersion 적용한 직후 다듬기의 번호 — 그 뒤 다듬기가 바뀌었으면 되돌리지 않는다
 */
public record RosterCandidate(
        UUID id,
        UUID runId,
        UUID rosterId,
        int rank,
        CandidateCharacter character,
        CandidateScores scores,
        List<CandidateCell> cells,
        Instant createdAt,
        Instant chosenAt,
        Instant appliedAt,
        List<RosterAssignment> previous,
        Integer appliedVersion,
        Instant undoneAt) {

    public RosterCandidate {
        cells = List.copyOf(cells);
        previous = previous == null ? null : List.copyOf(previous);
    }

    public static RosterCandidate of(
            UUID id,
            UUID runId,
            UUID rosterId,
            int rank,
            CandidateCharacter character,
            CandidateScores scores,
            List<CandidateCell> cells,
            Instant now) {
        return new RosterCandidate(
                id, runId, rosterId, rank, character, scores, cells, now, null, null, null, null, null);
    }
}
